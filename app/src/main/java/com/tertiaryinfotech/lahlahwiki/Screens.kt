package com.tertiaryinfotech.lahlahwiki

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** LahLah Ember: warm paper, white cards, dark ink and one ember accent. Same palette as the iOS app. */
@Composable
fun WikiTheme(dark: Boolean, content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (dark) darkColorScheme(
        primary = Color(0xFFF2935F), onPrimary = Color(0xFF1C1B19), primaryContainer = Color(0xFF5A3420), onPrimaryContainer = Color(0xFFFFD9C6),
        secondary = Color(0xFFB3AFA5), onSecondary = Color(0xFF1C1B19), secondaryContainer = Color(0xFF5A3420), onSecondaryContainer = Color(0xFFFFD9C6),
        tertiary = Color(0xFFF2B155), onTertiary = Color(0xFF1C1B19),
        background = Color(0xFF1C1B19), onBackground = Color(0xFFF3F1EB), surface = Color(0xFF1C1B19), onSurface = Color(0xFFF3F1EB),
        surfaceVariant = Color(0xFF383530), onSurfaceVariant = Color(0xFFB3AFA5), surfaceContainerLowest = Color(0xFF1C1B19),
        surfaceContainerLow = Color(0xFF2D2B28), surfaceContainer = Color(0xFF2D2B28), surfaceContainerHigh = Color(0xFF383530),
        surfaceContainerHighest = Color(0xFF383530), outline = Color(0xFF8C887D), outlineVariant = Color(0xFF45423D),
    ) else lightColorScheme(
        primary = Color(0xFFB24A18), onPrimary = Color.White, primaryContainer = Color(0xFFFBE3D7), onPrimaryContainer = Color(0xFF5E2508),
        secondary = Color(0xFF6B6961), onSecondary = Color.White, secondaryContainer = Color(0xFFFBE3D7), onSecondaryContainer = Color(0xFF5E2508),
        tertiary = Color(0xFF9A6200), onTertiary = Color.White,
        background = Color(0xFFF3F1EB), onBackground = Color(0xFF1C1B19), surface = Color(0xFFF3F1EB), onSurface = Color(0xFF1C1B19),
        surfaceVariant = Color(0xFFE9E6DD), onSurfaceVariant = Color(0xFF6B6961), surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFFCFBF8), surfaceContainerHigh = Color(0xFFFCFBF8),
        surfaceContainerHighest = Color(0xFFE9E6DD), outline = Color(0xFF8C887D), outlineVariant = Color(0xFFE4E0D6),
    ),
    content = content,
)

private enum class Tab(val title: String, val icon: ImageVector) {
    Topics("Topics", Icons.AutoMirrored.Outlined.MenuBook), Feedback("Feedback", Icons.Outlined.Forum), About("About", Icons.Outlined.Info)
}

/** What a name dialog is for. */
private sealed interface Ask {
    data class Folder(val parent: String) : Ask
    data class Page(val folder: String) : Ask
    data class Rename(val path: String, val name: String) : Ask
    data class Delete(val path: String, val label: String, val isFolder: Boolean) : Ask
    data class Tags(val path: String) : Ask
}

