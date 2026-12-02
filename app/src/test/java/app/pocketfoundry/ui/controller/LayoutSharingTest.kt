package app.pocketfoundry.ui.controller

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LayoutSharingTest {
    private val layout = JSONObject().put("sets", JSONObject().put("game", JSONObject())).put("opacity", 0.55)

    @Test
    fun `a shared layout reads back, words round it too`() {
        val shared = LayoutSharing.wrap(layout)
        assertEquals(0.55, LayoutSharing.read(shared)!!.getDouble("opacity"), 0.0)
        assertEquals(0.55, LayoutSharing.read("My layout:\n$shared\nhave fun")!!.getDouble("opacity"), 0.0)
    }

    @Test
    fun `other text is no layout`() {
        assertNull(LayoutSharing.read("hello"))
        assertNull(LayoutSharing.read("""{"sets": {}}"""))
        assertNull(LayoutSharing.read("""{"pocket-launcher-layout": 1, "layout": {"opacity": 1}}"""))
        assertNull(LayoutSharing.read("{ not json }"))
    }
}
