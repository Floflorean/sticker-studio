@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.stickerstudio

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun StudioApp(
    model: StudioModel,
    onToggleTheme: (Offset) -> Unit,
    export: (Pack, String) -> Unit,
) {
    val colors = StudioTheme.colors
    val haptics = rememberAppHaptics()
    val packs by model.packs.collectAsState()
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var renamePackId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletePackId by rememberSaveable { mutableStateOf<String?>(null) }
    var targetChooserPackId by rememberSaveable { mutableStateOf<String?>(null) }
    var homeMenuExpanded by remember { mutableStateOf(false) }
    var packMenuExpanded by remember { mutableStateOf(false) }

    val rename = renamePackId?.let { id -> packs.firstOrNull { it.pack.id == id }?.pack }
    val delete = deletePackId?.let { id -> packs.firstOrNull { it.pack.id == id }?.pack }
    val targetChooser =
        targetChooserPackId?.let { id -> packs.firstOrNull { it.pack.id == id }?.pack }

    var destination by model::destination
    val context = LocalContext.current

    val mediaPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) {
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
    val hasSystemFolders = packs.any { it.pack.isSystem }
    val userPacksOnly = packs.filter { !it.pack.isSystem }
    LaunchedEffect(hasSystemFolders, userPacksOnly.size, imports) {
        if (imports && hasSystemFolders && userPacksOnly.size == 1 && destination == null) {
            destination = userPacksOnly[0].pack.id
        }
    }
    BackHandler(enabled = imports && model.editor == null) {
        model.discard()
    }
    BackHandler(enabled = model.selected != null && !imports && model.editor == null) {
        model.selected = null
    }

    val launchSingleExport = { pack: PackContents ->
        val safeName =
            pack.pack.name
                .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
                .trim()
                .ifBlank { "stickers" }
        exportLauncher.launch("$safeName.wastickers")
    }

    Surface(modifier = Modifier.fillMaxSize(), color = colors.bg) {
        Scaffold(
            containerColor = colors.bg,
            contentColor = colors.textPrimary,
            topBar = {
                when {
                    imports -> {
                        StudioTopBar(
                            title = "Import",
                            left = {
                                IconButton(
                                    onClick = { model.discard() },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Discard imports",
                                        tint = colors.textPrimary,
                                    )
                                }
                            },
                            right = { Spacer(Modifier.width(48.dp)) },
                        )
                    }
                    selected != null -> {
                        StudioTopBar(
                            title = selected.pack.name,
                            left = {
                                Box(
                                    modifier = Modifier.width(68.dp).height(48.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    val backInteraction = remember { MutableInteractionSource() }
                                    Box(
                                        modifier =
                                            Modifier.size(40.dp)
                                                .clip(CircleShape)
                                                .tactileScale(backInteraction, 0.92f)
                                                .clickable(
                                                    interactionSource = backInteraction,
                                                    indication = null,
                                                    role = Role.Button,
                                                ) {
                                                    haptics.tick()
                                                    model.selected = null
                                                },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = "Back to packs",
                                            tint = colors.textPrimary,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                            },
                            right = {
                                if (!selected.pack.isSystem) {
                                    Box {
                                        TopBarCapsule(
                                            firstIcon = Icons.Rounded.IosShare,
                                            firstDesc = "Export .wastickers",
                                            firstEnabled = selected.stickers.isNotEmpty(),
                                            onFirst = { launchSingleExport(selected) },
                                            secondIcon = Icons.Rounded.MoreVert,
                                            secondDesc = "Pack options",
                                            onSecond = { packMenuExpanded = true },
                                        )
                                        DropdownMenu(
                                            expanded = packMenuExpanded,
                                            onDismissRequest = { packMenuExpanded = false },
                                            containerColor = colors.surfaceCard,
                                        ) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text("Edit pack", color = colors.textPrimary)
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Rounded.Edit,
                                                        null,
                                                        tint = colors.textPrimary,
                                                    )
                                                },
                                                onClick = {
                                                    packMenuExpanded = false
                                                    renamePackId = selected.pack.id
                                                },
                                            )
                                            if (selected.pack.exposed) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            "Hide from WhatsApp",
                                                            color = colors.textPrimary,
                                                        )
                                                    },
                                                    leadingIcon = {
                                                        Icon(
                                                            Icons.Rounded.VisibilityOff,
                                                            null,
                                                            tint = colors.textPrimary,
                                                        )
                                                    },
                                                    onClick = {
                                                        packMenuExpanded = false
                                                        model.action {
                                                            model.repo.hide(selected.pack.id)
                                                        }
                                                    },
                                                )
                                            }
                                            DropdownMenuItem(
                                                text = {
                                                    Text("Delete pack", color = colors.coral)
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Rounded.DeleteOutline,
                                                        null,
                                                        tint = colors.coral,
                                                    )
                                                },
                                                onClick = {
                                                    packMenuExpanded = false
                                                    deletePackId = selected.pack.id
                                                },
                                            )
                                        }
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier.width(68.dp).height(48.dp),
                                        contentAlignment = Alignment.CenterEnd,
                                    ) {
                                        IconButton(
                                            onClick = { launchSingleExport(selected) },
                                            enabled = selected.stickers.isNotEmpty(),
                                        ) {
                                            Icon(
                                                Icons.Rounded.IosShare,
                                                contentDescription = "Export .wastickers",
                                                tint =
                                                    if (selected.stickers.isNotEmpty())
                                                        colors.textPrimary
                                                    else colors.textTertiary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                            },
                        )
                    }
                    else -> {
                        StudioTopBar(
                            title = context.getString(R.string.app_name),
                            left = {
                                ThemeArtPill(
                                    isDark = colors.isDark,
                                    onToggle = onToggleTheme,
                                )
                            },
                            right = {
                                Box {
                                    TopBarCapsule(
                                        firstIcon = Icons.Rounded.Add,
                                        firstDesc = "New pack",
                                        onFirst = { showCreate = true },
                                        secondIcon = Icons.Rounded.MoreVert,
                                        secondDesc = "More options",
                                        onSecond = { homeMenuExpanded = true },
                                    )
                                    DropdownMenu(
                                        expanded = homeMenuExpanded,
                                        onDismissRequest = { homeMenuExpanded = false },
                                        containerColor = colors.surfaceCard,
                                    ) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    "Import .wastickers",
                                                    color = colors.textPrimary,
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Rounded.FolderZip,
                                                    null,
                                                    tint = colors.textPrimary,
                                                )
                                            },
                                            onClick = {
                                                homeMenuExpanded = false
                                                archivePicker.launch(arrayOf("*/*"))
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    "Export all packs",
                                                    color =
                                                        if (packs.any { it.stickers.isNotEmpty() })
                                                            colors.textPrimary
                                                        else colors.textTertiary,
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Rounded.Download,
                                                    null,
                                                    tint =
                                                        if (packs.any { it.stickers.isNotEmpty() })
                                                            colors.textPrimary
                                                        else colors.textTertiary,
                                                )
                                            },
                                            enabled = packs.any { it.stickers.isNotEmpty() },
                                            onClick = {
                                                homeMenuExpanded = false
                                                exportAllLauncher.launch(
                                                    "StickerStudio_AllPacks.zip"
                                                )
                                            },
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            },
        ) { insets ->
            Box(Modifier.padding(insets).fillMaxSize()) {
                when {
                    imports ->
                        ImportScreen(
                            model = model,
                            packs = packs,
                            destination = destination,
                            select = { destination = it },
                            create = { showCreate = true },
                        )
                    selected != null ->
                        PackScreen(
                            model = model,
                            c = selected,
                            allPacks = packs,
                            import = {
                                destination = selected.pack.id
                                launchMediaPicker()
                            },
                            export = {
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
                                            else -> targetChooserPackId = selected.pack.id
                                        }
                                    }
                                }
                            },
                        )
                    else ->
                        PackLibrary(
                            packs = packs,
                            repo = model.repo,
                            open = { model.selected = it },
                            import = launchMediaPicker,
                            importArchive = { archivePicker.launch(arrayOf("*/*")) },
                            exportAll = {
                                exportAllLauncher.launch("StickerStudio_AllPacks.zip")
                            },
                        )
                }
            }
        }

        if (showCreate)
            PackNameDialog("New pack", null, onDismiss = { showCreate = false }) { name, author ->
                model.create(name, author) { p ->
                    if (imports) destination = p.id else model.selected = p.id
                    showCreate = false
                }
            }
        rename?.let { p ->
            PackNameDialog("Edit pack", p, onDismiss = { renamePackId = null }) { name, author ->
                model.action { model.repo.rename(p.id, name, author) }
                renamePackId = null
            }
        }
        delete?.let { p ->
            AlertDialog(
                onDismissRequest = { deletePackId = null },
                containerColor = colors.surfaceCard,
                title = { Text("Delete ${p.name}?", color = colors.textPrimary) },
                text = {
                    Text(
                        "Removes the pack, originals, and edits from this phone. Copies already sent in chats remain.",
                        color = colors.textSecondary,
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            model.removePack(p.id)
                            deletePackId = null
                        }
                    ) {
                        Text("Delete", color = colors.coral)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deletePackId = null }) {
                        Text("Keep pack", color = colors.textSecondary)
                    }
                },
            )
        }
        targetChooser?.let { p ->
            AlertDialog(
                onDismissRequest = { targetChooserPackId = null },
                containerColor = colors.surfaceCard,
                title = { Text("Add pack to", color = colors.textPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                targetChooserPackId = null
                                export(p, "com.whatsapp")
                            },
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = colors.accentSolid,
                                    contentColor = colors.onAccentSolid,
                                ),
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Text("WhatsApp", fontWeight = FontWeight.SemiBold)
                        }
                        Surface(
                            onClick = {
                                targetChooserPackId = null
                                export(p, "com.whatsapp.w4b")
                            },
                            shape = CircleShape,
                            color = colors.surfaceHigh,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    "WhatsApp Business",
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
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
            val progress by model.progress.collectAsState()
            Dialog(onDismissRequest = {}) {
                Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceCard) {
                    Column(
                        Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(label, style = StudioType.TitleNav, color = colors.textPrimary)
                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            color = colors.accentSolid,
                            trackColor = colors.surfaceHigh,
                            modifier = Modifier.fillMaxWidth().clip(CircleShape),
                        )
                        Text(
                            "${(progress * 100).toInt()}% · Processing on device",
                            style = StudioType.Caption,
                            color = colors.textSecondary,
                        )
                        TextButton(
                            onClick = { model.cancel() },
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            Text("Cancel", color = colors.textSecondary)
                        }
                    }
                }
            }
        }
        if (model.errors.isNotEmpty())
            AlertDialog(
                onDismissRequest = { model.errors = emptyList() },
                containerColor = colors.surfaceCard,
                title = { Text("Some files need attention", color = colors.textPrimary) },
                text = {
                    Column(
                        Modifier.heightIn(max = 350.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        model.errors.forEach {
                            Text(it, style = StudioType.Body, color = colors.textSecondary)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { model.errors = emptyList() }) {
                        Text("Got it", color = colors.accent)
                    }
                },
            )
        model.message?.let { msg ->
            AlertDialog(
                onDismissRequest = { model.message = null },
                containerColor = colors.surfaceCard,
                text = { Text(msg, style = StudioType.Body, color = colors.textPrimary) },
                confirmButton = {
                    TextButton(onClick = { model.message = null }) {
                        Text("OK", color = colors.accent)
                    }
                },
            )
        }
    }
}

