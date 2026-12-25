package com.tertiaryinfotech.lahlahwiki

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class WikiTest {
    @get:Rule val folder = TemporaryFolder()

    private fun page(path: String, title: String, body: String = "", tags: String = "", keywords: String = "") = File(folder.root, path).apply {
        parentFile!!.mkdirs()
        writeText("""<html><head><title>$title</title><meta name="tags" content="$tags"><meta name="keywords" content="$keywords"></head><body>$body</body></html>""")
    }

    @Test fun names() {
        assertEquals("agent-loop-tools", Wiki.slug("Agent Loop & Tools!"))
        assertEquals("untitled", Wiki.slug("?!"))
        assertEquals("Getting Started", Wiki.prettyFolder("01 Getting Started"))
        assertEquals("Set Theory", Wiki.prettyFolder("Set Theory"))
        assertEquals("a b", Wiki.safeName("../a/b"))
        assertNull(Wiki.safeName(" .. "))
        assertEquals(listOf("Scenario 2", "Scenario 10"), listOf("Scenario 10", "Scenario 2").sortedWith(Wiki.naturalOrder))
    }

    @Test fun tags() {
        val html = "<!doctype html><html><head><title>T</title></head><body><code>&lt;meta name=\"tags\"</code></body></html>"
        val tagged = Wiki.writeTags(html, listOf("Claude Code", "math", "math"))
        assertEquals(listOf("claude-code", "math"), Wiki.readTags(tagged))
        assertEquals(listOf("physics"), Wiki.readTags(Wiki.writeTags(tagged, listOf("physics"))))
        assertEquals(emptyList<String>(), Wiki.readTags(Wiki.writeTags(tagged, emptyList())))
        // A tag in the text of a page is not a tag of the page.
        assertEquals(emptyList<String>(), Wiki.readTags("<head></head><body><meta name=\"tags\" content=\"x\"></body>"))
        assertEquals(Wiki.Section.Math, Wiki.section(listOf("exams", "math")))
        assertEquals(Wiki.Section.Certifications, Wiki.section(listOf("exams")))
    }

    @Test fun links() {
        page("Algebra/index.html", "Algebra", """<a href="01%20Groups/index.html">Groups</a> [[Lagrange's theorem]]""", "math")
        page("Algebra/01 Groups/index.html", "Groups · Algebra")
        page("Algebra/01 Groups/lagrange.html", "Lagrange's theorem · Groups · Algebra", """\[[a, b]\] <a href="../index.html#x">up</a> <a href="https://example.com">web</a>""", keywords = "coset, index")
        page("_assets/x.html", "Hidden")
        val index = LinkIndex.build(folder.root)
        assertEquals(3, index.pages.size)
        assertEquals(listOf("Algebra/01 Groups/index.html", "Algebra/01 Groups/lagrange.html"), index.outlinks("Algebra/index.html").map { it.path })
        assertEquals(listOf("Algebra/index.html"), index.backlinks("Algebra/01 Groups/lagrange.html").map { it.path })
        assertEquals(listOf("Algebra/index.html"), index.outlinks("Algebra/01 Groups/lagrange.html").map { it.path })
        assertEquals("Algebra/01 Groups/lagrange.html", index.search("coset").single().path)
        assertEquals("Algebra/index.html", index.search("@mat").single().path)
        assertTrue(index.search("@mat coset").isEmpty())
    }

    @Test fun newPages() {
        val template = """<!doctype html><html><head><title>Page Title</title><meta name="description" content="x"></head><body></body></html>"""
        val html = Wiki.pageHtml(template, listOf("Algebra", "01 Groups"), "Cosets & <index>", false, "2026-12-25")
        assertTrue(html.contains("<title>Cosets &amp; &lt;index&gt;</title>"))
        assertTrue(html.contains("""<a href="../index.html">Algebra</a><span>›</span><a href="index.html">Groups</a>"""))
        // A dollar sign in a title is text, not a group reference.
        assertTrue(Wiki.pageHtml(template, listOf("A"), "Cost $1", false, "").contains("<title>Cost $1</title>"))
    }

    @Test fun findsTopics() {
        page("one/index.html", "One")
        assertEquals(listOf("one"), LibraryStore.findTopics(File(folder.root, "one")).map { it.name })
        // A zipped library: one wrapper folder holding topics and the page libraries.
        page("zip/LahLah Wiki/A/index.html", "A"); page("zip/LahLah Wiki/B/01 X/p.html", "P")
        File(folder.root, "zip/LahLah Wiki/_assets").mkdirs(); File(folder.root, "zip/LahLah Wiki/Empty").mkdirs()
        assertEquals(setOf("A", "B"), LibraryStore.findTopics(File(folder.root, "zip")).map { it.name }.toSet())
        File(folder.root, "none/pictures").mkdirs()
        assertTrue(LibraryStore.findTopics(File(folder.root, "none")).isEmpty())
    }

    @Test fun zipCannotEscape() {
        fun zip(name: String) = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { it.putNextEntry(ZipEntry(name)); it.write("x".toByteArray()); it.closeEntry() }
        }.toByteArray().inputStream()
        val base = File(folder.root, "in")
        LibraryStore.unzip(zip("Topic/index.html"), base)
        assertTrue(File(base, "Topic/index.html").exists())
        for (bad in listOf("../evil.html", "a/../../evil.html", "..\\evil.html"))
            assertThrows(IOException::class.java) { LibraryStore.unzip(zip(bad), base) }
        assertFalse(File(folder.root, "evil.html").exists())
    }
}
