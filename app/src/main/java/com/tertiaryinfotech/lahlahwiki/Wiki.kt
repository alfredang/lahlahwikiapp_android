package com.tertiaryinfotech.lahlahwiki

import java.io.File
import java.net.URLDecoder

/** The rules of a Topics library, the same as in LahLah Wiki for iPhone, iPad, Mac and Windows. */
object Wiki {
    const val INDEX = "index.html"
    const val SOURCES = "raw"
    const val TEMPLATE = "_template.html"

    /** `"Agent Loop & Tools!"` → `"agent-loop-tools"`. */
    fun slug(title: String): String {
        val out = StringBuilder()
        for (c in title.lowercase()) {
            if (c.isLetterOrDigit()) out.append(c) else if (out.isNotEmpty() && out.last() != '-') out.append('-')
        }
        return out.toString().trimEnd('-').ifEmpty { "untitled" }
    }

    /** `"01 Getting Started"` → `"Getting Started"`. */
    fun prettyFolder(name: String): String {
        val (number, rest) = name.split(" ", limit = 2).let { it[0] to it.getOrNull(1) }
        return if (rest != null && number.isNotEmpty() && number.all(Char::isDigit)) rest else name
    }

    fun prettyPage(fileName: String): String =
        fileName.substringBeforeLast('.').replace('-', ' ').replace('_', ' ').replaceFirstChar(Char::uppercase)

    fun isPage(name: String) = name.substringAfterLast('.', "").lowercase() in setOf("html", "htm")
    fun isMarkdown(name: String) = name.substringAfterLast('.', "").lowercase() in setOf("md", "markdown")
    fun isImage(name: String) = name.substringAfterLast('.', "").lowercase() in setOf("png", "jpg", "jpeg", "gif", "webp", "svg")

    /** Hidden files and `_template.html`, `_assets` and the agent's `CLAUDE.md` are not content. */
    fun isListed(name: String) = !name.startsWith(".") && !name.startsWith("_") && name != "CLAUDE.md"

    /** A name a person typed, as a safe file or folder name. Null when nothing usable is left. */
    fun safeName(raw: String): String? = raw.replace(Regex("""[/\\:*?"<>|\p{Cntrl}]"""), " ")
        .replace(Regex("\\s+"), " ").trim().trimStart('.', '_').trim().take(120).ifEmpty { null }

    fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun decode(s: String) = s.replace("&#x27;", "'").replace("&#39;", "'").replace("&quot;", "\"").replace("&lt;", "<")
        .replace("&gt;", ">").replace("&ndash;", "–").replace("&mdash;", "—").replace("&middot;", "·").replace("&amp;", "&")

    /** `"#Claude Code"` → `"claude-code"`. Keeps what tags like `c++`, `c#` and `node.js` need. */
    fun normalizeTag(raw: String): String {
        val out = StringBuilder()
        for (c in raw.trim().lowercase()) when {
            c.isWhitespace() || c == '-' -> if (out.isNotEmpty() && out.last() != '-') out.append('-')
            c.isLetterOrDigit() || c in "_/+." || (c == '#' && out.isNotEmpty()) -> out.append(c)
        }
        return out.toString().trimEnd('-')
    }