@Composable
private fun StudioTopBar(
    title: String,
    left: @Composable () -> Unit,
    right: @Composable () -> Unit,
) {
    val colors = StudioTheme.colors
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .background(colors.bg)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(68.dp), contentAlignment = Alignment.CenterStart) { left() }
        Text(
            text = title,
            style = StudioType.TitleNav,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Box(modifier = Modifier.width(68.dp), contentAlignment = Alignment.CenterEnd) { right() }
    }
}

/** Borderless 60x28dp tonal action capsule matching ThemeArtPill width for optical symmetry. */
@Composable
private fun TopBarCapsule(
    firstIcon: ImageVector,
    firstDesc: String,
    onFirst: () -> Unit,
    secondIcon: ImageVector,
    secondDesc: String,
    onSecond: () -> Unit,
    firstEnabled: Boolean = true,
) {
    val colors = StudioTheme.colors
    val haptics = rememberAppHaptics()
    val firstSrc = remember { MutableInteractionSource() }
    val secondSrc = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier.width(60.dp).height(48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier.width(60.dp)
                    .height(28.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceHigh),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.width(29.5.dp).fillMaxHeight().tactileScale(firstSrc, 0.88f),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    firstIcon,
                    contentDescription = null,
                    tint = if (firstEnabled) colors.textPrimary else colors.textTertiary,
                    modifier = Modifier.size(17.dp),
                )
            }
            VerticalDivider(
                modifier = Modifier.height(14.dp),
                thickness = 0.5.dp,
                color = colors.divider,
            )
            Box(
                modifier = Modifier.width(30.dp).fillMaxHeight().tactileScale(secondSrc, 0.88f),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    secondIcon,
                    contentDescription = null,
                    tint = colors.textPrimary,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier =
                    Modifier.width(30.dp)
                        .fillMaxHeight()
                        .semantics { contentDescription = firstDesc }
                        .clickable(
                            enabled = firstEnabled,
                            interactionSource = firstSrc,
                            indication = null,
                            role = Role.Button,
                        ) {
                            haptics.tick()
                            onFirst()
                        }
            )
            Box(
                modifier =
                    Modifier.width(30.dp)
                        .fillMaxHeight()
                        .semantics { contentDescription = secondDesc }
                        .clickable(
                            interactionSource = secondSrc,
                            indication = null,
                            role = Role.Button,
                        ) {
                            haptics.tick()
                            onSecond()
                        }
            )
        }
    }
}