@Composable
fun RootScreen(model: WikiModel, dark: Boolean) {
    var tab by rememberSaveable { mutableStateOf(Tab.Topics) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(model.message) { model.message?.let { model.message = null; snackbar.showSnackbar(it) } }
    var ask by remember { mutableStateOf<Ask?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val wide = maxWidth >= 720.dp
        val reading = model.open != null && tab == Tab.Topics && !wide
        BackHandler(enabled = tab != Tab.Topics) { tab = Tab.Topics }
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,   // a transparent container would leave text black in dark
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (!reading) NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(selected = tab == t, onClick = { tab = t }, icon = { Icon(t.icon, null) }, label = { Text(t.title) })
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                when (tab) {
                    Tab.Topics -> if (wide) Row(Modifier.fillMaxSize()) {
                        TopicList(model, Modifier.width(320.dp).fillMaxHeight()) { ask = it }
                        VerticalDivider()
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            if (model.open == null) Hint("Pick a topic or page, or create a new one.") else PageScreen(model, dark, wide = true) { ask = it }
                        }
                    } else if (model.open == null) TopicList(model, Modifier.fillMaxSize()) { ask = it }
                    else PageScreen(model, dark, wide = false) { ask = it }
                    Tab.Feedback -> FeedbackScreen()
                    Tab.About -> AboutScreen(model)
                }
            }
        }
    }

    when (val a = ask) {
        is Ask.Folder -> NameDialog(if (a.parent.isEmpty()) "New topic" else "New subtopic", "Name", "", "Create", { ask = null }) { model.newFolder(a.parent, it) }
        is Ask.Page -> NameDialog("New page", "Title", "", "Create", { ask = null }) { model.newPage(a.folder, it) }
        is Ask.Rename -> NameDialog("Rename", "Name", a.name, "Rename", { ask = null }) { model.rename(a.path, it) }
        is Ask.Delete -> AlertDialog({ ask = null }, title = { Text("Delete “${a.label}”?") },
            text = { Text(if (a.isFolder) "This deletes every page inside it. It can't be undone." else "It can't be undone.") },
            confirmButton = { TextButton({ ask = null; model.delete(a.path) }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ ask = null }) { Text("Cancel") } })
        is Ask.Tags -> NameDialog("Tags", "Separated by commas", model.index.pages[a.path]?.tags.orEmpty().joinToString(", "), "Save", { ask = null }, allowEmpty = true) {
            model.setTags(a.path, it.split(","))
        }
        null -> {}
    }
    model.incoming?.let { found ->
        val names = found.clashes.joinToString(", ") { "“$it”" }
        AlertDialog(model::discardImport, title = { Text("Already in your library") },
            text = { Text("$names. Replacing swaps your copy, with any changes you made here, for the new one.") },
            confirmButton = { TextButton({ model.accept(found, true) }) { Text("Replace") } },
            dismissButton = { Row { TextButton(model::discardImport) { Text("Cancel") }; TextButton({ model.accept(found, false) }) { Text("Keep both") } } })
    }
    model.busy?.let { label ->
        AlertDialog({}, confirmButton = {}, text = { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(28.dp)); Spacer(Modifier.width(18.dp)); Text(label) } })
    }
}

