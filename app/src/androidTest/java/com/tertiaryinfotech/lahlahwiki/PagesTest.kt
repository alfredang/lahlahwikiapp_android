package com.tertiaryinfotech.lahlahwiki

import android.content.Context
import android.content.res.AssetManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Opens the demo library and checks what a page really shows: formulas, links between pages, dark mode.
 * It keeps the store screenshots it takes in the app's external files folder (`shots/`).
 */
class PagesTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context get() = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val shots by lazy { File(context.getExternalFilesDir(null), "shots").apply { mkdirs() } }

    private fun copy(assets: AssetManager, from: String, to: File) {
        val children = assets.list(from).orEmpty()
        if (children.isEmpty()) { to.parentFile!!.mkdirs(); assets.open(from).use { i -> to.outputStream().use(i::copyTo) } }
        else children.forEach { copy(assets, "$from/$it", File(to, it)) }
    }
    private fun onPage(text: String) = assertNotNull("“$text” on the page", device.wait(Until.findObject(By.textContains(text)), 60_000))
    private fun tapOnPage(text: String) { onPage(text); device.findObject(By.textContains(text)).click() }
    private fun shot(name: String) { Thread.sleep(3000); assertTrue(device.takeScreenshot(File(shots, "$name.png"))) }
    private fun tap(text: String) {
        rule.waitUntil(60_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText(text).onFirst().performClick()
    }
    private fun tapIcon(label: String) {
        rule.waitUntil(60_000) { rule.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithContentDescription(label).onFirst().performClick()
    }

    @Test fun pagesLinksAndScreenshots() {
        copy(instrumentation.context.assets, "demo", File(context.filesDir, "library"))
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
        ActivityScenario.launch(MainActivity::class.java).use {
            tapIcon("Expand Linear Algebra")
            shot("2-topics")
            tap("Linear Algebra")
            onPage("Maps that respect addition")
            shot("4-topic")
            // A link inside the page opens the next page in the app.
            tapOnPage("Directions a map keeps")
            onPage("Most vectors turn")
            onPage("Kept direction: stretched by 3")   // its script ran
            shot("1-page")
            tapIcon("Back")
            onPage("Maps that respect addition")
            tapIcon("Back")

            rule.onNodeWithTag("search").performTextInput("eigen")
            rule.waitUntil(30_000) { rule.onAllNodesWithText("4 results").fetchSemanticsNodes().isNotEmpty() }
            shot("5-search")
            rule.onNodeWithContentDescription("Clear search").performClick()
            device.pressBack()   // the keyboard

            tap("About")
            for (link in listOf("Privacy Policy", "Terms of Use")) rule.onNodeWithText(link).assertExists()
            tap("Dark")
            tap("Topics")
            tap("Linear Algebra")
            tapOnPage("The spectral theorem")
            onPage("A symmetric map is a sum")
            shot("3-dark")
            // The wikilink in the page was resolved by the page script.
            tapOnPage("quantum mechanics")
            onPage("The smallest quantum system")
        }
    }

    /** What the store build promises: no way to the network. */
    @Test fun noInternetPermission() {
        val requested = context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertFalse(requested.contains(android.Manifest.permission.INTERNET))
    }
}
