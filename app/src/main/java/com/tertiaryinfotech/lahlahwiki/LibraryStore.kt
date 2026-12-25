package com.tertiaryinfotech.lahlahwiki

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A folder or file in the library, listed the way the sidebar shows it. */
data class Node(val path: String, val name: String, val isFolder: Boolean, val children: List<Node>, val pageCount: Int)

/** Topics read from a folder or ZIP and waiting to be put in the library. */
class Incoming(val staging: File, val topics: List<File>, val clashes: List<String>)

/** The library on this device: ordinary folders and files in the app's private storage. */
class LibraryStore(private val context: Context) {
    val root = File(context.filesDir, "library")
    private val staging = File(context.cacheDir, "import")

    /** Creates the library with the page template, the offline page libraries and the welcome topic. */
    fun prepare() {
        staging.deleteRecursively()
        val fresh = !root.exists()
        root.mkdirs()
        val bundled = "LibraryTemplate"
        for (item in context.assets.list(bundled).orEmpty()) {
            if (item.startsWith("_")) copyAsset("$bundled/$item", File(root, item))
            else if (fresh && item.startsWith("Welcome")) copyAsset("$bundled/$item", File(root, item))
        }
    }

    /** Never overwrites: a page library or template the person brought with their wiki stays. */
    private fun copyAsset(from: String, to: File) {
        val children = context.assets.list(from).orEmpty()
        if (children.isNotEmpty()) {
            to.mkdirs()
            children.forEach { copyAsset("$from/$it", File(to, it)) }
        } else if (!to.exists()) {
            val part = File(to.parentFile, ".${to.name}.part")
            context.assets.open(from).use { input -> part.outputStream().use(input::copyTo) }
            part.renameTo(to)
        }
    }

    fun file(path: String): File {
        val file = File(root, path).canonicalFile
        require(file == root.canonicalFile || file.path.startsWith(root.canonicalPath + File.separator)) { "Outside the library" }
        return file
    }

    fun tree(): List<Node> = list(root, "")

    private fun list(folder: File, path: String): List<Node> = folder.listFiles().orEmpty()
        .filter { Wiki.isListed(it.name) && !(it.isFile && it.name.lowercase() == Wiki.INDEX) }
        // At the top level only topics (folders) count; loose files there belong to the library itself.
        .filter { path.isNotEmpty() || it.isDirectory }
        .map { file ->
            val childPath = if (path.isEmpty()) file.name else "$path/${file.name}"
            val children = if (file.isDirectory) list(file, childPath) else emptyList()
            val own = if (file.isDirectory) (if (File(file, Wiki.INDEX).exists()) 1 else 0) else if (Wiki.isPage(file.name)) 1 else 0
            Node(childPath, file.name, file.isDirectory, children, own + children.sumOf { it.pageCount })
        }

    // MARK: writing

    /** Writes beside the page first, so an interrupted save never leaves half a page. */
    fun write(path: String, text: String) {
        val target = file(path)
        val part = File(target.parentFile, ".${target.name}.part")
        part.writeText(text)
        if (!part.renameTo(target)) { part.delete(); throw IOException("The page couldn't be saved.") }
    }

    private fun newHtml(folder: String, title: String, home: Boolean): String {
        val template = File(root, Wiki.TEMPLATE).takeIf(File::exists)?.readText().orEmpty()
        return Wiki.pageHtml(template, folder.split('/').filter(String::isNotEmpty), title, home, LocalDate.now().toString())
    }

