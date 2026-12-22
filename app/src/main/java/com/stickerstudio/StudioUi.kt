@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.stickerstudio

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Purple = Color(0xFF6650A4)

@Composable
fun StudioApp(model: StudioModel, export: (Pack, String) -> Unit) {
    val dark = isSystemInDarkTheme()
    MaterialTheme(
        colorScheme =
            if (dark) darkColorScheme(primary = Color(0xFFD0BCFF), secondary = Color(0xFF9FD6BC))
            else
                lightColorScheme(
                    primary = Purple,
                    secondary = Color(0xFF326A53),
                    background = Color(0xFFFCFAF7),
                    surface = Color(0xFFFCFAF7),
                ),
        typography = Typography(),
    ) {
        Surface(Modifier.fillMaxSize()) {
            val packs by model.packs.collectAsState()
            var create by remember { mutableStateOf(false) }
            var rename by remember { mutableStateOf<Pack?>(null) }
            var delete by remember { mutableStateOf<Pack?>(null) }
            var destination by model::destination
            var targetChooser by remember { mutableStateOf<Pack?>(null) }
            val context = LocalContext.current
            val mediaPicker =
                rememberLauncherForActivityResult(
                    ActivityResultContracts.PickMultipleVisualMedia(30)
                ) {
                    if (it.isNotEmpty()) model.receive(it)
                }
            val launchMediaPicker = {
                mediaPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                )
            }
            val archivePicker =
                rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
                    if (it.isNotEmpty()) model.importWastickers(it)
                }
            val selected = packs.firstOrNull { it.pack.id == model.selected }
            val exportLauncher =
                rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("application/octet-stream")
                ) { uri ->
                    if (uri != null && selected != null) {
                        model.exportWastickers(selected, uri)
                    }
                }
            val exportAllLauncher =
                rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("application/zip")
                ) { uri ->
                    if (uri != null) {
                        model.exportAllWastickers(packs, uri)
                    }
                }
            val imports = model.pending.isNotEmpty()
            LaunchedEffect(packs.size, imports) {
                if (imports && packs.size == 1 && destination == null) {
                    destination = packs[0].pack.id
                }
            }
            BackHandler(enabled = model.selected != null && !imports && model.editor == null) {
                model.selected = null
            }
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    if (imports) "Import studio"
                                    else
                                        selected?.pack?.name
                                            ?: context.getString(R.string.app_name),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    if (imports) "Preview · edit · choose a pack"
                                    else if (selected != null) "${selected.stickers.size} stickers"
                                    else "A little more you, in every chat.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        navigationIcon = {
                            if (selected != null && !imports)
                                IconButton(onClick = { model.selected = null }) {
                                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "My packs")
                                }
                        },
                        actions = {
                            if (!imports) {
                                IconButton(
                                    onClick = { archivePicker.launch(arrayOf("*/*")) }
                                ) {
                                    Icon(Icons.Outlined.FolderZip, "Import .wastickers")
                                }
                                IconButton(onClick = launchMediaPicker) {
                                    Icon(Icons.Outlined.FileUpload, "Import media")
                                }
                            }
                        },
                    )
                },
                floatingActionButton = {
                    if (!imports && selected == null)
                        ExtendedFloatingActionButton(
                            modifier = Modifier.semantics { contentDescription = "New pack" },
                            onClick = { create = true },
                            icon = { Icon(Icons.Outlined.Add, null) },
                            text = { Text("New pack") },
                        )
                },
            ) { insets ->
                Box(Modifier.padding(insets).fillMaxSize()) {
                    when {
                        imports ->
                            ImportScreen(
                                model,
                                packs,
                                destination,
                                { destination = it },
                                { create = true },
                            )
                        selected != null ->
                            PackScreen(
                                model,
                                selected,
                                packs,
                                { rename = selected.pack },
                                { delete = selected.pack },
                                {
                                    destination = selected.pack.id
                                    launchMediaPicker()
                                },
                                {
                                    val safeName =
                                        selected.pack.name
                                            .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
                                            .trim()
                                            .ifBlank { "stickers" }
                                    exportLauncher.launch("$safeName.wastickers")
                                },
                            ) {
                                model.action {
                                    val targets =
                                        listOf("com.whatsapp", "com.whatsapp.w4b").filter {
                                            packageName ->
                                            runCatching {
                                                    context.packageManager.getPackageInfo(
                                                        packageName,
                                                        0,
                                                    )
                                                }
                                                .isSuccess
                                        }
                                    if (targets.isNotEmpty()) model.repo.expose(selected.pack.id)
                                    withContext(Dispatchers.Main) {
                                        when (targets.size) {
                                            0 ->
                                                model.message =
                                                    "Install WhatsApp or WhatsApp Business to add this pack."
                                            1 -> export(selected.pack, targets[0])
                                            else -> targetChooser = selected.pack
                                        }
                                    }
                                }
                            }
                        else ->
                            PackLibrary(
                                packs,
                                model.repo,
                                { model.selected = it },
                                launchMediaPicker,
                                { archivePicker.launch(arrayOf("*/*")) },
                                { exportAllLauncher.launch("StickerStudio_AllPacks.zip") },
                            )
                    }
                }
            }
            if (create)
                PackNameDialog("New pack", null, onDismiss = { create = false }) { name, author ->
                    model.create(name, author) { p ->
                        if (imports) destination = p.id else model.selected = p.id
                        create = false
                    }
                }
            rename?.let { p ->
                PackNameDialog("Edit pack", p, onDismiss = { rename = null }) { name, author ->
                    model.action { model.repo.rename(p.id, name, author) }
                    rename = null
                }
            }
            delete?.let { p ->
                AlertDialog(
                    onDismissRequest = { delete = null },
                    title = { Text("Delete ${p.name}?") },
                    text = {
                        Text(
                            "This removes the pack, originals and edits from this phone. Copies already sent in chats remain there."
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                model.action { model.repo.removePack(p.id) }
                                model.selected = null
                                delete = null
                            }
                        ) {
                            Text("Delete")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { delete = null }) { Text("Keep pack") }
                    },
                )
            }
            targetChooser?.let { p ->
                AlertDialog(
                    onDismissRequest = { targetChooser = null },
                    title = { Text("Add pack to") },
                    text = {
                        Column {
                            Button(
                                onClick = {
                                    targetChooser = null
                                    export(p, "com.whatsapp")
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("WhatsApp")
                            }
                            OutlinedButton(
                                onClick = {
                                    targetChooser = null
                                    export(p, "com.whatsapp.w4b")
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("WhatsApp Business")
                            }
                        }
                    },
                    confirmButton = {},
                )
            }
            model.editor?.let { target ->
                EditorScreen(
                    target,
                    onDismiss = { model.editor = null },
                    onSave = { model.acceptEdit(it) },
                )
            }
            model.busy?.let { label ->
                Dialog(onDismissRequest = {}) {
                    Card {
                        Column(
                            Modifier.padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Text(label, style = MaterialTheme.typography.titleLarge)
                            LinearProgressIndicator(
                                progress = { model.progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                "${(model.progress*100).toInt()}% · Processing on your phone",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            TextButton(onClick = { model.cancel() }) { Text("Cancel") }
                        }
                    }
                }
            }
            if (model.errors.isNotEmpty())
                AlertDialog(
                    onDismissRequest = { model.errors = emptyList() },
                    title = { Text("Some files need attention") },
                    text = {
                        Column(
                            Modifier.heightIn(max = 350.dp).verticalScroll(rememberScrollState())
                        ) {
                            model.errors.forEach { Text(it, Modifier.padding(vertical = 8.dp)) }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { model.errors = emptyList() }) { Text("Got it") }
                    },
                )
            model.message?.let { msg ->
                AlertDialog(
                    onDismissRequest = { model.message = null },
                    text = { Text(msg) },
                    confirmButton = {
                        TextButton(onClick = { model.message = null }) { Text("OK") }
                    },
                )
            }
        }
    }
}

@Composable
private fun PackLibrary(
    packs: List<PackContents>,
    repo: Repository,
    open: (String) -> Unit,
    import: () -> Unit,
    importArchive: () -> Unit,
    exportAll: () -> Unit,
) {
    val userPacks = packs.filter { !it.pack.isSystem }
    val unpacked = packs.firstOrNull { it.pack.kind == "unpacked" }
    val archived = packs.firstOrNull { it.pack.kind == "archived" }

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                colors =
                    CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                shape = RoundedCornerShape(24.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = import,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    ) {
                        Icon(Icons.Outlined.FileUpload, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import media", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = importArchive,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    ) {
                        Icon(Icons.Outlined.FolderZip, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(".wastickers", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (unpacked != null || archived != null) {
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    unpacked?.let { u ->
                        OutlinedCard(
                            onClick = { open(u.pack.id) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(18.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.Inbox,
                                    null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "Unpacked",
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                    Text(
                                        "${u.stickers.size} sticker${if (u.stickers.size == 1) "" else "s"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    archived?.let { a ->
                        OutlinedCard(
                            onClick = { open(a.pack.id) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(18.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.Archive,
                                    null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "Archived",
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                    Text(
                                        "${a.stickers.size} sticker${if (a.stickers.size == 1) "" else "s"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        "My packs",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("${userPacks.size} collections", style = MaterialTheme.typography.bodySmall)
                }
                if (packs.any { it.stickers.isNotEmpty() }) {
                    TextButton(onClick = exportAll) {
                        Icon(Icons.Outlined.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Export all")
                    }
                }
            }
        }
        if (userPacks.isEmpty())
            item {
                Column(
                    Modifier.fillMaxWidth().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        Icons.Outlined.Collections,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Room for your first pack", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Tap New pack to get started.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        items(userPacks, key = { it.pack.id }) { c ->
            Card(
                onClick = { open(c.pack.id) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors =
                    CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(64.dp),
                    ) {
                        Box(Modifier.fillMaxSize().checker(), contentAlignment = Alignment.Center) {
                            if (c.stickers.isEmpty())
                                Icon(
                                    Icons.Outlined.AutoAwesome,
                                    null,
                                    Modifier.size(30.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            else
                                AsyncImage(
                                    if (c.pack.tray.isNotBlank())
                                        File(repo.folder(c.pack.id), c.pack.tray)
                                    else repo.file(c.stickers.first()),
                                    "Pack preview",
                                    Modifier.fillMaxSize().padding(4.dp),
                                )
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            c.pack.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            buildString {
                                append("${c.stickers.size}/30 stickers")
                                if (c.pack.author.isNotBlank()) append(" · ${c.pack.author}")
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (c.stickers.size >= 3) "Ready to share"
                            else "Draft · ${3 - c.stickers.size} more needed",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            Text(
                "Offline by design. Your originals and edits stay on this phone.",
                Modifier.padding(vertical = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PackScreen(
    model: StudioModel,
    c: PackContents,
    allPacks: List<PackContents>,
    rename: () -> Unit,
    delete: () -> Unit,
    import: () -> Unit,
    exportArchive: () -> Unit,
    export: () -> Unit,
) {
    var focus by remember { mutableStateOf<Sticker?>(null) }
    var selecting by remember(c.pack.id) { mutableStateOf(false) }
    var selectedIds by remember(c.pack.id) { mutableStateOf(setOf<String>()) }
    var moveTargets by remember { mutableStateOf<List<Sticker>?>(null) }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    val isSystem = c.pack.isSystem
    val isArchivedFolder = c.pack.kind == "archived"
    val otherPacks = allPacks.filter { it.pack.id != c.pack.id }
    val activeSelected = c.stickers.filter { it.id in selectedIds }

    Column(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(105.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            if (c.pack.tray.isNotBlank()) {
                                AsyncImage(
                                    File(model.repo.folder(c.pack.id), c.pack.tray),
                                    "Pack icon",
                                    Modifier.size(72.dp).padding(8.dp),
                                )
                            } else {
                                Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                                    Icon(
                                        when (c.pack.kind) {
                                            "unpacked" -> Icons.Outlined.Inbox
                                            "archived" -> Icons.Outlined.Archive
                                            else -> Icons.Outlined.Collections
                                        },
                                        null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (isSystem)
                                    "${c.stickers.size} sticker${if (c.stickers.size == 1) "" else "s"}"
                                else "${c.stickers.size} of 30 stickers",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                when {
                                    c.pack.kind == "unpacked" -> "Inbox · no 30-sticker limit"
                                    c.pack.kind == "archived" -> "Archived · hidden from WhatsApp"
                                    c.pack.author.isNotBlank() -> "By ${c.pack.author}"
                                    c.pack.exposed -> "Visible to WhatsApp"
                                    else -> "Saved on this phone"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = exportArchive,
                            enabled = c.stickers.isNotEmpty(),
                        ) {
                            Icon(Icons.Outlined.Download, "Export .wastickers")
                        }
                        if (!isSystem) {
                            IconButton(onClick = rename) { Icon(Icons.Outlined.Edit, "Edit pack") }
                            IconButton(onClick = delete) { Icon(Icons.Outlined.Delete, "Delete pack") }
                        }
                    }
                    if (!isSystem) {
                        val missing = Limits.issues(c.stickers.size, c.pack.tray.isNotBlank())
                        if (missing.isNotEmpty())
                            Text(
                                missing.joinToString("\n"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        Button(
                            onClick = export,
                            enabled = missing.isEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.ChatBubbleOutline, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Add to WhatsApp")
                        }
                        if (c.pack.exposed)
                            TextButton(onClick = { model.action { model.repo.hide(c.pack.id) } }) {
                                Text("Hide from WhatsApp")
                            }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = import,
                            enabled = isSystem || c.stickers.size < 30,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.Add, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Import stickers", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = {
                                selecting = !selecting
                                selectedIds = emptySet()
                            },
                            enabled = c.stickers.isNotEmpty(),
                        ) {
                            Text(if (selecting) "Done" else "Select")
                        }
                    }
                    Text(
                        if (selecting) "Tap stickers to select them, then move, archive, or remove."
                        else "Tap a sticker to edit, move to a pack, or archive.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            }
            items(c.stickers, key = { it.id }) { s ->
                val isSelected = s.id in selectedIds
                Card(
                    onClick = {
                        if (selecting) {
                            selectedIds =
                                if (isSelected) selectedIds - s.id else selectedIds + s.id
                        } else {
                            focus = s
                        }
                    },
                    shape = RoundedCornerShape(20.dp),
                    border =
                        if (selecting && isSelected)
                            BorderStroke(3.dp, MaterialTheme.colorScheme.primary)
                        else null,
                ) {
                    Box(Modifier.aspectRatio(1f).checker()) {
                        AsyncImage(
                            model.repo.file(s),
                            "Sticker ${s.position+1}",
                            Modifier.fillMaxSize().padding(8.dp),
                        )
                        if (s.duration > 0) {
                            Surface(
                                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.8f),
                            ) {
                                Text(
                                    "GIF",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.inverseOnSurface,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                )
                            }
                        }
                        if (selecting && isSelected) {
                            Surface(
                                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primary,
                            ) {
                                Icon(
                                    Icons.Outlined.Check,
                                    "Selected",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp).padding(2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        if (selecting) {
            Surface(tonalElevation = 3.dp, shadowElevation = 4.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            selecting = false
                            selectedIds = emptySet()
                        }
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = { moveTargets = activeSelected },
                        enabled = activeSelected.isNotEmpty() && otherPacks.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            "Move (${activeSelected.size})",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = {
                            val toArchive = activeSelected
                            selecting = false
                            selectedIds = emptySet()
                            model.action {
                                val destId =
                                    if (isArchivedFolder) model.repo.unpackedId()
                                    else model.repo.archivedId()
                                val count = model.repo.moveToPack(toArchive, destId)
                                withContext(Dispatchers.Main) {
                                    model.message =
                                        if (isArchivedFolder)
                                            "Moved $count sticker${if (count == 1) "" else "s"} back to Unpacked."
                                        else
                                            "Archived $count sticker${if (count == 1) "" else "s"}."
                                }
                            }
                        },
                        enabled = activeSelected.isNotEmpty(),
                    ) {
                        Icon(
                            if (isArchivedFolder) Icons.Outlined.Unarchive
                            else Icons.Outlined.Archive,
                            if (isArchivedFolder) "Unarchive selected" else "Archive selected",
                        )
                    }
                    OutlinedButton(
                        onClick = { confirmBulkDelete = true },
                        enabled = activeSelected.isNotEmpty(),
                    ) {
                        Text(
                            "Remove (${activeSelected.size})",
                            color =
                                if (activeSelected.isNotEmpty()) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
    focus?.let { s ->
        AlertDialog(
            onDismissRequest = { focus = null },
            title = { Text("Sticker ${c.stickers.indexOfFirst{it.id==s.id}+1}") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(210.dp).checker()) {
                        AsyncImage(model.repo.file(s), "Sticker preview", Modifier.fillMaxSize())
                    }
                    Row {
                        TextButton(
                            onClick = {
                                model.action { model.repo.move(s, -1) }
                                focus = null
                            },
                            enabled = c.stickers.first().id != s.id,
                        ) {
                            Text("Move earlier")
                        }
                        TextButton(
                            onClick = {
                                model.action { model.repo.move(s, 1) }
                                focus = null
                            },
                            enabled = c.stickers.last().id != s.id,
                        ) {
                            Text("Move later")
                        }
                    }
                    TextButton(
                        onClick = {
                            focus = null
                            moveTargets = listOf(s)
                        },
                        enabled = otherPacks.isNotEmpty(),
                    ) {
                        Text("Move to another pack")
                    }
                    TextButton(
                        onClick = {
                            focus = null
                            model.action {
                                val destId =
                                    if (isArchivedFolder) model.repo.unpackedId()
                                    else model.repo.archivedId()
                                model.repo.moveToPack(listOf(s), destId)
                                withContext(Dispatchers.Main) {
                                    model.message =
                                        if (isArchivedFolder) "Moved sticker back to Unpacked."
                                        else "Sticker archived."
                                }
                            }
                        }
                    ) {
                        Text(if (isArchivedFolder) "Unarchive to Unpacked" else "Archive sticker")
                    }
                    if (!isSystem) {
                        TextButton(
                            onClick = {
                                model.action { model.repo.chooseTray(s) }
                                focus = null
                            }
                        ) {
                            Text("Use as pack icon")
                        }
                    }
                    TextButton(
                        onClick = {
                            model.action { model.repo.remove(s) }
                            focus = null
                        }
                    ) {
                        Text("Remove sticker", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        focus = null
                        model.openEditor(s)
                    }
                ) {
                    Text("Edit sticker")
                }
            },
            dismissButton = { TextButton(onClick = { focus = null }) { Text("Close") } },
        )
    }
    moveTargets?.let { list ->
        AlertDialog(
            onDismissRequest = { moveTargets = null },
            title = {
                Text(
                    "Move ${list.size} sticker${if (list.size == 1) "" else "s"} to"
                )
            },
            text = {
                Column(
                    Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    otherPacks.forEach { dest ->
                        val isSysDest = dest.pack.isSystem
                        val left = (30 - dest.stickers.size).coerceAtLeast(0)
                        val fits = isSysDest || list.size <= left
                        OutlinedCard(
                            onClick = {
                                if (fits) {
                                    moveTargets = null
                                    selecting = false
                                    selectedIds = emptySet()
                                    model.action {
                                        val moved = model.repo.moveToPack(list, dest.pack.id)
                                        withContext(Dispatchers.Main) {
                                            model.message =
                                                "Moved $moved sticker${if (moved == 1) "" else "s"} to \"${dest.pack.name}\""
                                        }
                                    }
                                }
                            },
                            enabled = fits,
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        dest.pack.name,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        if (isSysDest) "${dest.stickers.size} stickers · unlimited"
                                        else "${dest.stickers.size}/30 · $left left",
                                        style = MaterialTheme.typography.labelMedium,
                                        color =
                                            if (fits) MaterialTheme.colorScheme.onSurfaceVariant
                                            else MaterialTheme.colorScheme.error,
                                    )
                                }
                                if (fits) Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { moveTargets = null }) { Text("Cancel") } },
        )
    }
    if (confirmBulkDelete) {
        AlertDialog(
            onDismissRequest = { confirmBulkDelete = false },
            title = {
                Text(
                    "Remove ${activeSelected.size} sticker${if (activeSelected.size == 1) "" else "s"}?"
                )
            },
            text = { Text("This deletes the selected stickers and their originals from this pack.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val toRemove = activeSelected
                        confirmBulkDelete = false
                        selecting = false
                        selectedIds = emptySet()
                        model.action {
                            toRemove.forEach { model.repo.remove(it) }
                            withContext(Dispatchers.Main) {
                                model.message =
                                    "Removed ${toRemove.size} sticker${if (toRemove.size == 1) "" else "s"}."
                            }
                        }
                    }
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmBulkDelete = false }) { Text("Keep") }
            },
        )
    }
}

@Composable
private fun ImportScreen(
    model: StudioModel,
    packs: List<PackContents>,
    destination: String?,
    select: (String) -> Unit,
    create: () -> Unit,
) {
    val chosen = packs.firstOrNull { it.pack.id == destination }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().testTag("import-list"),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "${model.pending.size} file${if (model.pending.size == 1) "" else "s"} ready to preview",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Tap any item to crop or edit. Add photos, GIFs and videos to the same pack.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            items(model.pending.size, key = { model.pending[it].media.file.path }) { index ->
                val item = model.pending[index]
                Card(onClick = { model.editIncoming(index) }) {
                    Row(
                        Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MediaThumbnail(item.media, Modifier.size(64.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.media.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                if (item.media.animated)
                                    "Animated · ${"%.1f".format(item.media.duration/1000f)}s"
                                else "Static image",
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${item.media.width} × ${item.media.height}",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                if (item.reviewed) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                    ) {
                                        Text(
                                            "Edited",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier =
                                                Modifier.padding(
                                                    horizontal = 6.dp,
                                                    vertical = 1.dp,
                                                ),
                                        )
                                    }
                                }
                            }
                        }
                        IconButton(onClick = { model.editIncoming(index) }) {
                            Icon(Icons.Outlined.Tune, "Edit ${item.media.name}")
                        }
                        IconButton(onClick = { model.drop(index) }) {
                            Icon(Icons.Outlined.Close, "Remove ${item.media.name}")
                        }
                    }
                }
            }
            item {
                Text(
                    "Save to a pack",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
            val orderedPacks =
                packs.sortedBy {
                    when (it.pack.kind) {
                        "unpacked" -> 0
                        "pack" -> 1
                        else -> 2
                    }
                }
            items(orderedPacks, key = { it.pack.id }) { c ->
                val isSysDest = c.pack.isSystem
                val left = (30 - c.stickers.size).coerceAtLeast(0)
                OutlinedCard(onClick = { select(c.pack.id) }) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = destination == c.pack.id,
                            onClick = { select(c.pack.id) },
                        )
                        Column {
                            Text(c.pack.name, fontWeight = FontWeight.Medium)
                            Text(
                                if (isSysDest)
                                    "${c.stickers.size} stickers · no limit"
                                else "${c.stickers.size}/30 · $left left",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
            item {
                OutlinedButton(onClick = create, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.Add, null)
                    Text("Create a new pack")
                }
            }
        }
        Surface(tonalElevation = 3.dp, shadowElevation = 4.dp) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { model.discard() }) {
                    Text("Discard")
                }
                Button(
                    onClick = { destination?.let { model.saveImports(it) } },
                    enabled = chosen != null && (chosen.pack.isSystem || chosen.stickers.size < 30),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Save ${model.pending.size} sticker${if (model.pending.size == 1) "" else "s"}")
                }
            }
        }
    }
}

@Composable
fun MediaThumbnail(media: Incoming, modifier: Modifier = Modifier) {
    if (media.kind == "video") {
        val bitmap by
            produceState<android.graphics.Bitmap?>(null, media.file) {
                value =
                    withContext(Dispatchers.IO) {
                        runCatching { MediaEngine.firstFrame(media.file) }.getOrNull()
                    }
            }
        bitmap?.let {
            androidx.compose.foundation.Image(it.asComposeImage(), "Video preview", modifier)
        }
            ?: Box(
                modifier.background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Movie, "Video")
            }
    } else AsyncImage(media.file, "Media preview", modifier)
}

fun android.graphics.Bitmap.asComposeImage() = this.asImageBitmap()

@Composable
private fun PackNameDialog(
    title: String,
    pack: Pack?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var name by remember { mutableStateOf(pack?.name ?: "") }
    var author by remember { mutableStateOf(pack?.author ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 128) name = it },
                    label = { Text("Pack name") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = author,
                    onValueChange = { if (it.length <= 128) author = it },
                    label = { Text("Author / publisher") },
                    placeholder = { Text("Sticker Studio") },
                    singleLine = true,
                )
                if (pack == null) {
                    Text(
                        "You can keep a draft until it has 3 stickers.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, author) }, enabled = name.isNotBlank()) {
                Text("Save pack")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

fun Modifier.checker(dark: Boolean = false): Modifier = drawBehind {
    val cell = 16.dp.toPx()
    drawRect(if (dark) Color(0xFF25232B) else Color(0xFFF4F1F7))
    for (y in 0..(size.height / cell).toInt()) for (x in 0..(size.width / cell).toInt()) if (
        (x + y) % 2 == 0
    )
        drawRect(
            if (dark) Color(0xFF37333F) else Color(0xFFE6E0EC),
            topLeft = androidx.compose.ui.geometry.Offset(x * cell, y * cell),
            size = androidx.compose.ui.geometry.Size(cell, cell),
        )
}
