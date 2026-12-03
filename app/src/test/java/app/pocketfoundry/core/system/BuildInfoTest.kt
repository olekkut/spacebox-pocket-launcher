package app.pocketfoundry.core.system

import app.pocketfoundry.ui.kit.PixelHeart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildInfoTest {
    @Test fun plainVersionDropsTheBuildSuffix() {
        assertEquals("0.1.0", BuildInfo.plain("0.1.0-dev+2836740.dirty"))
        assertEquals("0.1.0", BuildInfo.plain("0.1.0-alpha+2836740"))
        assertEquals("0.1.0", BuildInfo.plain("0.1.0"))
    }

    @Test fun linesNameTheTargetAndTheBuild() {
        assertEquals("Target: Spacebox 0.1.6", BuildInfo.target)
        assertTrue(BuildInfo.epoch.startsWith("Epoch 0 Alpha"))
        assertTrue(BuildInfo.launcher("0.1.0-dev+abc").startsWith("Launcher 0.1.0 alpha · build "))
        assertTrue(BuildInfo.summary("0.1.0-dev+abc").contains("target Spacebox 0.1.6"))
    }

    @Test fun heartIsAFullGrid() {
        assertTrue(PixelHeart.PIXELS.all { it.length == PixelHeart.COLUMNS })
        assertEquals(6, PixelHeart.ROWS)
    }
}
