package app.pocketfoundry.core.game

import app.pocketfoundry.core.system.Paths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GameImportTest {
    @get:Rule val folder = TemporaryFolder()
    private val paths by lazy { Paths(folder.root, folder.root) }

    /** The first 20 bytes of a 64-bit ELF for [machine]: what refusal reads. */
    private fun elf(machine: Int) = ByteArray(64).also {
        it[0] = 0x7f; it[1] = 'E'.code.toByte(); it[2] = 'L'.code.toByte(); it[3] = 'F'.code.toByte(); it[4] = 2
        it[18] = (machine and 0xff).toByte(); it[19] = (machine shr 8).toByte()
    }

    private fun game(program: ByteArray?, vararg files: String) = folder.newFolder().also { dir ->
        program?.let { File(dir, "Spacebox").writeBytes(it) }
        for (path in files) File(dir, path).apply { parentFile.mkdirs() }.writeText("")
    }

    @Test fun `the Linux arm64 release is played`() {
        assertNull(GameImport.refusal(paths, game(elf(0xB7), "Resources/default_input.json")))
    }

    @Test fun `the x64 build is refused for its processor`() {
        assertEquals("That Spacebox is built for another processor or system: import the Linux arm64 zip",
                     GameImport.refusal(paths, game(elf(0x3E), "Resources/default_input.json")))
    }

    @Test fun `the macOS build, not an ELF file, is refused too`() {
        val macho = byteArrayOf(0xcf.toByte(), 0xfa.toByte(), 0xed.toByte(), 0xfe.toByte()) + ByteArray(60)
        assertEquals("That Spacebox is built for another processor or system: import the Linux arm64 zip",
                     GameImport.refusal(paths, game(macho, "Resources/default_input.json")))
    }

    @Test fun `the Windows build is named as such`() {
        assertEquals("That's the Windows build: import the Linux arm64 zip",
                     GameImport.refusal(paths, game(null, "Spacebox.exe", "Resources/default_input.json")))
    }

    @Test fun `a release without Resources is refused`() {
        assertEquals("That Spacebox release has no Resources folder", GameImport.refusal(paths, game(elf(0xB7))))
    }

    @Test fun `a zip's top folder is dropped and paths out of the game are skipped`() {
        assertEquals("Resources/a.json", GameImport.inGame("Spacebox_v0.1.6_linux_arm64/Resources/a.json"))
        assertEquals("Spacebox", GameImport.inGame("Spacebox"))
        assertNull(GameImport.inGame("../evil"))
        assertNull(GameImport.inGame("Resources/../../evil"))
    }
}
