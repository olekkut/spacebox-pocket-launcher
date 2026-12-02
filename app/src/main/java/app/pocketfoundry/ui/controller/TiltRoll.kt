package app.pocketfoundry.ui.controller

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.KeyEvent
import com.termux.x11.MainActivity
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Settings -> Controls -> Tilt to roll: the phone held sideways is a steering wheel. Turned left past [PRESS_DEGREES],
 * it holds Q (roll left); right, E; back nearer level than [RELEASE_DEGREES], it lets go. It reads gravity, not the
 * gyroscope's turn rates, so the angle is the phone's own and doesn't drift; it moves no mouse, so it plays alongside
 * Gyroscope look.
 */
class TiltRoll(private val activity: MainActivity, private val keys: () -> KeyOut?, private val paused: () -> Boolean) :
    SensorEventListener {
    private val sensors = activity.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gravity: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_GRAVITY)
        ?: sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var listening = false
    /** The key held now: Q, E, or 0. */
    private var holding = 0
    private val screen = FloatArray(2)

    fun start(on: Boolean) {
        if (!on || gravity == null) return stop()
        if (listening) return
        listening = sensors.registerListener(this, gravity, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        if (listening) sensors.unregisterListener(this)
        listening = false
        hold(0)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (paused()) return hold(0)
        @Suppress("DEPRECATION")   // Activity.getDisplay needs Android 11
        val rotation = activity.windowManager.defaultDisplay.rotation
        GyroLook.toScreen(event.values[0], event.values[1], rotation, screen)
        hold(key(wheel(screen[0], screen[1]), holding))
    }

    private fun hold(code: Int) {
        if (code == holding) return
        val out = keys()
        if (holding != 0) out?.release(intArrayOf(holding))
        holding = code
        if (code != 0) out?.press(intArrayOf(code))
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}

    companion object {
        const val PRESS_DEGREES = 15f
        const val RELEASE_DEGREES = 9f
        /** Lying flat, gravity barely shows in the screen's plane: no wheel to read, in m/s². */
        private const val FLAT = 4f

        /**
         * The wheel's angle in degrees, left (anticlockwise as the player sees it) positive, from gravity's reading
         * along the screen's right ([x]) and up ([y]); null when the phone lies too flat to say.
         */
        fun wheel(x: Float, y: Float): Float? {
            if (hypot(x, y) < FLAT) return null
            return Math.toDegrees(atan2(x, y).toDouble()).toFloat()
        }

        /** The key to hold at [degrees] ([wheel]), holding [now]: past the press angle a key, back inside the release, none. */
        fun key(degrees: Float?, now: Int): Int {
            if (degrees == null) return 0
            val limit = if (now == 0) PRESS_DEGREES else RELEASE_DEGREES
            return when {
                degrees > limit && now != KeyEvent.KEYCODE_E -> KeyEvent.KEYCODE_Q
                degrees < -limit && now != KeyEvent.KEYCODE_Q -> KeyEvent.KEYCODE_E
                else -> 0
            }
        }
    }
}
