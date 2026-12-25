package com.tertiaryinfotech.lahlahwiki

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Walks through the app the way a new person would. */
class AppTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val root get() = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "library")

    private fun wait(text: String) = rule.waitUntil(30_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun type(text: String, button: String) {
        rule.onNodeWithTag("name").performTextReplacement(text)
        rule.onNodeWithText(button).performClick()
    }

    @Test fun createEditSearchDelete() {
        wait("Welcome to LahLah Wiki")
        assertTrue(File(root, "_assets/katex/katex.min.js").exists())

        rule.onNodeWithContentDescription("Add").performClick()
        rule.onNodeWithText("New topic").performClick()
        type("Test Topic", "Create")
        rule.waitUntil(30_000) { File(root, "Test Topic/index.html").exists() }
        rule.waitUntil(30_000) { rule.onAllNodesWithContentDescription("More").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("More").performClick()
        rule.onNodeWithText("New page here").performClick()
        type("First Page", "Create")
        rule.waitUntil(30_000) { File(root, "Test Topic/first-page.html").exists() }
        wait("First Page")

        rule.onNodeWithContentDescription("Edit source").performClick()
        rule.waitUntil(30_000) { rule.onAllNodesWithTag("source").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("source").performTextReplacement("""<html><head><title>First Page</title><meta name="keywords" content="zebra"></head><body><h1>Edited</h1></body></html>""")
        rule.onNodeWithText("Save").performClick()
        rule.waitUntil(30_000) { File(root, "Test Topic/first-page.html").readText().contains("Edited") }

        rule.waitUntil(30_000) { rule.onAllNodesWithContentDescription("More").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("More").performClick()
        if (rule.onAllNodesWithText("All topics").fetchSemanticsNodes().isNotEmpty()) rule.onNodeWithText("All topics").performClick()
        wait("Test Topic")
        rule.onNodeWithTag("search").performTextInput("zebra")
        wait("1 result")
        rule.onNodeWithContentDescription("Clear search").performClick()

        rule.onAllNodesWithText("Test Topic").onFirst().performTouchInput { longClick() }
        rule.onNodeWithText("Delete").performClick()
        rule.onNodeWithText("Delete").performClick()
        rule.waitUntil(30_000) { !File(root, "Test Topic").exists() }
    }
}
