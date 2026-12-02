package app.pocketfoundry.core.saves

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.util.Log
import android.webkit.MimeTypeMap
import app.pocketfoundry.core.system.Paths
import app.pocketfoundry.core.system.TAG
import app.pocketfoundry.R
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/**
 * Spacebox's folders in the Files app and file pickers, so players bring worlds, structures (.sbs) and mods without a
 * computer: "/Spacebox" is the game's data (Worlds, Structures, Multiplayer, Settings.json), "/Mods" its Mods folder.
 * Dot files and the multiplayer login (credentials.json) stay hidden. Document ids are "/" (the two folders), then a
 * folder's name and a path in it.
 */
class GameFilesProvider : DocumentsProvider() {
    /** The top's folders: Mods once a game is imported. Worlds and Structures are made here, so it's plain where to put them. */
    private val folders by lazy {
        val paths = Paths(context!!)
        File(paths.spaceboxData, "Worlds").mkdirs()
        File(paths.spaceboxData, "Structures").mkdirs()
        linkedMapOf("Spacebox" to paths.spaceboxData, "Mods" to paths.gameMods)
            .mapValues { it.value.canonicalFile }
    }
    /** The top, which isn't a real folder: [folders] are in it. */
    private val base by lazy { File(Paths(context!!).files, ".files-top") }

    override fun onCreate() = true