@Composable
private fun PillActionButton(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val haptics = rememberAppHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val alpha = if (enabled) 1f else 0.4f
    Surface(
        modifier =
            modifier
                .height(44.dp)
                .tactileScale(interactionSource, 0.96f)
                .clip(CircleShape)
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                ) {
                    haptics.tick()
                    onClick()
                },
        shape = CircleShape,
        color = containerColor.copy(alpha = containerColor.alpha * alpha),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = contentColor.copy(alpha = alpha),
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                style = StudioType.RowTitle,
                fontWeight = FontWeight.SemiBold,
                color = contentColor.copy(alpha = alpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
    val colors = StudioTheme.colors
    val haptics = rememberAppHaptics()
    val userPacks = packs.filter { !it.pack.isSystem }
    val unpacked = packs.firstOrNull { it.pack.kind == "unpacked" }
    val archived = packs.firstOrNull { it.pack.kind == "archived" }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
    ) {
        // Quick action pills (borderless tonal, zero purple hero box)
        item {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PillActionButton(
                    label = "Import media",
                    icon = Icons.Rounded.PhotoLibrary,
                    containerColor = colors.accentSoft,
                    contentColor = colors.accent,
                    onClick = import,
                    modifier = Modifier.weight(1f),
                )
                PillActionButton(
                    label = ".wastickers",
                    icon = Icons.Rounded.FolderZip,
                    containerColor = colors.surfaceCard,
                    contentColor = colors.textPrimary,
                    onClick = importArchive,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Inset Grouped: Unpacked & Archived
        if (unpacked != null || archived != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceCard,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                ) {
                    Column {
                        unpacked?.let { u ->
                            FolderRow(
                                icon = Icons.Rounded.Inbox,
                                iconTint = colors.accent,
                                title = "Unpacked",
                                count = u.stickers.size,
                                onClick = {
                                    haptics.tick()
                                    open(u.pack.id)
                                },
                            )
                        }
                        if (unpacked != null && archived != null) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 52.dp),
                                thickness = 0.5.dp,
                                color = colors.divider,
                            )
                        }
                        archived?.let { a ->
                            FolderRow(
                                icon = Icons.Rounded.Archive,
                                iconTint = colors.textSecondary,
                                title = "Archived",
                                count = a.stickers.size,
                                onClick = {
                                    haptics.tick()
                                    open(a.pack.id)
                                },
                            )
                        }
                    }
                }
            }
        }

        // Section header: Packs + Export all
        item {
            Column(
                modifier = Modifier.padding(bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "Packs",
                            style = StudioType.SectionTitle,
                            color = colors.textPrimary,
                        )
                        Text(
                            "${userPacks.size}",
                            style = StudioType.Caption,
                            color = colors.textTertiary,
                        )
                    }
                    if (packs.any { it.stickers.isNotEmpty() }) {
                        val exportSrc = remember { MutableInteractionSource() }
                        Row(
                            modifier =
                                Modifier.clip(CircleShape)
                                    .tactileScale(exportSrc, 0.94f)
                                    .clickable(
                                        interactionSource = exportSrc,
                                        indication = null,
                                        role = Role.Button,
                                    ) {
                                        haptics.tick()
                                        exportAll()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                "Export all",
                                style = StudioType.Caption,
                                fontWeight = FontWeight.Medium,
                                color = colors.accent,
                            )
                        }
                    }
                }

                if (userPacks.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surfaceCard,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesomeMosaic,
                                contentDescription = null,
                                modifier = Modifier.size(32.dp),
                                tint = colors.textTertiary,
                            )
                            Text(
                                "No packs yet",
                                style = StudioType.SectionTitle,
                                color = colors.textPrimary,
                            )
                            Text(
                                "Tap + to create a pack or import .wastickers.",
                                style = StudioType.Body,
                                color = colors.textSecondary,
                            )
                        }
                    }
                }
            }
        }
        if (userPacks.isNotEmpty()) {
            itemsIndexed(userPacks, key = { _, c -> c.pack.id }) { idx, c ->
                val isFirst = idx == 0
                val isLast = idx == userPacks.lastIndex
                val shape = RoundedCornerShape(
                    topStart = if (isFirst) 16.dp else 0.dp,
                    topEnd = if (isFirst) 16.dp else 0.dp,
                    bottomStart = if (isLast) 16.dp else 0.dp,
                    bottomEnd = if (isLast) 16.dp else 0.dp,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(colors.surfaceCard),
                ) {
                    if (!isFirst) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 82.dp),
                            thickness = 0.5.dp,
                            color = colors.divider,
                        )
                    }
                    PackRow(
                        c = c,
                        repo = repo,
                        onClick = {
                            haptics.tick()
                            open(c.pack.id)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    count: Int,
    onClick: () -> Unit,
) {
    val colors = StudioTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .tactileScale(interactionSource, 0.985f)
                .clickable(interactionSource = interactionSource, indication = null) { onClick() }
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
        Text(
            title,
            style = StudioType.RowTitle,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Text(
            "$count",
            style = StudioType.Caption,
            color = colors.textSecondary,
        )
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.textTertiary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun PackRow(c: PackContents, repo: Repository, onClick: () -> Unit) {
    val colors = StudioTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isDraft = c.stickers.size < 3

    Row(
        modifier =
            Modifier.fillMaxWidth()
                .tactileScale(interactionSource, 0.985f)
                .clickable(interactionSource = interactionSource, indication = null) { onClick() }
                .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Clean borderless sticker preview (NO checkerboard, NO white halo)
        Box(
            modifier =
                Modifier.size(54.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (c.stickers.isEmpty()) {
                Icon(
                    Icons.Rounded.Image,
                    contentDescription = null,
                    tint = colors.textTertiary,
                    modifier = Modifier.size(24.dp),
                )
            } else {
                AsyncImage(
                    model =
                        if (c.pack.tray.isNotBlank()) File(repo.folder(c.pack.id), c.pack.tray)
                        else repo.file(c.stickers.first()),
                    contentDescription = "Pack preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                c.pack.name,
                style = StudioType.RowTitle,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                buildString {
                    append("${c.stickers.size}/30")
                    if (c.pack.author.isNotBlank()) append(" · ${c.pack.author}")
                },
                style = StudioType.Caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isDraft) {
            Box(
                modifier =
                    Modifier.clip(CircleShape)
                        .background(colors.neutralBadgeBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    "Draft",
                    style = StudioType.Micro,
                    color = colors.neutralBadgeFg,
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.textTertiary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun PackScreen(
    model: StudioModel,
    c: PackContents,
    allPacks: List<PackContents>,
    import: () -> Unit,
    export: () -> Unit,
) {
    val colors = StudioTheme.colors
    val haptics = rememberAppHaptics()
    var focusId by rememberSaveable(c.pack.id) { mutableStateOf<String?>(null) }
    val focus = focusId?.let { id -> c.stickers.firstOrNull { it.id == id } }
    var selecting by rememberSaveable(c.pack.id) { mutableStateOf(false) }
    var selectedIdList by rememberSaveable(c.pack.id) { mutableStateOf(arrayListOf<String>()) }
    val selectedIds = selectedIdList.toSet()
    fun updateSelectedIds(next: Set<String>) {
        selectedIdList = ArrayList(next)
    }
    var moveTargets by remember { mutableStateOf<List<Sticker>?>(null) }
    var confirmBulkDelete by rememberSaveable(c.pack.id) { mutableStateOf(false) }

    val isSystem = c.pack.isSystem
    val isArchivedFolder = c.pack.kind == "archived"
    val otherPacks = allPacks.filter { it.pack.id != c.pack.id }
    val activeSelected = c.stickers.filter { it.id in selectedIds }

    Column(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier.padding(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Clean borderless summary card
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surfaceCard,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(
                                modifier =
                                    Modifier.size(56.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(colors.surfaceHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (c.pack.tray.isNotBlank()) {
                                    AsyncImage(
                                        File(model.repo.folder(c.pack.id), c.pack.tray),
                                        "Pack icon",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(
                                        when (c.pack.kind) {
                                            "unpacked" -> Icons.Rounded.Inbox
                                            "archived" -> Icons.Rounded.Archive
                                            else -> Icons.Rounded.Collections
                                        },
                                        null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    if (isSystem)
                                        "${c.stickers.size} sticker${if (c.stickers.size == 1) "" else "s"}"
                                    else "${c.stickers.size} of 30",
                                    style = StudioType.SectionTitle,
                                    color = colors.textPrimary,
                                )
                                Text(
                                    when {
                                        c.pack.kind == "unpacked" -> "Inbox · no limit"
                                        c.pack.kind == "archived" -> "Hidden from WhatsApp"
                                        c.pack.author.isNotBlank() -> c.pack.author
                                        c.pack.exposed -> "Added to WhatsApp"
                                        else -> "Local pack"
                                    },
                                    style = StudioType.Caption,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (!isSystem && c.stickers.size < 3) {
                                Box(
                                    modifier =
                                        Modifier.clip(CircleShape)
                                            .background(colors.amberSoft)
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        "Need ${3 - c.stickers.size}",
                                        style = StudioType.Micro,
                                        color = colors.amber,
                                    )
                                }
                            }
                        }
                    }

                    if (!isSystem) {
                        val missing = Limits.issues(c.stickers.size, c.pack.tray.isNotBlank())
                        PillActionButton(
                            label = "Add to WhatsApp",
                            icon = Icons.Rounded.ChatBubbleOutline,
                            containerColor = colors.accentSolid,
                            contentColor = colors.onAccentSolid,
                            enabled = missing.isEmpty(),
                            onClick = export,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        )
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PillActionButton(
                            label = "Import",
                            icon = Icons.Rounded.Add,
                            containerColor = colors.surfaceCard,
                            contentColor = colors.textPrimary,
                            enabled = isSystem || c.stickers.size < 30,
                            onClick = import,
                            modifier = Modifier.weight(1f),
                        )
                        PillActionButton(
                            label = if (selecting) "Done" else "Select",
                            icon =
                                if (selecting) Icons.Rounded.Check
                                else Icons.Rounded.CheckCircleOutline,
                            containerColor =
                                if (selecting) colors.accentSoft else colors.surfaceCard,
                            contentColor = if (selecting) colors.accent else colors.textPrimary,
                            enabled = c.stickers.isNotEmpty(),
                            onClick = {
                                selecting = !selecting
                                updateSelectedIds(emptySet())
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (c.stickers.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.AddPhotoAlternate,
                            contentDescription = null,
                            tint = colors.textTertiary,
                            modifier = Modifier.size(34.dp),
                        )
                        Text(
                            "Empty",
                            style = StudioType.SectionTitle,
                            color = colors.textPrimary,
                        )
                        Text(
                            "Tap Import to add photos, GIFs, or videos.",
                            style = StudioType.Body,
                            color = colors.textSecondary,
                        )
                    }
                }
            }

            // Borderless native-look sticker grid (NO checkerboard halo!)
            items(c.stickers, key = { it.id }) { s ->
                val isSelected = s.id in selectedIds
                val tileInteraction = remember { MutableInteractionSource() }
                val bgColor by
                    animateColorAsState(
                        targetValue =
                            if (selecting && isSelected) colors.accentSoft
                            else colors.surfaceCard,
                        label = "stickerTileBg",
                    )

                Box(
                    modifier =
                        Modifier.aspectRatio(1f)
                            .tactileScale(tileInteraction, 0.94f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(bgColor)
                            .semantics {
                                if (selecting) {
                                    role = Role.Checkbox
                                    selected = isSelected
                                }
                            }
                            .clickable(
                                interactionSource = tileInteraction,
                                indication = null,
                            ) {
                                haptics.tick()
                                if (selecting) {
                                    updateSelectedIds(
                                        if (isSelected) selectedIds - s.id
                                        else selectedIds + s.id
                                    )
                                } else {
                                    focusId = s.id
                                }
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = model.repo.file(s),
                        contentDescription = "Sticker ${s.position + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)),
                    )
                    if (s.duration > 0) {
                        Box(
                            modifier =
                                Modifier.align(Alignment.BottomEnd)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.Black.copy(alpha = 0.65f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text(
                                "GIF",
                                style = StudioType.Micro.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                    if (selecting) {
                        Box(
                            modifier =
                                Modifier.align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) colors.accentSolid
                                        else Color.Black.copy(alpha = 0.42f)
                                    ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isSelected) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = colors.onAccentSolid,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (selecting) {
            Surface(color = colors.floatingPillBg, shadowElevation = 10.dp) {
                Row(
                    Modifier.fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillActionButton(
                        label = "Move (${activeSelected.size})",
                        icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                        containerColor = colors.accentSolid,
                        contentColor = colors.onAccentSolid,
                        enabled = activeSelected.isNotEmpty() && otherPacks.isNotEmpty(),
                        onClick = { moveTargets = activeSelected },
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            val toArchive = activeSelected
                            selecting = false
                            updateSelectedIds(emptySet())
                            model.action {
                                val destId =
                                    if (isArchivedFolder) model.repo.unpackedId()
                                    else model.repo.archivedId()
                                val count = model.repo.moveToPack(toArchive, destId)
                                withContext(Dispatchers.Main) {
                                    model.message =
                                        if (isArchivedFolder)
                                            "Moved $count sticker${if (count == 1) "" else "s"} to Unpacked."
                                        else
                                            "Archived $count sticker${if (count == 1) "" else "s"}."
                                }
                            }
                        },
                        enabled = activeSelected.isNotEmpty(),
                        modifier =
                            Modifier.size(48.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceHigh),
                    ) {
                        Icon(
                            if (isArchivedFolder) Icons.Rounded.Unarchive
                            else Icons.Rounded.Archive,
                            contentDescription =
                                if (isArchivedFolder) "Unarchive selected" else "Archive selected",
                            tint =
                                if (activeSelected.isNotEmpty()) colors.textPrimary
                                else colors.textTertiary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = { confirmBulkDelete = true },
                        enabled = activeSelected.isNotEmpty(),
                        modifier =
                            Modifier.size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    if (activeSelected.isNotEmpty()) colors.coralSoft
                                    else colors.surfaceHigh
                                ),
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Remove selected",
                            tint =
                                if (activeSelected.isNotEmpty()) colors.coral
                                else colors.textTertiary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }

    // Modern borderless ModalBottomSheet for sticker preview & actions (no white checkerboard!)
    focus?.let { s ->
        ModalBottomSheet(
            onDismissRequest = { focusId = null },
            containerColor = colors.surfaceCard,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = { BottomSheetDefaults.DragHandle(color = colors.textTertiary) },
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier =
                        Modifier.size(196.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(colors.surfaceHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = model.repo.file(s),
                        contentDescription = "Sticker preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)),
                    )
                    if (s.duration > 0) {
                        Box(
                            modifier =
                                Modifier.align(Alignment.BottomEnd)
                                    .padding(10.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.Black.copy(alpha = 0.65f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                "GIF",
                                style = StudioType.Micro,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                }

                // Primary Edit pill
                PillActionButton(
                    label = "Edit sticker",
                    icon = Icons.Rounded.Tune,
                    containerColor = colors.accentSolid,
                    contentColor = colors.onAccentSolid,
                    onClick = {
                        focusId = null
                        model.openEditor(s)
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                )

                // Inset Grouped action list
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        if (c.stickers.size > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val canEarlier = c.stickers.first().id != s.id
                                val canLater = c.stickers.last().id != s.id
                                SheetHalfAction(
                                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                    label = "Earlier",
                                    enabled = canEarlier,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    model.action { model.repo.move(s, -1) }
                                    focusId = null
                                }
                                VerticalDivider(
                                    modifier = Modifier.height(24.dp),
                                    thickness = 0.5.dp,
                                    color = colors.divider,
                                )
                                SheetHalfAction(
                                    icon = Icons.AutoMirrored.Rounded.ArrowForward,
                                    label = "Later",
                                    enabled = canLater,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    model.action { model.repo.move(s, 1) }
                                    focusId = null
                                }
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = colors.divider)
                        }
                        SheetActionRow(
                            icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                            label = "Move to another pack",
                            enabled = otherPacks.isNotEmpty(),
                        ) {
                            focusId = null
                            moveTargets = listOf(s)
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 48.dp),
                            thickness = 0.5.dp,
                            color = colors.divider,
                        )
                        SheetActionRow(
                            icon =
                                if (isArchivedFolder) Icons.Rounded.Unarchive
                                else Icons.Rounded.Archive,
                            label =
                                if (isArchivedFolder) "Unarchive to Unpacked"
                                else "Archive sticker",
                        ) {
                            focusId = null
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
                        if (!isSystem) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 48.dp),
                                thickness = 0.5.dp,
                                color = colors.divider,
                            )
                            SheetActionRow(
                                icon = Icons.Rounded.StarOutline,
                                label = "Use as pack icon",
                            ) {
                                model.action { model.repo.chooseTray(s) }
                                focusId = null
                            }
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 48.dp),
                            thickness = 0.5.dp,
                            color = colors.divider,
                        )
                        SheetActionRow(
                            icon = Icons.Rounded.DeleteOutline,
                            label = "Remove sticker",
                            tint = colors.coral,
                        ) {
                            model.action { model.repo.remove(s) }
                            focusId = null
                        }
                    }
                }
            }
        }
    }

    moveTargets?.let { list ->
        AlertDialog(
            onDismissRequest = { moveTargets = null },
            containerColor = colors.surfaceCard,
            title = {
                Text(
                    "Move ${list.size} sticker${if (list.size == 1) "" else "s"} to",
                    color = colors.textPrimary,
                )
            },
            text = {
                Surface(shape = RoundedCornerShape(16.dp), color = colors.surfaceHigh) {
                    Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                        otherPacks.forEachIndexed { idx, dest ->
                            val isSysDest = dest.pack.isSystem
                            val left = (30 - dest.stickers.size).coerceAtLeast(0)
                            val fits = isSysDest || list.size <= left
                            if (idx > 0) {
                                HorizontalDivider(thickness = 0.5.dp, color = colors.divider)
                            }
                            Row(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .clickable(enabled = fits) {
                                            moveTargets = null
                                            selecting = false
                                            updateSelectedIds(emptySet())
                                            model.action {
                                                val moved =
                                                    model.repo.moveToPack(list, dest.pack.id)
                                                withContext(Dispatchers.Main) {
                                                    model.message =
                                                        "Moved $moved sticker${if (moved == 1) "" else "s"} to \"${dest.pack.name}\""
                                                }
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        dest.pack.name,
                                        style = StudioType.RowTitle,
                                        fontWeight = FontWeight.Medium,
                                        color =
                                            if (fits) colors.textPrimary else colors.textTertiary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        if (isSysDest) "${dest.stickers.size} stickers · unlimited"
                                        else "${dest.stickers.size}/30 · $left left",
                                        style = StudioType.Caption,
                                        color = if (fits) colors.textSecondary else colors.coral,
                                    )
                                }
                                if (fits) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.DriveFileMove,
                                        null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { moveTargets = null }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            },
        )
    }

    if (confirmBulkDelete) {
        AlertDialog(
            onDismissRequest = { confirmBulkDelete = false },
            containerColor = colors.surfaceCard,
            title = {
                Text(
                    "Remove ${activeSelected.size} sticker${if (activeSelected.size == 1) "" else "s"}?",
                    color = colors.textPrimary,
                )
            },
            text = {
                Text(
                    "Deletes the selected stickers and their originals from this pack.",
                    color = colors.textSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val toRemove = activeSelected
                        confirmBulkDelete = false
                        selecting = false
                        updateSelectedIds(emptySet())
                        model.action {
                            toRemove.forEach { model.repo.remove(it) }
                            withContext(Dispatchers.Main) {
                                model.message =
                                    "Removed ${toRemove.size} sticker${if (toRemove.size == 1) "" else "s"}."
                            }
                        }
                    }
                ) {
                    Text("Remove", color = colors.coral)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmBulkDelete = false }) {
                    Text("Keep", color = colors.textSecondary)
                }
            },
        )
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    tint: Color? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = StudioTheme.colors
    val haptics = rememberAppHaptics()
    val fg = (tint ?: colors.textPrimary).let { if (enabled) it else colors.textTertiary }
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clickable(enabled = enabled) {
                    haptics.tick()
                    onClick()
                }
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
        Text(
            label,
            style = StudioType.RowTitle,
            fontWeight = FontWeight.Medium,
            color = fg,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SheetHalfAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = StudioTheme.colors
    val haptics = rememberAppHaptics()
    val fg = if (enabled) colors.textPrimary else colors.textTertiary
    Row(
        modifier =
            modifier
                .clickable(enabled = enabled) {
                    haptics.tick()
                    onClick()
                }
                .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = StudioType.RowTitle, color = fg)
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
    val colors = StudioTheme.colors
    val chosen = packs.firstOrNull { it.pack.id == destination }
    val orderedPacks =
        packs.sortedBy {
            when (it.pack.kind) {
                "unpacked" -> 0
                "pack" -> 1
                else -> 2
            }
        }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().testTag("import-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text(
                    "${model.pending.size} file${if (model.pending.size == 1) "" else "s"} ready",
                    style = StudioType.SectionTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = colors.surfaceCard) {
                    Column {
                        model.pending.forEachIndexed { index, item ->
                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 76.dp),
                                    thickness = 0.5.dp,
                                    color = colors.divider,
                                )
                            }
                            Row(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .clickable { model.editIncoming(index) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier =
                                        Modifier.size(52.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(colors.surfaceHigh),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    MediaThumbnail(
                                        item.media,
                                        Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                                    )
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        item.media.name,
                                        style = StudioType.RowTitle,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            if (item.media.animated)
                                                "Animated · ${"%.1f".format(item.media.duration / 1000f)}s"
                                            else "${item.media.width} × ${item.media.height}",
                                            style = StudioType.Caption,
                                            color = colors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (item.reviewed) {
                                            Box(
                                                modifier =
                                                    Modifier.clip(CircleShape)
                                                        .background(colors.accentSoft)
                                                        .padding(
                                                            horizontal = 6.dp,
                                                            vertical = 1.dp,
                                                        )
                                            ) {
                                                Text(
                                                    "Edited",
                                                    style = StudioType.Micro,
                                                    color = colors.accent,
                                                )
                                            }
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { model.editIncoming(index) },
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Tune,
                                        "Edit ${item.media.name}",
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { model.drop(index) },
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        "Remove ${item.media.name}",
                                        tint = colors.textTertiary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    "Save to",
                    style = StudioType.SectionTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = colors.surfaceCard) {
                    Column {
                        orderedPacks.forEachIndexed { idx, c ->
                            val isSysDest = c.pack.isSystem
                            val left = (30 - c.stickers.size).coerceAtLeast(0)
                            val isChosen = destination == c.pack.id
                            if (idx > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 52.dp),
                                    thickness = 0.5.dp,
                                    color = colors.divider,
                                )
                            }
                            Row(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .clickable { select(c.pack.id) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = isChosen,
                                    onClick = { select(c.pack.id) },
                                    colors =
                                        RadioButtonDefaults.colors(
                                            selectedColor = colors.accent,
                                            unselectedColor = colors.textTertiary,
                                        ),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        c.pack.name,
                                        style = StudioType.RowTitle,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.textPrimary,
                                    )
                                    Text(
                                        if (isSysDest) "${c.stickers.size} stickers · unlimited"
                                        else "${c.stickers.size}/30 · $left left",
                                        style = StudioType.Caption,
                                        color = colors.textSecondary,
                                    )
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = colors.divider)
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable { create() }
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Add,
                                null,
                                tint = colors.accent,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                "New pack",
                                style = StudioType.RowTitle,
                                fontWeight = FontWeight.Medium,
                                color = colors.accent,
                            )
                        }
                    }
                }
            }
        }
        Surface(color = colors.floatingPillBg, shadowElevation = 10.dp) {
            Row(
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { model.discard() }) {
                    Text("Discard", color = colors.textSecondary)
                }
                PillActionButton(
                    label =
                        "Save ${model.pending.size} sticker${if (model.pending.size == 1) "" else "s"}",
                    icon = Icons.Rounded.Check,
                    containerColor = colors.accentSolid,
                    contentColor = colors.onAccentSolid,
                    enabled = chosen != null && (chosen.pack.isSystem || chosen.stickers.size < 30),
                    onClick = { destination?.let { model.saveImports(it) } },
                    modifier = Modifier.weight(1f).height(46.dp),
                )
            }
        }
    }
}

@Composable
fun MediaThumbnail(media: Incoming, modifier: Modifier = Modifier) {
    val colors = StudioTheme.colors
    if (media.kind == "video") {
        val bitmap by
            produceState<android.graphics.Bitmap?>(null, media.file) {
                value =
                    withContext(Dispatchers.IO) {
                        runCatching { MediaEngine.firstFrame(media.file, maxEdge = 256) }.getOrNull()
                    }
            }
        bitmap?.let {
            Image(
                it.asComposeImage(),
                "Video preview",
                contentScale = ContentScale.Fit,
                modifier = modifier,
            )
        }
            ?: Box(
                modifier.background(colors.surfaceHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Movie, "Video", tint = colors.textTertiary)
            }
    } else {
        AsyncImage(
            media.file,
            "Media preview",
            contentScale = ContentScale.Fit,
            modifier = modifier,
        )
    }
}

fun android.graphics.Bitmap.asComposeImage() = this.asImageBitmap()

@Composable
private fun PackNameDialog(
    title: String,
    pack: Pack?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    val colors = StudioTheme.colors
    var name by rememberSaveable(pack?.id) { mutableStateOf(pack?.name ?: "") }
    var author by rememberSaveable(pack?.id) { mutableStateOf(pack?.author ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceCard,
        title = { Text(title, color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = name,
                    onValueChange = { if (it.length <= 128) name = it },
                    label = { Text("Pack name") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors =
                        TextFieldDefaults.colors(
                            focusedContainerColor = colors.surfaceHigh,
                            unfocusedContainerColor = colors.surfaceHigh,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary,
                            focusedLabelColor = colors.accent,
                            unfocusedLabelColor = colors.textSecondary,
                        ),
                    modifier = Modifier.fillMaxWidth(),
                )
                TextField(
                    value = author,
                    onValueChange = { if (it.length <= 128) author = it },
                    label = { Text("Author / publisher") },
                    placeholder = { Text("Sticker Studio") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors =
                        TextFieldDefaults.colors(
                            focusedContainerColor = colors.surfaceHigh,
                            unfocusedContainerColor = colors.surfaceHigh,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary,
                            focusedLabelColor = colors.accent,
                            unfocusedLabelColor = colors.textSecondary,
                            unfocusedPlaceholderColor = colors.textTertiary,
                        ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, author) }, enabled = name.isNotBlank()) {
                Text("Save", color = if (name.isNotBlank()) colors.accent else colors.textTertiary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textSecondary)
            }
        },
    )
}

/** Subtle transparency grid strictly for the Editor canvas (never used on pack/sticker grids). */
fun Modifier.editorChecker(dark: Boolean): Modifier = drawBehind {
    val cell = 14.dp.toPx()
    drawRect(if (dark) Color(0xFF0E1116) else Color(0xFFEFEFF3))
    val alt = if (dark) Color(0xFF171B22) else Color(0xFFE2E2EA)
    for (y in 0..(size.height / cell).toInt()) {
        for (x in 0..(size.width / cell).toInt()) {
            if ((x + y) % 2 == 0) {
                drawRect(
                    alt,
                    topLeft = Offset(x * cell, y * cell),
                    size = Size(cell, cell),
                )
            }
        }
    }
}