    private val tagMeta = Regex("""<meta\b[^>]*?\sname\s*=\s*(?:"tags"|'tags'|tags(?=[\s/>]))[^>]*>""", RegexOption.IGNORE_CASE)
    private val content = Regex("""\scontent\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
    private val tagPlaces = listOf("""<meta\b[^>]*?\sname\s*=\s*["']?description["']?[^>]*>""", """</title\s*>""", """<head\b[^>]*>""",
        """<html\b[^>]*>""", """<!doctype\b[^>]*>""").map { Regex(it, RegexOption.IGNORE_CASE) }

    private fun headEnd(html: String): Int {
        val end = Regex("</head\\s*>|<body\\b", RegexOption.IGNORE_CASE).find(html)
        return end?.range?.first ?: html.length
    }

    /** The tags of a page. Only its `<head>` counts, so a code sample never registers one. */
    fun readTags(html: String): List<String> {
        val meta = tagMeta.find(html.substring(0, headEnd(html))) ?: return emptyList()
        val list = content.find(meta.value) ?: return emptyList()
        return decode(list.groupValues[1] + list.groupValues[2]).split(",").map(::normalizeTag).filter(String::isNotEmpty).distinct()
    }

    /** `html` with its tags set to `tags`. An empty list removes the meta tag. */
    fun writeTags(html: String, tags: List<String>): String {
        val clean = tags.map(::normalizeTag).filter(String::isNotEmpty).distinct()
        val meta = """<meta name="tags" content="${escape(clean.joinToString(", "))}">"""
        val end = headEnd(html)
        val head = html.substring(0, end)
        val rest = html.substring(end)
        val old = tagMeta.find(head)
        if (old != null) return head.replaceRange(old.range, if (clean.isEmpty()) "" else meta) + rest
        if (clean.isEmpty()) return html
        val place = tagPlaces.firstNotNullOfOrNull { it.find(head) } ?: return meta + "\n" + html
        return head.substring(0, place.range.last + 1) + "\n" + meta + head.substring(place.range.last + 1) + rest
    }

    /** The sidebar section a topic is filed under, from the tags of its `index.html`. */
    fun section(tags: Collection<String>): Section = when {
        tags.any { it == "certification" || it == "certifications" } -> Section.Certifications
        tags.any { it == "math" || it == "mathematics" } -> Section.Math
        "physics" in tags -> Section.Physics
        "swda" in tags -> Section.Swda
        tags.any { it == "exams" || it == "exam-prep" } -> Section.Certifications
        else -> Section.Other
    }

    enum class Section(val title: String) {
        Certifications("Certifications"), Math("Math"), Physics("Physics"), Swda("SWDA"), Other("Topics")
    }

    /** Sorts "Scenario 2" before "Scenario 10". */
    val naturalOrder: Comparator<String> = Comparator { a, b ->
        val x = chunks.findAll(a.lowercase()).map { it.value }.toList()
        val y = chunks.findAll(b.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(x.size, y.size)) {
            val bothNumbers = x[i][0].isDigit() && y[i][0].isDigit()
            val order = if (bothNumbers) x[i].toBigInteger().compareTo(y[i].toBigInteger()) else x[i].compareTo(y[i])
            if (order != 0) return@Comparator order
        }
        x.size - y.size
    }
    private val chunks = Regex("[0-9]+|[^0-9]+")

    // MARK: new pages

    /** A page for `folder` (its path from the library root), styled by the library's template. */
    fun pageHtml(template: String, folders: List<String>, title: String, isFolderHome: Boolean, date: String): String {
        val lede = when {
            isFolderHome && folders.size <= 1 -> "Overview of $title: what it covers and how its subtopics fit together."
            isFolderHome -> "Overview of $title."
            else -> "A short summary of $title."
        }
        val crumbFolders = if (isFolderHome) folders.dropLast(1) else folders
        val depth = folders.size
        val crumbs = crumbFolders.mapIndexed { i, folder ->
            val name = if (i == 0) folder else prettyFolder(folder)
            """<a href="${"../".repeat(depth - 1 - i)}index.html">${escape(name)}</a>"""
        } + "<span>${escape(title)}</span>"
        val eyebrow = when {
            isFolderHome && folders.size <= 1 -> "Topic"
            isFolderHome || folders.size == 1 -> folders.first()
            else -> prettyFolder(folders.last())
        }
        val body = if (isFolderHome) {
            """  <h2>${if (folders.size <= 1) "Subtopics" else "Pages"}</h2>
  <div class="callout tip"><strong>Empty so far</strong>Use + to add ${if (folders.size <= 1) "subtopics and pages" else "pages"}.</div>"""
        } else {
            """  <div class="callout warn"><strong>Draft</strong>This page is a stub. Tap the pencil to write it.</div>

  <h2>Key ideas</h2>
  <ul><li>…</li></ul>"""
        }
        val headEnd = template.indexOf("</head>", ignoreCase = true)
        var head = if (headEnd >= 0) template.substring(0, headEnd + 7)
            else "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n<title>Page</title>\n</head>"
        head = Regex("<title>[\\s\\S]*?</title>").replace(head) { "<title>${escape(title)}</title>" }
        head = Regex("""<meta name="description" content="[^"]*">""")
            .replace(head) { """<meta name="description" content="${escape(lede)}">""" }
        return """$head
<body>
<main>
  <nav class="crumbs">${crumbs.joinToString("<span>›</span>")}</nav>

  <div class="eyebrow">${escape(eyebrow)}</div>
  <h1>${escape(title)}</h1>
  <p class="lede">${escape(lede)}</p>

$body

  <footer>Created $date</footer>
</main>
</body>
</html>
"""
    }
}

/** One HTML page: `path` is its place in the library, with `/` between folders. */
data class WikiPage(
    val path: String, val title: String, val summary: String, val tags: List<String>, val keywords: List<String>,
) {
    /** What the page's row stands for: a folder for its `index.html`. */
    val nodePath: String get() = if (path.substringAfterLast('/').lowercase() == Wiki.INDEX) path.substringBeforeLast('/', "") else path
}

/** Titles, tags and links of every page: search, backlinks and `[[wikilinks]]` come from here. */
class LinkIndex(val pages: Map<String, WikiPage> = emptyMap(), texts: Map<String, String> = emptyMap()) {
    /** Normalised name → page path. */
    val names: Map<String, String>
    private val incoming = HashMap<String, MutableList<String>>()
    private val outgoing = HashMap<String, List<String>>()