    /** A new topic (`parent` empty) or numbered subtopic. Returns its path. */
    fun createFolder(parent: String, rawName: String): String {
        var name = Wiki.safeName(rawName) ?: throw IOException("Please enter a name.")
        val title = Wiki.prettyFolder(name)
        if (parent.isNotEmpty() && name == title) {
            val last = file(parent).listFiles().orEmpty().filter(File::isDirectory)
                .mapNotNull { it.name.substringBefore(' ').toIntOrNull() }.maxOrNull() ?: 0
            name = "%02d %s".format(last + 1, name)
        }
        val path = if (parent.isEmpty()) name else "$parent/$name"
        val folder = file(path)
        if (folder.exists()) throw IOException("There is already something named “$name” here.")
        if (!folder.mkdirs()) throw IOException("The folder couldn't be created.")
        write("$path/${Wiki.INDEX}", newHtml(path, title, true))
        if (parent.isEmpty()) write("$path/log.md", "# Log: $title\n\nAppend-only. One line per operation.\n\n## [${LocalDate.now()}] create | topic created\n")
        return path
    }

    fun createPage(folder: String, rawTitle: String): String {
        val title = rawTitle.trim().ifEmpty { throw IOException("Please enter a title.") }
        val stem = Wiki.slug(title)
        var path = "$folder/$stem.html"
        var n = 2
        while (file(path).exists()) path = "$folder/$stem-${n++}.html"
        write(path, newHtml(folder, title, false))
        return path
    }

    fun rename(path: String, rawName: String): String {
        val old = file(path)
        var name = Wiki.safeName(rawName) ?: throw IOException("Please enter a name.")
        if (old.isFile && !name.contains('.')) name += "." + old.extension
        if (name == old.name) return path
        val newPath = if ('/' in path) path.substringBeforeLast('/') + "/" + name else name
        val target = file(newPath)
        // A change of capitals only is the same file to some file systems.
        if (target.exists() && !name.equals(old.name, ignoreCase = true)) throw IOException("There is already something named “$name” here.")
        if (!old.renameTo(target)) throw IOException("It couldn't be renamed.")
        return newPath
    }

    fun delete(path: String) {
        require(path.isNotEmpty())
        if (!file(path).deleteRecursively()) throw IOException("It couldn't be deleted.")
    }

    // MARK: import and export

