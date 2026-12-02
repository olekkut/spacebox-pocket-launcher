package app.pocketfoundry.ui.controller

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import app.pocketfoundry.core.system.Settings
import com.termux.x11.MainActivity
import com.termux.x11.input.InputStub

/**
 * Settings -> Controls -> Gyroscope: turning the phone turns the camera. The gyroscope's turn rates become the mouse's
 * relative motion, as the trackpad's (PointerGestures.trackpadMove), so the game sees a mouse either way and both work
 * together: the phone aims, a finger makes the big turns. Looking out of the back of the phone: turned left, the view
 * goes left; its top tipped towards you, as a camera is raised, the view goes up.
 */
class GyroLook(private val activity: MainActivity, private val paused: () -> Boolean) : SensorEventListener {
    private val sensors = activity.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gyroscope: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private var listening = false
    private var last = 0L
    private var pixelsPerRadian = 0f
    private var restX = 0f
    private var restY = 0f
    private val screen = FloatArray(2)

    /** Listens if the player turned it on and the phone has a gyroscope. */
    fun start() {
        val speed = Settings(activity).gyroSpeed
        if (speed <= 0 || gyroscope == null) return stop()
        pixelsPerRadian = PIXELS_PER_RADIAN * speed / 100f
        if (listening) return
        listening = sensors.registerListener(this, gyroscope, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        if (listening) sensors.unregisterListener(this)
        listening = false
        last = 0L
        restX = 0f
        restY = 0f
    }

    override fun onSensorChanged(event: SensorEvent) {
        val previous = last
        last = event.timestamp
        if (previous == 0L || paused()) {
            restX = 0f
            restY = 0f
            return
        }
        // A gap (the app was away) moves nothing.
        val seconds = ((event.timestamp - previous) / 1e9f).takeIf { it in 0f..MAX_STEP_S } ?: return
        @Suppress("DEPRECATION")   // Activity.getDisplay needs Android 11
        val rotation = activity.windowManager.defaultDisplay.rotation
        toScreen(event.values[0], event.values[1], rotation, screen)
        val (dx, dy) = motion(screen[0], screen[1], seconds, pixelsPerRadian)
        restX += dx
        restY += dy
        val x = restX.toInt()
        val y = restY.toInt()
        if (x != 0 || y != 0) {
            activity.lorieView.sendMouseEvent(x.toFloat(), y.toFloat(), InputStub.BUTTON_UNDEFINED, false, true)
            restX -= x
            restY -= y
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}

    companion object {
        /** The mouse's pixels for a radian turned, at 100%: about 9 a degree. */
        const val PIXELS_PER_RADIAN = 500f
        /** Turn rates below this, in radians a second, are a hand's tremble or the sensor's drift: they move nothing. */
        const val DEAD_ZONE = 0.03f
        /** Readings further apart than this are a gap, not a turn. */
        private const val MAX_STEP_S = 0.2f

        /**
         * The phone's turn rates about its own x and y axes (portrait's right and up) as the screen's, [rotation] (a
         * Surface.ROTATION_*) as Android turns it: x to the screen's right, y to its top.
         */
        fun toScreen(x: Float, y: Float, rotation: Int, out: FloatArray) {
            when (rotation) {
                Surface.ROTATION_90 -> { out[0] = -y; out[1] = x }
                Surface.ROTATION_180 -> { out[0] = -x; out[1] = -y }
                Surface.ROTATION_270 -> { out[0] = y; out[1] = -x }
                else -> { out[0] = x; out[1] = y }
            }
        }

        /**
         * The mouse's move for turn rates [x] and [y] about the screen's axes over [seconds]. Turning about the screen's
         * up (y, left positive) moves the view sideways; about its right (x, the top tipping towards you positive), up
         * and down. X's y grows downwards.
         */
        fun motion(x: Float, y: Float, seconds: Float, pixelsPerRadian: Float): Pair<Float, Float> {
            val dx = if (kotlin.math.abs(y) < DEAD_ZONE) 0f else -y * seconds * pixelsPerRadian
            val dy = if (kotlin.math.abs(x) < DEAD_ZONE) 0f else -x * seconds * pixelsPerRadian
            return dx to dy
        }
    }
}