    override fun queryRoots(projection: Array<String>?): Cursor = MatrixCursor(projection ?: ROOT_COLUMNS).apply {
        newRow()
            .add(Root.COLUMN_ROOT_ID, ROOT)
            .add(Root.COLUMN_DOCUMENT_ID, "/")
            .add(Root.COLUMN_TITLE, context!!.getString(R.string.app_name))
            .add(Root.COLUMN_SUMMARY, "Pocket Launcher for Spacebox files")
            .add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE or Root.FLAG_SUPPORTS_IS_CHILD)
            .add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
            .add(Root.COLUMN_AVAILABLE_BYTES, folders.getValue("Spacebox").freeSpace)
            .add(Root.COLUMN_MIME_TYPES, "*/*")
    }

    override fun queryDocument(documentId: String, projection: Array<String>?): Cursor =
        MatrixCursor(projection ?: DOCUMENT_COLUMNS).apply { add(file(documentId)) }

    override fun queryChildDocuments(parentId: String, projection: Array<String>?, sortOrder: String?): Cursor =
        MatrixCursor(projection ?: DOCUMENT_COLUMNS).apply {
            val parent = file(parentId)
            (if (parent == base) folders.values.filter { it.exists() } else parent.listFiles()?.filterNot(::hidden))?.forEach { add(it) }
            setNotificationUri(context!!.contentResolver, DocumentsContract.buildChildDocumentsUri(authority(context!!), parentId))
        }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor =
        ParcelFileDescriptor.open(file(documentId), ParcelFileDescriptor.parseMode(mode))

    override fun isChildDocument(parentId: String, documentId: String) =
        if (parentId == "/") documentId != "/" else documentId.startsWith(parentId.trimEnd('/') + "/")

    /** A name already taken gets " (1)", " (2)"… before its extension, as Files expects. */
    override fun createDocument(parentId: String, mimeType: String, displayName: String): String {
        val parent = file(parentId)
        if (parent == base) throw IOException("Put it in Spacebox or Mods")
        if (!isPlainName(displayName)) throw IOException("Couldn't create $displayName")
        if (displayName.startsWith(".")) throw IOException("Names starting with a dot stay hidden")
        val isDir = mimeType == Document.MIME_TYPE_DIR
        var file = File(parent, displayName)
        var n = 1
        while (file.exists() || hidden(file)) file = File(parent, numberedName(displayName, n++, isDir))
        val made = if (isDir) file.mkdir() else file.createNewFile()
        if (!made) throw IOException("Couldn't create $displayName")
        changed(parent)
        return id(file)
    }

    override fun deleteDocument(documentId: String) {
        val file = file(documentId)
        if (file == base || file in folders.values || !file.deleteRecursively()) throw IOException("Couldn't delete ${file.name}")
        changed(file.parentFile!!)
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        val file = file(documentId)
        val renamed = File(file.parentFile, displayName)
        if (file == base || file in folders.values || !isPlainName(displayName) || renamed.exists() || hidden(renamed) || !file.renameTo(renamed)) {
            throw IOException("Couldn't rename ${file.name}")
        }
        changed(file.parentFile!!)
        return id(renamed)
    }

    private fun MatrixCursor.add(file: File) {
        val top = file == base
        val folder = file in folders.values
        var flags = when {
            top -> 0
            file.isDirectory -> Document.FLAG_DIR_SUPPORTS_CREATE
            else -> Document.FLAG_SUPPORTS_WRITE
        }
        if (!top && !folder) flags = flags or Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME
        newRow()
            .add(Document.COLUMN_DOCUMENT_ID, id(file))
            .add(Document.COLUMN_DISPLAY_NAME, if (top) context!!.getString(R.string.app_name) else
                folders.entries.firstOrNull { it.value == file }?.key ?: file.name)
            .add(Document.COLUMN_MIME_TYPE, if (top) Document.MIME_TYPE_DIR else mime(file))
            .add(Document.COLUMN_SIZE, if (top || file.isDirectory) null else file.length())
            .add(Document.COLUMN_LAST_MODIFIED, if (top) null else file.lastModified())
            .add(Document.COLUMN_FLAGS, flags)
    }

    /** "/" is the top; "/Spacebox/Worlds/A" is in [folders]' Spacebox. Nothing outside them, nothing hidden. */
    private fun file(documentId: String): File {
        val parts = documentId.trim('/').split('/', limit = 2)
        if (parts[0].isEmpty()) return base
        val folder = folders[parts[0]] ?: throw FileNotFoundException(documentId)
        val file = (if (parts.size == 1) folder else File(folder, parts[1])).canonicalFile
        if ((file != folder && !file.path.startsWith(folder.path + "/")) || hidden(file)) throw FileNotFoundException(documentId)
        return file
    }

    private fun id(file: File): String {
        if (file == base) return "/"
        val (name, folder) = folders.entries.first { file == it.value || file.path.startsWith(it.value.path + "/") }
        return if (file == folder) "/$name" else "/$name/" + file.relativeTo(folder).path
    }

    private fun hidden(file: File) = file.name.startsWith(".") || file.name == "credentials.json"

    /** The game's text files as text, so any text editor offers to open them. */
    private fun mime(file: File): String {
        if (file.isDirectory) return Document.MIME_TYPE_DIR
        val extension = file.extension.lowercase()
        if (extension in TEXT) return "text/plain"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
    }

    private fun changed(dir: File) =
        context!!.contentResolver.notifyChange(DocumentsContract.buildChildDocumentsUri(authority(context!!), id(dir)), null)

    companion object {
        /** The manifest's: the app's id, then .files. */
        private fun authority(context: Context) = "${context.packageName}.files"
        private const val ROOT = "spacebox"

        fun open(activity: Activity) {
            val root = DocumentsContract.buildRootUri(authority(activity), ROOT)
            runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(root, Root.MIME_TYPE_ITEM)) }
                .recoverCatching {
                    activity.startActivity(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
                        .putExtra(DocumentsContract.EXTRA_INITIAL_URI, root))
                }
                .onFailure { Log.w(TAG, "No Files app for the game's folder", it) }
        }

        /**
         * A name for a file in its folder: with a '/' or as "..", it would land in another, maybe outside the game's.
         */
        internal fun isPlainName(name: String) = name.isNotEmpty() && name != "." && name != ".." && '/' !in name

        /** Folders have no extension. */
        internal fun numberedName(name: String, n: Int, isDir: Boolean): String {
            val dot = name.lastIndexOf('.').takeIf { it > 0 && !isDir } ?: name.length
            return name.substring(0, dot) + " ($n)" + name.substring(dot)
        }

        private val TEXT = setOf("json", "ini", "cfg", "lua", "log", "txt", "md")
        private val ROOT_COLUMNS = arrayOf(
            Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_SUMMARY, Root.COLUMN_FLAGS,
            Root.COLUMN_ICON, Root.COLUMN_AVAILABLE_BYTES, Root.COLUMN_MIME_TYPES,
        )
        private val DOCUMENT_COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
        )
    }
}
