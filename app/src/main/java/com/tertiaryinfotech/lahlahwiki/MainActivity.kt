package com.tertiaryinfotech.lahlahwiki

import android.app.Application
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class WikiApp : Application()

enum class Appearance(val title: String) { Light("Light"), Dark("Dark"), System("System") }

class WikiModel(app: Application) : AndroidViewModel(app) {
    val store = LibraryStore(app)
    private val prefs = app.getSharedPreferences("settings", Application.MODE_PRIVATE)
    private val work = Mutex()   // one change to the library at a time

    var tree by mutableStateOf<List<Node>>(emptyList()); private set
    var index by mutableStateOf(LinkIndex()); private set
    var linkData by mutableStateOf("{\"pages\":[],\"names\":{}}"); private set
    var loading by mutableStateOf(true); private set
    /** The page on screen, as a path in the library. */
    var open by mutableStateOf<String?>(null); private set
    var revision by mutableLongStateOf(0L); private set
    /** The text being edited, or null while reading. */
    var draft by mutableStateOf<String?>(null)
    private var saved = ""
    var message by mutableStateOf<String?>(null)
    var busy by mutableStateOf<String?>(null); private set
    var incoming by mutableStateOf<Incoming?>(null); private set
    var expanded by mutableStateOf(emptySet<String>()); private set
    var appearance by mutableStateOf(Appearance.entries.find { it.name == prefs.getString("appearance", null) } ?: Appearance.Light); private set
    private val history = ArrayDeque<String>()

    val isDirty get() = draft != null && draft != saved

    init { task(null) { store.prepare() } }

    /** Runs `block` off the main thread, then lists the library again. */
    private fun task(label: String?, then: (() -> Unit)? = null, block: () -> Unit) {
        viewModelScope.launch {
            busy = label
            try {
                work.withLock {
                    withContext(Dispatchers.IO) { block() }
                    refresh()
                }
                then?.invoke()
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { message = e.message ?: "Something went wrong."
            } finally { busy = null; loading = false }
        }
    }

    private suspend fun refresh() {
        val (newTree, newIndex, data) = withContext(Dispatchers.IO) {
            val i = LinkIndex.build(store.root)
            Triple(store.tree(), i, i.scriptData())
        }
        index = newIndex; tree = newTree; linkData = data
        open?.let { path -> if (!store.file(path).exists()) { open = null; draft = null } else revision = store.file(path).lastModified() }
        history.removeAll { !store.file(it).exists() }
    }

    fun label(node: Node): String {
        if (node.isFolder) return if (node.name == Wiki.SOURCES) "Sources" else Wiki.prettyFolder(node.name)
        val title = index.pages[node.path]?.title ?: return if (Wiki.isPage(node.name)) Wiki.prettyPage(node.name) else node.name
        // "Scenario 1 · Topic" inside Topic shows as "Scenario 1".
        val places = node.path.split('/').dropLast(1).flatMap { listOf(it, Wiki.prettyFolder(it)) }.map(LinkIndex::normalize).toSet()
        val parts = title.split(" · ").toMutableList()
        while (parts.size > 1 && LinkIndex.normalize(parts.last()) in places) parts.removeAt(parts.lastIndex)
        return parts.joinToString(" · ")
    }

    fun sections(): List<Pair<Wiki.Section, List<Node>>> = tree.groupBy { Wiki.section(index.pages["${it.path}/${Wiki.INDEX}"]?.tags.orEmpty()) }
        .toSortedMap().map { (section, topics) -> section to topics.sortedWith(compareBy(Wiki.naturalOrder) { label(it) }) }

    fun toggle(path: String) { expanded = if (path in expanded) expanded - path else expanded + path }

    /** Opens a page, or a folder's `index.html`. */
    fun show(path: String, remember: Boolean = true) {
        val target = when {
            store.file(path).isDirectory -> "$path/${Wiki.INDEX}".takeIf { store.file(it).exists() } ?: run { toggle(path); return }
            store.file(path).exists() -> path
            else -> { message = "There is no page at this link."; return }
        }
        if (remember) open?.takeIf { it != target }?.let(history::addLast)
        draft = null
        open = target
        revision = store.file(target).lastModified()
        // Reveal it in the topic list.
        val folders = target.split('/').dropLast(1)
        expanded = expanded + folders.indices.map { folders.take(it + 1).joinToString("/") }.filter { it != Wiki.INDEX }
    }

    fun back() {
        draft = null
        val previous = history.removeLastOrNull()
        if (previous == null) open = null else show(previous, remember = false)
    }

    fun close() { history.clear(); open = null; draft = null }

    fun edit() {
        val path = open ?: return
        viewModelScope.launch {
            try { saved = withContext(Dispatchers.IO) { store.file(path).readText() }; draft = saved }
            catch (e: Exception) { message = "This page couldn't be read." }
        }
    }

    fun save() {
        val path = open ?: return
        val text = draft ?: return
        // The draft stays open until the page is really on disk.
        task(null, then = { if (draft == text) draft = null; saved = text }) { store.write(path, text) }
    }

    fun setTags(path: String, tags: List<String>) = task(null) {
        store.write(path, Wiki.writeTags(store.file(path).readText(), tags))
    }

    private fun create(make: () -> String) {
        var made = ""
        task(null, then = { show(made) }) { made = make() }
    }
    fun newFolder(parent: String, name: String) = create { store.createFolder(parent, name) }
    fun newPage(folder: String, title: String) = create { store.createPage(folder, title) }

    fun rename(path: String, name: String) {
        var made = ""
        val current = open
        task(null, then = {
            if (current != null && (current == path || current.startsWith("$path/"))) { history.clear(); show(made + current.removePrefix(path), false) }
        }) { made = store.rename(path, name) }
    }

    fun delete(path: String) {
        open?.let { if (it == path || it.startsWith("$path/")) close() }
        task("Deleting…") { store.delete(path) }
    }

    fun importFolder(uri: Uri) = import { store.readFolder(uri) }
    fun importZip(uri: Uri) = import {
        val name = getApplication<Application>().contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
        store.readZip(uri, name)
    }

    private fun import(read: () -> Incoming) {
        var found: Incoming? = null
        task("Reading topics…", then = { found?.let { if (it.clashes.isEmpty()) accept(it, false) else incoming = it } }) { found = read() }
    }

    fun accept(from: Incoming, replace: Boolean) {
        incoming = null
        if (replace) open?.let { path -> if (path.substringBefore('/') in from.clashes) close() }
        var count = 0
        task("Adding topics…", then = { message = if (count == 1) "1 topic added." else "$count topics added." }) { count = store.accept(from, replace) }
    }

    fun discardImport() { incoming = null; task(null) { store.discard() } }

    fun export(uri: Uri) = task("Exporting…", then = { message = "Library exported." }) { store.export(uri) }

    fun choose(value: Appearance) { appearance = value; prefs.edit().putString("appearance", value.name).apply() }
}

class MainActivity : ComponentActivity() {
    private val model: WikiModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val dark = when (model.appearance) {
                Appearance.Light -> false
                Appearance.Dark -> true
                Appearance.System -> isSystemInDarkTheme()
            }
            LaunchedEffect(dark) {
                val clear = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(style, style)
            }
            WikiTheme(dark) { RootScreen(model, dark) }
        }
    }
}
