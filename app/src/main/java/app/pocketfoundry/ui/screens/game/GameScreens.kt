package app.pocketfoundry.ui.screens.game

import app.pocketfoundry.ui.controller.KeyNames
import app.pocketfoundry.ui.controller.KeyOut
import app.pocketfoundry.ui.controller.KeySets
import app.pocketfoundry.core.controller.Input
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PorterDuff
import android.os.Bundle
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import com.termux.x11.MainActivity
import app.pocketfoundry.LauncherActivity
import app.pocketfoundry.core.system.Paths
import app.pocketfoundry.core.system.Settings
import app.pocketfoundry.ui.controller.ControllerView
import app.pocketfoundry.core.controller.Gamepads
import app.pocketfoundry.core.logs.ScreenLog
import app.pocketfoundry.core.game.CpuBoost
import app.pocketfoundry.core.game.FrameCounter
import app.pocketfoundry.core.stats.StatsSampler
import app.pocketfoundry.core.stats.batteryTemperature
import app.pocketfoundry.core.game.Session
import app.pocketfoundry.ui.controller.GyroLook
import app.pocketfoundry.ui.controller.TiltRoll
import app.pocketfoundry.ui.controller.Tool
import app.pocketfoundry.core.controller.keyboardConnected
import android.hardware.input.InputManager
import android.widget.Toast
import app.pocketfoundry.ui.controller.InputRouter
import app.pocketfoundry.ui.controller.PointerGestures
import app.pocketfoundry.core.system.mainHandler
import app.pocketfoundry.core.saves.Saves
import app.pocketfoundry.ui.kit.MATCH
import app.pocketfoundry.core.system.background
import app.pocketfoundry.ui.kit.dpi
import app.pocketfoundry.ui.kit.shown
import java.io.File
import java.util.WeakHashMap

/** Pocket Foundry's side of Termux:X11's game activity, added from outside so that activity stays unchanged. */
object GameScreens : Application.ActivityLifecycleCallbacks {
    private const val CONNECT_TIMEOUT_MS = 20_000L
    private const val CONNECT_POLL_MS = 250L
    private val screens = WeakHashMap<Activity, GameScreen>()
    private var resumed: Activity? = null

    /** Settings' Edit layout: the game screen opens with the editor, the next time it shows. */
    fun openEditor() {
        editorRequested = true
    }

    private var editorRequested = false

    fun install(app: Application) {
        app.registerActivityLifecycleCallbacks(this)
        Session.addListener {
            if (Session.inGame) return@addListener
            editorRequested = false
            // The game has its own task: finishing it alone wouldn't bring the launcher back.
            resumed?.let { toLauncher(it) }
            screens.keys.toList().forEach { it.finish() }
        }
    }

    override fun onActivityPostCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (activity !is MainActivity) return
        // Back from Recents after the game ended in the background: the X server went with it.
        if (!Session.inGame) {
            ScreenLog.add("game screen opened after the game ended; back to the launcher")
            toLauncher(activity)
            activity.finish()
            return
        }
        screens[activity] = GameScreen(activity)
        ScreenLog.add("game screen opened")
        watchConnection(activity)
    }

    /** Termux:X11 shows "Not connected" until its screen joins the X server; screen.log says whether it did. */
    private fun watchConnection(activity: MainActivity) {
        val since = SystemClock.uptimeMillis()
        fun check() {
            if (activity.isDestroyed) return
            if (activity.lorieView.connected()) return ScreenLog.add("game screen connected")
            if (SystemClock.uptimeMillis() - since > CONNECT_TIMEOUT_MS) {
                val socket = Paths(activity).screenSocket.exists()
                return ScreenLog.add("game screen still not connected after ${CONNECT_TIMEOUT_MS / 1000} s; " +
                                     "the X server's socket " + if (socket) "is there" else "isn't there")
            }
            mainHandler.postDelayed(::check, CONNECT_POLL_MS)
        }
        mainHandler.post(::check)
    }

    override fun onActivityStarted(activity: Activity) {
        if (activity !is MainActivity) return
        Session.resume()
        screens[activity]?.reload()
    }

    override fun onActivityResumed(activity: Activity) {
        if (activity !is MainActivity) return
        resumed = activity
        ScreenLog.add("game screen shown")
        CpuBoost.start(activity)
        val screen = screens[activity]
        screen?.border?.apply()
        screen?.showOverlay(activity)
        screen?.sensors()
        if (editorRequested) {
            editorRequested = false
            screen?.view?.startEditing()
        }
    }

    override fun onActivityPaused(activity: Activity) {
        if (activity is MainActivity) ScreenLog.add("game screen hidden")
        if (resumed === activity) resumed = null
        if (activity is MainActivity) CpuBoost.stop()
        screens[activity]?.pause()
    }

    override fun onActivityStopped(activity: Activity) {
        if (activity is MainActivity && Settings(activity).pauseInBackground) Session.pause()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {
        screens.remove(activity)?.close()
    }
}

