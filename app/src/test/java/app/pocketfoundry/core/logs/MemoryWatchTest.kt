package app.pocketfoundry.core.logs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MemoryWatchTest {
    @Test fun `a reading, from proc's kB`() {
        assertEquals("game 3215 MB (+120 MB swapped), phone free 412 MB, swap free 980 MB",
                     MemoryWatch.describe(3215 * 1024L, 120 * 1024L, 412 * 1024L, 980 * 1024L))
        // Nothing swapped out, and a phone without swap.
        assertEquals("game 3215 MB, phone free 412 MB", MemoryWatch.describe(3215 * 1024L, 0L, 412 * 1024L, null))
    }

    @Test fun `a game's memory in use counts what Android swapped out with what it holds`() {
        assertEquals(1_077_248L, MemoryWatch.inUseKb(mapOf("VmRSS" to 659_456L, "VmSwap" to 417_792L)))
        assertEquals(890_880L, MemoryWatch.inUseKb(mapOf("VmRSS" to 890_880L)))
        assertNull(MemoryWatch.inUseKb(mapOf("VmSwap" to 417_792L)))
    }
}
