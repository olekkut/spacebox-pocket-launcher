package app.pocketfoundry.ui.screens.launcher

import android.graphics.Typeface
import android.widget.ScrollView
import app.pocketfoundry.LauncherActivity
import app.pocketfoundry.core.system.Paths
import app.pocketfoundry.ui.kit.Dropdown
import app.pocketfoundry.ui.kit.Factorio
import app.pocketfoundry.ui.kit.Frame
import app.pocketfoundry.ui.kit.add
import app.pocketfoundry.ui.kit.keepScrollBar
import app.pocketfoundry.ui.kit.label
import app.pocketfoundry.ui.kit.screenWidthDp
import app.pocketfoundry.ui.kit.stack
import java.io.File

/**
 * The licences of everything the app carries: the app's own notice and texts (assets/licenses), then every licence and
 * copyright file the runtime brought (usr/share/licenses, once it's unpacked). One document at a time, picked above.
 */
class LicencesDialog(private val launcher: LauncherActivity) {
    private class Document(val name: String, val read: () -> String)

    fun show() {
        val documents = documents()
        val text = label(launcher, "", 12f, Factorio.TEXT).apply {
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        val scroll = ScrollView(launcher).apply {
            keepScrollBar()
            addView(text)
        }
        fun open(i: Int) {
            text.text = runCatching { documents[i].read() }.getOrElse { "Can't read it: $it" }
            scroll.scrollTo(0, 0)
        }
        val picker = Dropdown(launcher, documents.map { it.name }) { open(it) }
        launcher.host.show("Licences", minOf(WIDTH, launcher.screenWidthDp - MARGIN), "Close") {
            add(picker, height = PICKER_HEIGHT)
            add(stack(launcher, Frame.DEEP, padding = 8) { add(scroll, height = 0, weight = 1f) }, height = HEIGHT, weight = 1f, top = 8)
        }
        picker.selected = 0
        open(0)
    }

    private fun documents(): List<Document> {
        val assets = launcher.assets
        val own = listOf("NOTICE.txt" to "About and credits", "GPL-3.0.txt" to "GPL-3.0", "Apache-2.0.txt" to "Apache-2.0",
                         "OFL-1.1-TitilliumWeb.txt" to "OFL-1.1 (Titillium Web)").map { (file, name) ->
            Document(name) { assets.open("licenses/$file").bufferedReader().use { it.readText() } }
        }
        val root = File(Paths(launcher).prefix, "share/licenses")
        val runtime = root.walkTopDown().filter { it.isFile }.sortedBy { it.path }.map { file ->
            Document("Runtime: ${file.relativeTo(root).path}") { file.readText() }
        }.toList()
        return own + runtime
    }

    private companion object {
        const val WIDTH = 760
        const val MARGIN = 32
        const val HEIGHT = 420
        const val PICKER_HEIGHT = 40
    }
}