private class GameScreen(activity: MainActivity) {
    private val input = Session.input
    private val settings = Settings(activity)
    private val overlay = OverlayView(activity, StatsSampler(FrameCounter(Paths(activity).frames), gamePid = { Session.gamePid },
                                                             temperature = { batteryTemperature(activity.applicationContext) }))
        .apply { keys = input == Input.KEYS }
    val view = ControllerView(activity, input, overlay) { overlay.sprites = it }
    private val gestures = PointerGestures(activity, padMode = input == Input.PAD) {
        if (settings.vibration) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }
    private val launcher = { toLauncher(activity) }
    private val pads = Gamepads(activity, launcher) { view.padInHand = it }
    /** Still while the editor or a launcher panel is up, and in the inventory, where it would drag the cursor about. */
    val gyro = GyroLook(activity) { view.panelOpen || view.windowOpen }
    private val tilt = TiltRoll(activity, { view.keyOut }) { view.panelOpen || view.windowOpen }
    private val inputs = activity.getSystemService(InputManager::class.java)
    private var keyboard = keyboardConnected(activity)
    /**
     * A keyboard or mouse plugged in or out mid-game: the screen's keys step aside for a keyboard and come back without
     * one, and a mouse is captured again (Termux:X11 lets go of it with the last one), so it moves the camera rather
     * than a pointer the game keeps putting back.
     */
    private val devices = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = changed()
        override fun onInputDeviceRemoved(deviceId: Int) = changed()
        override fun onInputDeviceChanged(deviceId: Int) = changed()
        private fun changed() {
            gestures.cancel()
            activity.setCapturingEnabled(true)
            val now = keyboardConnected(activity)
            if (now == keyboard) return
            keyboard = now
            ScreenLog.add(if (now) "keyboard plugged in: the screen's keys step aside" else "keyboard gone: the screen's keys are back")
            view.keyboardAttached(now)
        }
    }
    val border = GameBorder(activity)

    init {
        activity.addContentView(view, ViewGroup.LayoutParams(MATCH, MATCH))
        activity.addContentView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                  ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                  Gravity.TOP or Gravity.START))
        overlay.shown = false
        view.onKeyboard = { activity.lorieView.toggleKeyboardVisible() }
        view.onSensorTool = { tool -> toggle(activity, tool) }
        if (keyboard) view.keyboardAttached(true)
        inputs.registerInputDeviceListener(devices, mainHandler)
        // Back from another window (a phone on a monitor, or Recents): Termux:X11 captures the mouse again only on a
        // click, and till then it sent the pointer's place, which spun the camera.
        activity.lorieView.viewTreeObserver.addOnWindowFocusChangeListener { focused ->
            if (focused) activity.setCapturingEnabled(true)
        }
        if (input == Input.KEYS) {
            val held = HeldLongEnough { code, down ->
                // A mouse button at the cursor, wherever it is: X takes a button's place from the pointer's.
                if (KeyNames.isMouse(code)) activity.lorieView.sendMouseEvent(0f, 0f, KeyNames.button(code), down, false)
                else activity.lorieView.sendKeyEvent(0, code, down)
            }
            val keys = KeyOut(held::key)
            view.keyOut = keys
            gestures.out = view.gestureOut
            // A window filling the screen: the cursor leaves it as it opens and after each tap, so no tooltip of what
            // it was on stays; the overlay steps off the window's title.
            gestures.parkAfterTap = { view.windowOpen }
            view.onSetShown = {
                overlay.aside = it == KeySets.WINDOW
                if (it == KeySets.WINDOW) gestures.parkCursor()
            }
        }
        takeKeysFirst(activity, pads::key)
        activity.window.callback = InputRouter(activity.window.callback, view, gestures, pads::key, pads::motion, launcher,
                                               panelOpen = { view.panelOpen }, closePanel = view::closePanel)
    }

    /** The overlay, its style and stats, as Settings has them now: it shows at once, no new game needed. */
    fun showOverlay(activity: MainActivity) {
        val style = settings.overlayStyle
        overlay.shown = style != Settings.OVERLAY_OFF
        overlay.border = activity.dpi(settings.border)
        if (!overlay.shown) return
        overlay.style = style
        overlay.stats = settings.overlayStats
        overlay.post(overlay::place)
    }

    /** As Settings has them now: the drawer's keys and Settings both turn them on and off. */
    fun sensors() {
        gyro.start()
        tilt.start(settings.tiltRoll)
    }

    /** The screen's keys as saved, then out of the way again if a keyboard is in. */
    fun reload() {
        view.reload()
        if (keyboard) view.keyboardAttached(true)
    }

    /** The drawer's Gyro look and Tilt roll: on or off, kept for the next game, said in a word. */
    private fun toggle(activity: MainActivity, tool: Tool) {
        val on = when (tool) {
            Tool.GYRO -> {
                val speed = settings.gyroSpeed
                if (speed > 0) settings.gyroLastSpeed = speed
                settings.gyroSpeed = if (speed > 0) 0 else settings.gyroLastSpeed.takeIf { it > 0 } ?: 100
                settings.gyroSpeed > 0
            }
            else -> {
                settings.tiltRoll = !settings.tiltRoll
                settings.tiltRoll
            }
        }
        sensors()
        val name = if (tool == Tool.GYRO) "Gyroscope look" else "Tilt to roll"
        Toast.makeText(activity, "$name ${if (on) "on" else "off"}", Toast.LENGTH_SHORT).show()
    }

    fun pause() {
        gyro.stop()
        tilt.stop()
        view.releaseAll()
        gestures.cancel()
        pads.release()
    }

    fun close() {
        inputs.unregisterInputDeviceListener(devices)
        pads.close()
    }

    /**
     * Termux:X11 sends keys to X before the window sees them (LorieView.dispatchKeyEventPreIme -> mLorieKeyListener),
     * so [look] goes in front of that listener. [InputRouter] offers [look] the keys that skip it.
     */
    private fun takeKeysFirst(activity: MainActivity, look: (KeyEvent) -> Boolean) {
        val keys = activity.mLorieKeyListener
        val ours = View.OnKeyListener { view, code, event -> look(event) || keys.onKey(view, code, event) }
        activity.mLorieKeyListener = ours
        activity.lorieView.setOnKeyListener(ours)
    }
}

