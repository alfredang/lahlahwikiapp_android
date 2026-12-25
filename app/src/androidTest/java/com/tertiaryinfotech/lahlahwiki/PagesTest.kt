package com.tertiaryinfotech.lahlahwiki

import android.content.Context
import android.content.res.AssetManager
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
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
    private fun visible(text: String) = device.hasObject(By.textContains(text)) || device.hasObject(By.descContains(text))
    /**
     * Waits through the Compose rule: its test clock stands still during a plain `device.wait`, so the screen would
     * never change. UiAutomator sees only what is on the screen, so look further down the page every few seconds.
     */
    private fun onPage(text: String) {
        var next = System.currentTimeMillis() + 10_000
        try {
            rule.waitUntil("“$text” on the page", 60_000) {
                visible(text) || run {
                    // The dialog of another app that hangs, raised before the script turned such dialogs off.
                    if (device.hasObject(By.textContains("Launcher isn't responding"))) device.findObject(By.text("Wait"))?.click()
                    if (System.currentTimeMillis() > next) {
                        device.swipe(device.displayWidth / 2, device.displayHeight * 9 / 10, device.displayWidth / 2, device.displayHeight / 2, 40)
                        next = System.currentTimeMillis() + 2_000
                    }
                    false
                }
            }
        } catch (e: Throwable) { device.takeScreenshot(File(shots, "failed.png")); throw e }
    }
    private fun tapOnPage(text: String) {
        onPage(text)
        Thread.sleep(2_000)   // a page that is still scrolling swallows the tap
        val link = device.findObject(By.textContains(text)) ?: device.findObject(By.descContains(text))
        assertFalse("“$text” is marked as a link out of the wiki", (link.text.orEmpty() + link.contentDescription.orEmpty()).contains("↗"))
        // A link that wraps has a box around both lines, with no link in its middle: tap the start of the last line.
        val box = link.visibleBounds
        device.click(box.left + 24, box.bottom - 16)
    }
    private fun shot(name: String) { rule.waitForIdle(); Thread.sleep(3000); assertTrue(device.takeScreenshot(File(shots, "$name.png"))) }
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
            shot("1-page")
            onPage("Kept direction: stretched by 3")   // its script ran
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
            shot("6-topics-dark")
            val name = rule.onAllNodesWithText("Linear Algebra").onFirst().captureToImage().toPixelMap()
            val brightest = (0 until name.width).maxOf { x -> (0 until name.height).maxOf { y -> name[x, y].luminance() } }
            assertTrue("Topic names are readable in dark ($brightest)", brightest > 0.5f)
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
