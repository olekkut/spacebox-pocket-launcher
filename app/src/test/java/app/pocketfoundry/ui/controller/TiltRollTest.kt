package app.pocketfoundry.ui.controller

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class TiltRollTest {
    /** Gravity's reading on a phone held upright and turned [degrees] anticlockwise: up, seen from the turned phone. */
    private fun turned(degrees: Double): Pair<Float, Float> {
        val r = Math.toRadians(degrees)
        return (9.8 * sin(r)).toFloat() to (9.8 * cos(r)).toFloat()
    }

    @Test
    fun `turned left reads left`() {
        val (x, y) = turned(20.0)
        assertEquals(20f, TiltRoll.wheel(x, y)!!, 0.01f)
    }

    @Test
    fun `flat on a table reads nothing`() {
        assertNull(TiltRoll.wheel(0.5f, 0.3f))
    }

    @Test
    fun `left holds Q, right E, level neither`() {
        assertEquals(KeyEvent.KEYCODE_Q, TiltRoll.key(20f, 0))
        assertEquals(KeyEvent.KEYCODE_E, TiltRoll.key(-20f, 0))
        assertEquals(0, TiltRoll.key(5f, 0))
        assertEquals(0, TiltRoll.key(null, KeyEvent.KEYCODE_Q))
    }

    @Test
    fun `a held key lets go only nearer level`() {
        assertEquals(0, TiltRoll.key(12f, 0))
        assertEquals(KeyEvent.KEYCODE_Q, TiltRoll.key(12f, KeyEvent.KEYCODE_Q))
        assertEquals(0, TiltRoll.key(5f, KeyEvent.KEYCODE_Q))
        assertEquals(0, TiltRoll.key(-20f, KeyEvent.KEYCODE_Q))
    }
}
