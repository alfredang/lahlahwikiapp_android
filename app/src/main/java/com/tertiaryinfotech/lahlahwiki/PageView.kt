package com.tertiaryinfotech.lahlahwiki

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ContextThemeWrapper
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLConnection

/** Serves the library to the page view at a private https address that never leaves the device. */
object PageAddress {
    private const val HOST = WebViewAssetLoader.DEFAULT_DOMAIN
    private const val LIBRARY = "/library/"
    private const val MARKDOWN = "/app/markdown.html"
    const val ORIGIN = "https://$HOST/"
    const val BASE = "https://$HOST$LIBRARY"

    fun of(path: String): String {
        val encoded = Uri.encode(path, "/")
        return if (Wiki.isMarkdown(path)) "https://$HOST$MARKDOWN?$encoded" else BASE + encoded
    }

    /** The library path a link points to, or null when it leads out of the library. */
    fun path(url: Uri): String? = when {
        url.host != HOST -> null
        url.path == MARKDOWN -> url.query?.let(Uri::decode)
        url.path?.startsWith(LIBRARY) == true -> url.path!!.removePrefix(LIBRARY).trimEnd('/')
        else -> null
    }

    fun loader(context: Context, root: File): WebViewAssetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/app/", WebViewAssetLoader.AssetsPathHandler(context))
        .addPathHandler(LIBRARY) { path -> serve(root, path) }
        .build()

    private fun serve(root: File, path: String): WebResourceResponse {
        val base = root.canonicalPath + File.separator
        val file = File(root, path).canonicalFile
        if (!file.path.startsWith(base) || !file.isFile) return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), "".byteInputStream())
        val type = when (file.extension.lowercase()) {
            "html", "htm" -> "text/html"
            "js", "mjs" -> "text/javascript"
            "css" -> "text/css"
            "json" -> "application/json"
            "svg" -> "image/svg+xml"
            "woff2" -> "font/woff2"
            "md", "markdown", "txt" -> "text/plain"
            else -> URLConnection.guessContentTypeFromName(file.name) ?: "application/octet-stream"
        }
        val isText = type.startsWith("text/") || type == "application/json" || type == "image/svg+xml"
        return WebResourceResponse(type, if (isText) "utf-8" else null, file.inputStream())
    }
}

/** What the page script needs to resolve `[[wikilinks]]` and show previews. */
fun LinkIndex.scriptData(): String {
    val position = HashMap<String, Int>()
    val list = JSONArray()
    pages.values.forEach { p ->
        position[p.path] = list.length()
        list.put(JSONObject().put("u", PageAddress.of(p.path)).put("t", p.title).put("d", p.summary))
    }
    val nameMap = JSONObject()
    names.forEach { (name, path) -> position[path]?.let { nameMap.put(name, it) } }
    return JSONObject().put("pages", list).put("names", nameMap).toString()
}

/**
 * Shows one page. The page has no network access: the app holds no internet permission, and only
 * files of the library are served. A tapped web link opens in the person's browser.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PageView(path: String, revision: Long, linkData: String, root: File, dark: Boolean, modifier: Modifier, onOpen: (String) -> Unit) {
    var crashes by remember { mutableIntStateOf(0) }
    key(dark, crashes) {
        AndroidView(modifier = modifier, factory = { context ->
            // Pages follow the app's light or dark choice through `prefers-color-scheme`.
            val themed = ContextThemeWrapper(context, if (dark) R.style.PageDark else R.style.PageLight)
            WebView(themed).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                setBackgroundColor(if (dark) 0xFF1C1B19.toInt() else 0xFFF3F1EB.toInt())
                val client = Client(context, root) { crashes++ }
                webViewClient = client
                tag = client
            }
        }, update = { view ->
            val client = view.tag as Client
            client.onOpen = onOpen
            client.show(view, path, revision, linkData)
        }, onRelease = { it.destroy() })
    }
}

private class Client(private val context: Context, root: File, private val onGone: () -> Unit) : WebViewClient() {
    private val loader = PageAddress.loader(context, root)
    private val scripts = context.assets.open("page.js").bufferedReader().readText()
    private val zoom = context.assets.open("zoom.js").bufferedReader().readText()
    var onOpen: (String) -> Unit = {}
    private var path: String? = null
    private var revision = 0L
    private var linkData = ""
    private var ready = false
    private var restoreScroll = 0

    fun show(view: WebView, path: String, revision: Long, linkData: String) {
        val linksChanged = linkData != this.linkData
        this.linkData = linkData
        if (path != this.path || revision != this.revision) {
            // A page that was only rewritten (a tag, an edit) keeps the reader's place.
            restoreScroll = if (path == this.path) view.scrollY else 0
            this.path = path
            this.revision = revision
            ready = false
            view.loadUrl(PageAddress.of(path))
        } else if (linksChanged && ready) view.evaluateJavascript(links(), null)
    }

    /** The library has an https address in the web view, so the shared script takes its links for outside ones. */
    private fun links() = "__lahlahLinks($linkData);document.querySelectorAll('a.external-link')" +
        ".forEach(a => { if (a.href.startsWith('${PageAddress.ORIGIN}')) a.classList.remove('external-link') });"

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
        loader.shouldInterceptRequest(request.url)

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val target = request.url
        val local = PageAddress.path(target)
        if (local != null) {
            if (local == path) return false   // the same page, another #anchor
            if (request.hasGesture()) onOpen(local)
            return true
        }
        // Only a tap may leave the app, and only to an ordinary web page or mail address.
        if (request.hasGesture() && target.scheme?.lowercase() in setOf("https", "http", "mailto")) {
            try { context.startActivity(Intent(Intent.ACTION_VIEW, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (_: ActivityNotFoundException) { }
        }
        return true
    }

    override fun onPageFinished(view: WebView, url: String) {
        ready = true
        view.evaluateJavascript("$scripts;${links()}__lahlahMath('${PageAddress.BASE}_assets/katex/');", null)
        view.evaluateJavascript(zoom, null)
        val y = restoreScroll
        restoreScroll = 0
        if (y > 0) view.postDelayed({ view.scrollTo(0, y) }, 60)
    }

    /** Android ended the page's process (low memory, or a page that crashed it): start a new view. */
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        view.post(onGone)
        return true
    }
}