@Composable
private fun NameDialog(title: String, hint: String, initial: String, action: String, close: () -> Unit, allowEmpty: Boolean = false, done: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val ok = allowEmpty || text.isNotBlank()
    AlertDialog(close, title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().testTag("name"), label = { Text(hint) }, singleLine = true) },
        confirmButton = { TextButton({ close(); done(text) }, enabled = ok) { Text(action) } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
private fun Hint(text: String) = Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// MARK: topics

@Composable
private fun TopicList(model: WikiModel, modifier: Modifier, ask: (Ask) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(model::importFolder) }
    val pickZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::importZip) }
    val saveZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(model::export) }

    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Topics", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Box {
                IconButton({ menu = true }) { Icon(Icons.Filled.Add, "Add") }
                DropdownMenu(menu, { menu = false }) {
                    MenuRow("New topic", Icons.Outlined.CreateNewFolder) { menu = false; ask(Ask.Folder("")) }
                    HorizontalDivider()
                    MenuRow("Import a folder", Icons.Outlined.FolderOpen) { menu = false; pickFolder.launch(null) }
                    MenuRow("Import a ZIP file", Icons.Outlined.FolderZip) { menu = false; pickZip.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }
                    MenuRow("Export the library", Icons.Outlined.SaveAlt) { menu = false; saveZip.launch("LahLah Wiki.zip") }
                }
            }
        }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("search"),
            placeholder = { Text("Search, or @tag") }, leadingIcon = { Icon(Icons.Filled.Search, null) }, singleLine = true, shape = RoundedCornerShape(14.dp),
            trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Filled.Close, "Clear search") } })
        val lastWord = query.substringAfterLast(' ')
        if (lastWord.startsWith("@")) {
            val tags = model.index.tags.filter { it.first.contains(lastWord.drop(1).lowercase()) && it.first != lastWord.drop(1) }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                tags.forEach { (tag, count) -> AssistChip({ query = query.substringBeforeLast(' ', "").let { if (it.isEmpty()) "@$tag" else "$it @$tag" } }, { Text("$tag  $count") }) }
            }
        }
        val sections = remember(model.tree, model.index) { model.sections() }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (query.isNotBlank()) {
                val results = model.index.search(query)
                item { SectionTitle(if (results.size == 1) "1 result" else "${results.size} results") }
                items(results, { it.path }) { ResultRow(it) { model.show(it.path) } }
            } else if (model.tree.isEmpty() && !model.loading) {
                item {
                    Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No topics yet. Create one, or import a folder or ZIP file from your computer.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(16.dp))
                        Button({ ask(Ask.Folder("")) }) { Text("New topic") }
                    }
                }
            } else for ((section, topics) in sections) {
                if (sections.size > 1 || section != Wiki.Section.Other) item(key = "section " + section.name) { SectionTitle(section.title) }
                topics.forEach { nodeRows(it, 0, model, ask) }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.nodeRows(node: Node, depth: Int, model: WikiModel, ask: (Ask) -> Unit) {
    item(key = node.path) { NodeRow(node, depth, model, ask) }
    if (node.isFolder && node.path in model.expanded) {
        node.children.sortedWith(compareBy<Node> { it.name == Wiki.SOURCES || it.name == "log.md" }.thenBy(Wiki.naturalOrder) { if (it.isFolder) it.name else model.label(it) })
            .forEach { nodeRows(it, depth + 1, model, ask) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NodeRow(node: Node, depth: Int, model: WikiModel, ask: (Ask) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val selected = model.open == node.path || model.open == "${node.path}/${Wiki.INDEX}"
    val isExpanded = node.path in model.expanded
    val label = model.label(node)
    Box {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(10.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .combinedClickable(onLongClickLabel = "Options", onLongClick = { menu = true }) { model.show(node.path) }
            .heightIn(min = 48.dp).padding(start = (depth * 18).dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (node.isFolder) IconButton({ model.toggle(node.path) }, Modifier.size(44.dp)) {
                Icon(if (isExpanded) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, if (isExpanded) "Collapse $label" else "Expand $label",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            } else Spacer(Modifier.width(44.dp))
            Icon(when {
                node.isFolder && depth == 0 -> Icons.AutoMirrored.Outlined.MenuBook
                node.isFolder -> Icons.Outlined.Folder
                Wiki.isPage(node.name) -> Icons.Outlined.Article
                Wiki.isImage(node.name) -> Icons.Outlined.Image
                else -> Icons.AutoMirrored.Outlined.InsertDriveFile
            }, null, Modifier.size(20.dp), tint = if (node.isFolder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Text(label, Modifier.weight(1f).padding(vertical = 8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = if (depth == 0) FontWeight.Medium else null)
            if (node.isFolder && node.pageCount > 0) Text("${node.pageCount}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(menu, { menu = false }) {
            if (node.isFolder) {
                MenuRow("New page here", Icons.Outlined.NoteAdd) { menu = false; ask(Ask.Page(node.path)) }
                MenuRow("New subtopic here", Icons.Outlined.CreateNewFolder) { menu = false; ask(Ask.Folder(node.path)) }
                HorizontalDivider()
            }
            MenuRow("Rename", Icons.Outlined.Edit) { menu = false; ask(Ask.Rename(node.path, node.name)) }
            MenuRow("Delete", Icons.Outlined.Delete) { menu = false; ask(Ask.Delete(node.path, label, node.isFolder)) }
        }
    }
}

@Composable
private fun MenuRow(text: String, icon: ImageVector, onClick: () -> Unit) = DropdownMenuItem({ Text(text) }, onClick, leadingIcon = { Icon(icon, null) })

@Composable
private fun SectionTitle(text: String) = Text(text, Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp),
    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun ResultRow(page: WikiPage, onClick: () -> Unit) = Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp)) {
    Text(page.title, fontWeight = FontWeight.Medium)
    Text(page.nodePath.split('/').joinToString(" › ") { Wiki.prettyFolder(it) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// MARK: one page

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageScreen(model: WikiModel, dark: Boolean, wide: Boolean, ask: (Ask) -> Unit) {
    val path = model.open ?: return
    var menu by remember { mutableStateOf(false) }
    var links by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val page = model.index.pages[path]
    val editing = model.draft != null
    val canEdit = (Wiki.isPage(path) || Wiki.isMarkdown(path)) && !path.split('/').drop(1).contains(Wiki.SOURCES)
    val folder = path.substringBeforeLast('/')
    fun back() { if (model.isDirty) leaving = true else if (editing) model.draft = null else model.back() }
    BackHandler { back() }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(page?.title ?: path.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium) },
            navigationIcon = { if (!wide || editing) IconButton(::back) { Icon(if (editing) Icons.Filled.Close else Icons.AutoMirrored.Filled.ArrowBack, if (editing) "Stop editing" else "Back") } },
            actions = {
                if (editing) TextButton(model::save, enabled = model.isDirty) { Text("Save") }
                else {
                    if (canEdit) IconButton(model::edit) { Icon(Icons.Outlined.Edit, "Edit source") }
                    IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(menu, { menu = false }) {
                        if (page != null) MenuRow("Linked pages", Icons.Outlined.Link) { menu = false; links = true }
                        if (page != null && canEdit) MenuRow("Tags", Icons.Outlined.Sell) { menu = false; ask(Ask.Tags(path)) }
                        MenuRow("New page here", Icons.Outlined.NoteAdd) { menu = false; ask(Ask.Page(folder)) }
                        MenuRow("New subtopic here", Icons.Outlined.CreateNewFolder) { menu = false; ask(Ask.Folder(folder)) }
                        if (!wide) MenuRow("All topics", Icons.AutoMirrored.Outlined.MenuBook) { menu = false; model.close() }
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface), windowInsets = WindowInsets(0),
        )
        val draft = model.draft
        if (draft != null) {
            BasicTextField(draft, { model.draft = it }, Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).imePadding()
                .verticalScroll(rememberScrollState()).padding(16.dp).testTag("source"),
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary))
        } else {
            if (!page?.tags.isNullOrEmpty()) Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
                page!!.tags.forEach { Text(it, Modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 9.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer) }
            }
            HorizontalDivider()
            if (Wiki.isPage(path) || Wiki.isMarkdown(path) || Wiki.isImage(path))
                PageView(path, model.revision, model.linkData, model.store.root, dark, Modifier.fillMaxSize(), model::show)
            else Hint("This kind of file can't be shown here.")
        }
    }

    if (leaving) AlertDialog({ leaving = false }, title = { Text("Discard your changes?") }, text = { Text("The page keeps its last saved version.") },
        confirmButton = { TextButton({ leaving = false; model.draft = null }) { Text("Discard", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ leaving = false }) { Text("Keep editing") } })
    if (links) ModalBottomSheet({ links = false }) {
        val to = model.index.outlinks(path)
        val from = model.index.backlinks(path)
        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
            item { SectionTitle("Links to this page") }
            if (from.isEmpty()) item { Text("None yet.", Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(from) { ResultRow(it) { links = false; model.show(it.path) } }
            item { SectionTitle("This page links to") }
            if (to.isEmpty()) item { Text("None yet.", Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(to) { ResultRow(it) { links = false; model.show(it.path) } }
        }
    }
}

// MARK: feedback and about

@Composable
private fun rememberOpener(): (String) -> Unit {
    val context = LocalContext.current
    return { url -> try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: ActivityNotFoundException) { } }
}

@Composable
private fun Page(title: String, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding(), Alignment.TopCenter) {
    Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(20.dp), Arrangement.spacedBy(16.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun FeedbackScreen() = Page("Feedback") {
    val open = rememberOpener()
    var title by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    Text("Tell us what you love or what could be better.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true)
    OutlinedTextField(message, { message = it }, Modifier.fillMaxWidth(), label = { Text("Message") }, minLines = 6)
    Button({
        val text = listOfNotNull(title.trim().takeIf(String::isNotEmpty)?.let { "*$it*" }, message.trim().takeIf(String::isNotEmpty)).joinToString("\n")
        open("https://wa.me/6588666375?text=" + Uri.encode(text))
    }, Modifier.fillMaxWidth().height(50.dp), enabled = title.isNotBlank() || message.isNotBlank()) { Text("Send via WhatsApp") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AboutScreen(model: WikiModel) = Page("About") {
    val open = rememberOpener()
    val card = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    Card(colors = card) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.logo), null, Modifier.size(48.dp))
                Spacer(Modifier.width(12.dp))
                Column { Text("LahLah Wiki", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); Text("Version ${BuildConfig.VERSION_NAME}", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Text("Read and organise your wiki on Android. Topics and subtopics are folders of self-contained HTML pages, which you can write yourself or have an AI agent maintain as an LLM wiki on your computer.")
        }
    }
    Text("Appearance", style = MaterialTheme.typography.titleSmall)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Appearance.entries.forEachIndexed { i, a ->
            SegmentedButton(model.appearance == a, { model.choose(a) }, SegmentedButtonDefaults.itemShape(i, Appearance.entries.size)) { Text(a.title) }
        }
    }
    Text("Developer", style = MaterialTheme.typography.titleSmall)
    Card(colors = card) {
        Text("Tertiary Infotech Academy Pte Ltd", Modifier.padding(16.dp), fontWeight = FontWeight.Medium)
        listOf("tertiaryinfotech.com" to "https://www.tertiaryinfotech.com", "Privacy Policy" to "https://www.tertiaryinfotech.com/privacy",
            "Terms of Use" to "https://www.tertiaryinfotech.com/terms", "Mac, Windows, iPhone and iPad versions" to "https://github.com/alfredang/lahlahwikiapp").forEach { (label, url) ->
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().clickable { open(url) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Text("Your pages are plain HTML files stored on this device. The app has no internet permission, so it can't send them anywhere. Export the library as a ZIP file from the Topics tab to keep a copy or move it to another device.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
