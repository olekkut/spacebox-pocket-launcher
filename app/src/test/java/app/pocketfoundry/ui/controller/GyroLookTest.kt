package app.pocketfoundry.ui.controller

import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Test

class GyroLookTest {
    private val out = FloatArray(2)

    @Test fun `held sideways, the phone's own axes become the screen's`() {
        // Landscape with the top to the left: the phone's y points left, its x up.
        GyroLook.toScreen(1f, 2f, Surface.ROTATION_90, out)
        assertEquals(-2f, out[0], 0f)
        assertEquals(1f, out[1], 0f)
        GyroLook.toScreen(1f, 2f, Surface.ROTATION_270, out)
        assertEquals(2f, out[0], 0f)
        assertEquals(-1f, out[1], 0f)
        GyroLook.toScreen(1f, 2f, Surface.ROTATION_0, out)
        assertEquals(1f, out[0], 0f)
        assertEquals(2f, out[1], 0f)
    }

    @Test fun `turning left looks left, tipping the top towards you looks up`() {
        val (left, _) = GyroLook.motion(0f, 1f, 0.01f, GyroLook.PIXELS_PER_RADIAN)
        assertEquals(-5f, left, 0.001f)
        val (_, up) = GyroLook.motion(1f, 0f, 0.01f, GyroLook.PIXELS_PER_RADIAN)
        assertEquals(-5f, up, 0.001f)
    }

    @Test fun `a tremble below the dead zone moves nothing`() {
        assertEquals(0f to 0f, GyroLook.motion(0.02f, -0.02f, 0.01f, GyroLook.PIXELS_PER_RADIAN))
    }
}