    fun readFolder(tree: Uri): Incoming {
        staging.deleteRecursively()
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val name = context.contentResolver.query(DocumentsContract.buildDocumentUriUsingTree(tree, rootId),
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
        val base = File(staging, "in/" + (Wiki.safeName(name ?: "") ?: "Imported topic"))
        copyTree(tree, rootId, base)
        return incoming(base)
    }

    private fun copyTree(tree: Uri, folderId: String, to: File) {
        to.mkdirs()
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE)
        val rows = ArrayList<Triple<String, String, String?>>()
        context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, folderId), columns, null, null, null)
            ?.use { while (it.moveToNext()) rows += Triple(it.getString(0), it.getString(1) ?: "", it.getString(2)) }
        for ((id, name, type) in rows) {
            if (name.isEmpty() || name.startsWith(".") || '/' in name || name == "..") continue
            if (type == DocumentsContract.Document.MIME_TYPE_DIR) copyTree(tree, id, File(to, name))
            else context.contentResolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, id))
                ?.use { input -> File(to, name).outputStream().use(input::copyTo) }
        }
    }

    fun readZip(uri: Uri, displayName: String?): Incoming {
        staging.deleteRecursively()
        val base = File(staging, "in/" + (Wiki.safeName(displayName?.substringBeforeLast('.') ?: "") ?: "Imported topic"))
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("The file couldn't be opened.")
        input.use { unzip(it, base) }
        return incoming(base)
    }

    private fun incoming(base: File): Incoming {
        val topics = findTopics(base)
        if (topics.isEmpty()) { staging.deleteRecursively(); throw IOException("No topics found. A topic is a folder of HTML pages.") }
        return Incoming(base, topics, topics.map { it.name }.filter { File(root, it).exists() })
    }

    /** Puts the topics in the library. `replace`: a topic of the same name is swapped for the new
     *  one; otherwise the new one is kept beside it under a numbered name. */
    fun accept(incoming: Incoming, replace: Boolean): Int {
        incoming.topics.first().parentFile?.let { parent ->
            // The page libraries that travel with a whole library: add what is missing here.
            File(parent, "_assets").takeIf { it.isDirectory && parent.path.startsWith(staging.path) }?.let { assets ->
                assets.walkTopDown().filter(File::isFile).forEach { f ->
                    val to = File(File(root, "_assets"), f.relativeTo(assets).path)
                    if (!to.exists()) { to.parentFile?.mkdirs(); f.copyTo(to) }
                }
            }
        }
        for (topic in incoming.topics) {
            var target = File(root, topic.name)
            var old: File? = null
            if (target.exists()) {
                if (replace) {
                    old = File(context.cacheDir, "replaced-${System.nanoTime()}")
                    if (!target.renameTo(old)) throw IOException("“${topic.name}” couldn't be replaced.")
                } else {
                    var n = 2
                    while (target.exists()) target = File(root, "${topic.name} ${n++}")
                }
            }
            if (!topic.renameTo(target)) {
                old?.renameTo(target)
                throw IOException("“${topic.name}” couldn't be added.")
            }
            old?.deleteRecursively()
        }
        staging.deleteRecursively()
        return incoming.topics.size
    }

    fun discard() { staging.deleteRecursively() }

    /** The whole library as a ZIP that opens in LahLah Wiki on any platform. */
    fun export(to: Uri) {
        val output = context.contentResolver.openOutputStream(to, "wt") ?: throw IOException("The file couldn't be created.")
        ZipOutputStream(output.buffered()).use { zip ->
            root.walkTopDown().filter { it.isFile && !it.name.startsWith(".") }.forEach { file ->
                zip.putNextEntry(ZipEntry("LahLah Wiki/" + file.relativeTo(root).invariantSeparatorsPath))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    companion object {
        private const val MAX_BYTES = 2L * 1024 * 1024 * 1024

        /** Unpacks into `base`. An entry that would land outside it stops the import. */
        fun unzip(input: InputStream, base: File) {
            base.mkdirs()
            var total = 0L
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val parts = entry.name.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }
                    if (parts.any { it == ".." }) throw IOException("This ZIP file isn't safe to open.")
                    if (parts.isEmpty() || parts.any { it.startsWith(".") || it == "__MACOSX" }) continue
                    val file = File(base, parts.joinToString("/"))
                    if (!file.canonicalPath.startsWith(base.canonicalPath + File.separator)) throw IOException("This ZIP file isn't safe to open.")
                    if (entry.isDirectory) { file.mkdirs(); continue }
                    file.parentFile?.mkdirs()
                    file.outputStream().use { out ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val n = zip.read(buffer)
                            if (n < 0) break
                            total += n
                            if (total > MAX_BYTES) throw IOException("This ZIP file is too large.")
                            out.write(buffer, 0, n)
                        }
                    }
                }
            }
        }

        /** A folder is one topic, or a library whose folders are topics. */
        fun findTopics(base: File): List<File> {
            fun hasPages(f: File) = f.walkTopDown().any { it.isFile && Wiki.isPage(it.name) }
            val folders = base.listFiles().orEmpty().filter { it.isDirectory && Wiki.isListed(it.name) }
            val isLibrary = File(base, Wiki.TEMPLATE).exists() || File(base, "_assets").isDirectory
            val hasIndex = File(base, Wiki.INDEX).exists()
            val looseWithSubtopics = folders.any { Wiki.prettyFolder(it.name) != it.name || it.name == Wiki.SOURCES }
            return when {
                isLibrary -> folders.filter(::hasPages)
                hasIndex || looseWithSubtopics -> listOf(base).filter(::hasPages)
                // A ZIP usually wraps everything in one folder, which may itself be a library.
                folders.size == 1 -> findTopics(folders[0])
                folders.isNotEmpty() -> folders.filter(::hasPages)
                else -> listOf(base).filter(::hasPages)
            }
        }
    }
}