    init {
        val names = HashMap<String, String>()
        fun register(name: String, path: String, overwrite: Boolean) {
            val key = normalize(name)
            if (key.isNotEmpty() && (overwrite || key !in names)) names[key] = path
        }
        for (path in pages.keys.sorted()) {
            val stem = path.substringAfterLast('/').substringBeforeLast('.')
            if (stem.lowercase() == "index") {
                val folder = path.substringBeforeLast('/', "").substringAfterLast('/')
                register(folder, path, true)
                register(Wiki.prettyFolder(folder), path, true)
            } else register(stem, path, true)
        }
        for (page in pages.values.sortedBy { it.path }) {
            register(page.title, page.path, false)
            page.title.split(" · ").filter { it.length > 3 }.forEach { register(it, page.path, false) }
        }
        this.names = names
        for ((path, text) in texts) {
            val targets = sortedSetOf<String>()
            for (m in href.findAll(text)) resolveHref(m.groupValues[1], path)?.let(targets::add)
            for (m in wikilink.findAll(text)) names[normalize(m.groupValues[1])]?.let(targets::add)
            targets.remove(path)
            outgoing[path] = targets.toList()
            targets.forEach { incoming.getOrPut(it) { mutableListOf() }.add(path) }
        }
    }

    fun backlinks(path: String) = incoming[path].orEmpty().mapNotNull(pages::get).sortedBy { it.title }
    fun outlinks(path: String) = outgoing[path].orEmpty().mapNotNull(pages::get).sortedBy { it.title }
    val tags: List<Pair<String, Int>> by lazy {
        pages.values.flatMap { it.tags }.groupingBy { it }.eachCount().toList().sortedWith(compareBy(Wiki.naturalOrder) { it.first })
    }

    private fun resolveHref(raw: String, from: String): String? {
        val link = raw.substringBefore('#').substringBefore('?')
        if (link.isEmpty() || Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(link)) return null
        val decoded = try { URLDecoder.decode(link.replace("+", "%2B"), "UTF-8") } catch (_: Exception) { link }
        val parts = ArrayDeque(from.split('/').dropLast(1))
        for (part in decoded.split('/')) when (part) {
            "", "." -> {}
            ".." -> if (parts.isEmpty()) return null else parts.removeLast()
            else -> parts.addLast(part)
        }
        val target = parts.joinToString("/")
        return when {
            target in pages -> target
            "$target/${Wiki.INDEX}" in pages -> "$target/${Wiki.INDEX}"
            else -> null
        }
    }

    /** Plain words match titles, summaries, keywords, folders and tags; `@word` matches tags only. */
    fun search(query: String): List<WikiPage> {
        val terms = query.lowercase().split(Regex("\\s+")).filter(String::isNotEmpty)
        val tagTerms = terms.filter { it.startsWith("@") }.map { it.drop(1) }.filter(String::isNotEmpty)
        val words = terms.filter { !it.startsWith("@") }
        if (tagTerms.isEmpty() && words.isEmpty()) return emptyList()
        return pages.values.filter { page ->
            val text = (listOf(page.title, page.summary, page.path) + page.keywords + page.tags).joinToString(" ").lowercase()
            tagTerms.all { t -> page.tags.any { it.contains(t) } } && words.all(text::contains)
        }.sortedWith(compareByDescending<WikiPage> { p -> words.isNotEmpty() && words.all(p.title.lowercase()::contains) }
            .thenComparing({ it.nodePath }, Wiki.naturalOrder))
    }

    companion object {
        private val title = Regex("<title[^>]*>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE)
        private val href = Regex("""<a\b[^>]*\bhref="([^"]+)"""", RegexOption.IGNORE_CASE)
        // `\[[` opens display maths (LaTeX), not a wikilink.
        private val wikilink = Regex("""(?<!\\)\[\[([^\]|#]+)(?:#[^\]|]*)?(?:\|[^\]]*)?]]""")
        private fun meta(name: String) = Regex("""<meta\s+name="$name"\s+content="([^"]*)"""", RegexOption.IGNORE_CASE)
        private val description = meta("description")
        private val keywords = meta("keywords")

        /** The same rule as the page script, which looks names up in [names]. */
        fun normalize(name: String) =
            name.lowercase().removeSuffix(".html").replace(Regex("[^a-z0-9]+"), " ").trim()

        fun build(root: File): LinkIndex {
            val texts = LinkedHashMap<String, String>()
            root.walkTopDown().onEnter { it == root || (!it.name.startsWith("_") && !it.name.startsWith(".")) }
                .filter { it.isFile && Wiki.isPage(it.name) && !it.name.startsWith("_") && !it.name.startsWith(".") }
                .forEach { file -> texts[file.relativeTo(root).invariantSeparatorsPath] = runCatching { file.readText() }.getOrDefault("") }
            return LinkIndex(texts.mapValues { (path, text) -> page(path, text) }, texts)
        }

        fun page(path: String, text: String): WikiPage {
            fun first(rx: Regex) = rx.find(text)?.groupValues?.get(1)?.trim()?.let(Wiki::decode)
            val isSource = path.split('/').drop(1).contains(Wiki.SOURCES)
            return WikiPage(path, first(title)?.ifEmpty { null } ?: Wiki.prettyPage(path.substringAfterLast('/')),
                first(description).orEmpty(), if (isSource) emptyList() else Wiki.readTags(text),
                first(keywords).orEmpty().lowercase().split(",").map(String::trim).filter(String::isNotEmpty))
        }
    }
}
