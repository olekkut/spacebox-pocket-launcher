package app.pocketfoundry.core.game

import android.content.Context
import android.net.Uri
import android.util.Log
import app.pocketfoundry.core.system.Paths
import app.pocketfoundry.core.system.ProgressInputStream
import app.pocketfoundry.core.system.TAG
import app.pocketfoundry.core.system.Uris
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.zip.ZipInputStream

/**
 * Installs the player's own Spacebox from its Linux arm64 release zip. The app never bundles the game.
 *
 * The release is a native program ("Spacebox": .NET 10, the game and its native libraries in one file) beside its
 * Resources and Mods. The runtime's loader runs it as it runs Factorio; it only has to be built for arm64.
 */
object GameImport {
    /** The installed game's version (from the imported zip's name), or null when there's none the app can play. */
    fun installedVersion(context: Context): String? {
        val paths = Paths(context)
        if (refusal(paths, paths.game) != null || !paths.gameInfo.exists()) return null
        return try {
            JSONObject(paths.gameInfo.readText()).getString("version")
        } catch (e: Exception) {
            Log.w(TAG, "The game's import.json is unreadable: import it again", e)
            null
        }
    }

    /** Why the installed game can't be played, for Welcome: null when it can, or when there's none. */
    fun installedRefusal(context: Context): String? {
        val paths = Paths(context)
        return if (paths.game.exists()) refusal(paths, paths.game) else null
    }

    /** [onPercent] gets how much of the zip has been read. */
    fun import(context: Context, uri: Uri, onPercent: (Int) -> Unit) {
        val paths = Paths(context)
        val started = System.nanoTime()
        val staging = paths.gameStaging
        staging.deleteRecursively()
        staging.mkdirs()
        val name = Uris.displayName(context, uri) ?: "Spacebox"
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Can't open the selected file")
        try {
            ProgressInputStream(input, Uris.size(context, uri), onPercent).use { progress ->
                ZipInputStream(progress).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val path = inGame(entry.name) ?: continue
                        val out = File(staging, path)
                        if (entry.isDirectory) out.mkdirs()
                        else {
                            out.parentFile?.mkdirs()
                            out.outputStream().use { zip.copyTo(it) }
                        }
                    }
                }
            }
        } catch (e: IOException) {
            staging.deleteRecursively()
            throw IOException("That isn't a zip the app can read: ${e.message}", e)
        }
        File(staging, "import.json").writeText(JSONObject()
            .put("version", Regex("""v(\d+(?:\.\d+)+)""").find(name)?.groupValues?.get(1) ?: "imported")
            .put("file", name).toString())
        refusal(paths, staging)?.let {
            staging.deleteRecursively()
            throw IOException(it)
        }
        // Worlds and settings live in the game's folder: a new version keeps them.
        if (paths.game.isDirectory) keepPlayerFiles(paths.game, staging)
        paths.game.deleteRecursively()
        if (!staging.renameTo(paths.game)) throw IOException("Couldn't move the game into place")
        Log.i(TAG, "Imported $name in ${(System.nanoTime() - started) / 1_000_000} ms")
    }

    /** The zip's path inside the game's folder, without a top folder some zips have; null for one outside it. */
    internal fun inGame(name: String): String? {
        val parts = name.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty() || parts.any { it == ".." }) return null
        val inner = if (parts.size > 1 && parts[0].startsWith("Spacebox_")) parts.drop(1) else parts
        return inner.joinToString("/").ifEmpty { null }
    }

    private val PLAYER_FILES = listOf("Worlds", "Logs", "Structures", "Resources/Settings.json", "Multiplayer/client.json")

    private fun keepPlayerFiles(old: File, new: File) {
        for (name in PLAYER_FILES) {
            val from = File(old, name)
            if (!from.exists()) continue
            val to = File(new, name)
            to.deleteRecursively()
            to.parentFile?.mkdirs()
            from.copyRecursively(to, overwrite = true)
        }
    }

    /** Why the unpacked game in [dir] can't be played, or null. */
    fun refusal(paths: Paths, dir: File): String? {
        val program = dir.resolve(paths.gameBinary.relativeTo(paths.game))
        return when {
            !program.isFile -> if (dir.resolve("Spacebox.exe").isFile) "That's the Windows build: import the Linux arm64 zip"
                               else "That isn't a Spacebox release (its Spacebox program is missing)"
            !isArm64Linux(program) -> "That Spacebox is built for another processor or system: import the Linux arm64 zip"
            !dir.resolve("Resources").isDirectory -> "That Spacebox release has no Resources folder"
            else -> null
        }
    }

    /** An ELF file for AArch64: the macOS and x64 builds' programs aren't. */
    internal fun isArm64Linux(file: File): Boolean = runCatching {
        RandomAccessFile(file, "r").use { f ->
            val head = ByteArray(20)
            f.readFully(head)
            val elf = head[0] == 0x7f.toByte() && head[1] == 'E'.code.toByte() && head[2] == 'L'.code.toByte() &&
                head[3] == 'F'.code.toByte()
            val machine = (head[18].toInt() and 0xff) or ((head[19].toInt() and 0xff) shl 8)
            elf && head[4] == 2.toByte() && machine == EM_AARCH64
        }
    }.getOrDefault(false)

    private const val EM_AARCH64 = 0xB7
}