/**
 * A key up no sooner than [MIN_HOLD_MS] after it went down: Spacebox reads its keys once a frame, so a quick tap that
 * went down and up within one slow frame (a CPU driver's, 50 ms and more) never reached it. A key pressed again while
 * its up waits goes up first.
 */
private class HeldLongEnough(private val send: (code: Int, down: Boolean) -> Unit) {
    private val downAt = HashMap<Int, Long>()
    private val waiting = HashMap<Int, Runnable>()

    fun key(code: Int, down: Boolean) {
        waiting.remove(code)?.let { mainHandler.removeCallbacks(it); send(code, false) }
        val now = SystemClock.uptimeMillis()
        if (down) {
            downAt[code] = now
            send(code, true)
            return
        }
        val left = (downAt.remove(code) ?: now) + MIN_HOLD_MS - now
        if (left <= 0) return send(code, false)
        val up = Runnable { waiting.remove(code); send(code, false) }
        waiting[code] = up
        mainHandler.postDelayed(up, left)
    }

    private companion object {
        const val MIN_HOLD_MS = 120L
    }
}

/**
 * Shrinks Termux:X11's view so rounded screen corners only cut the frame; the X screen follows its size. The border
 * shows the newest save's preview (or grass), blurred and darkened.
 */
private class GameBorder(private val activity: MainActivity) {
    private val frame: FrameLayout = activity.findViewById(com.termux.x11.R.id.frame)
    private val game = activity.lorieView
    private val backdrop = ImageView(activity).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        setColorFilter(DIM, PorterDuff.Mode.SRC_ATOP)
        shown = false
    }
    private var showing: String? = null

    init {
        frame.addView(backdrop, 0, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    fun apply() {
        val border = activity.dpi(Settings(activity).border)
        val params = game.layoutParams as FrameLayout.LayoutParams
        if (params.leftMargin != border) {
            params.setMargins(border, border, border, border)
            game.layoutParams = params
        }
        backdrop.shown = border > 0
        if (border > 0) loadBackdrop()
    }

    private fun loadBackdrop() {
        val paths = Paths(activity)
        val save = Saves.newest(paths)
        val key = save?.let(Saves::previewKey) ?: "terrain"
        if (key == showing) return
        showing = key
        background("border", {
            val picture = save?.let { Saves.preview(it, SAMPLE_SIZE) }
                ?: BitmapFactory.decodeFile(File(paths.baseGraphics, GRASS).path,
                                            BitmapFactory.Options().apply { inSampleSize = SAMPLE_SIZE })
            picture?.let(::soften)
        }) { soft -> if (showing == key) backdrop.setImageBitmap(soft.getOrNull()) }
    }

    private fun soften(picture: Bitmap): Bitmap {
        val w = SOFT_WIDTH
        val h = maxOf(1, picture.height * w / picture.width)
        val pixels = IntArray(w * h)
        val blurredRows = IntArray(w * h)
        Bitmap.createScaledBitmap(picture, w, h, true).getPixels(pixels, 0, w, 0, 0, w, h)
        repeat(BLUR_PASSES) {
            for (row in 0 until h) blurLine(pixels, blurredRows, row * w, 1, w)
            for (column in 0 until w) blurLine(blurredRows, pixels, column, w, h)
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun blurLine(src: IntArray, dst: IntArray, start: Int, step: Int, length: Int) {
        for (i in 0 until length) {
            var r = 0; var g = 0; var b = 0; var n = 0
            for (k in maxOf(0, i - BLUR_RADIUS)..minOf(length - 1, i + BLUR_RADIUS)) {
                val p = src[start + k * step]
                r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF; n++
            }
            dst[start + i * step] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
        }
    }

    companion object {
        private const val SOFT_WIDTH = 160
        /** Half the backdrop's light. */
        private const val DIM = 0x80000000.toInt()
        /** Pictures are read at half size: they shrink to [SOFT_WIDTH] anyway. */
        private const val SAMPLE_SIZE = 2
        private const val BLUR_RADIUS = 2
        private const val BLUR_PASSES = 2
        private const val GRASS = "terrain/grass-1.png"
    }
}

/** The launcher that's already open, not one more on top of it each time the game hands back. */
private fun toLauncher(activity: Activity) = activity.startActivity(Intent(activity, LauncherActivity::class.java)
    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
