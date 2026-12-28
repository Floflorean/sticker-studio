@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.stickerstudio

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke as ComposeStroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

enum class CropMode {
    FREE,
    SQUARE,
}

private enum class CropHandle {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    LEFT,
    RIGHT,
    TOP,
    BOTTOM,
    MOVE,
}

private data class FittedRect(val left: Float, val top: Float, val width: Float, val height: Float)

private fun computeFittedRect(canvasSize: IntSize, imgW: Int, imgH: Int): FittedRect {
    if (canvasSize.width <= 0 || canvasSize.height <= 0 || imgW <= 0 || imgH <= 0) {
        return FittedRect(0f, 0f, canvasSize.width.toFloat(), canvasSize.height.toFloat())
    }
    val cw = canvasSize.width.toFloat()
    val ch = canvasSize.height.toFloat()
    val scale = min(cw / imgW.toFloat(), ch / imgH.toFloat())
    val w = imgW * scale
    val h = imgH * scale
    return FittedRect((cw - w) / 2f, (ch - h) / 2f, w, h)
}

private fun centerSquareCrop(edit: Edit, imgW: Int, imgH: Int): Edit {
    if (imgW <= 0 || imgH <= 0) return edit
    val cw = (edit.right - edit.left) * imgW
    val ch = (edit.bottom - edit.top) * imgH
    val side = min(cw, ch).coerceAtLeast(min(imgW, imgH) * 0.08f)
    val cx = (edit.left + edit.right) * 0.5f * imgW
    val cy = (edit.top + edit.bottom) * 0.5f * imgH
    val half = side * 0.5f
    val clampedCx = cx.coerceIn(half, imgW - half)
    val clampedCy = cy.coerceIn(half, imgH - half)
    return edit.copy(
        left = ((clampedCx - half) / imgW).coerceIn(0f, 1f),
        right = ((clampedCx + half) / imgW).coerceIn(0f, 1f),
        top = ((clampedCy - half) / imgH).coerceIn(0f, 1f),
        bottom = ((clampedCy + half) / imgH).coerceIn(0f, 1f),
        strokes = emptyList(),
    )
}

private fun applyCropDrag(
    startEdit: Edit,
    handle: CropHandle,
    totalDx: Float,
    totalDy: Float,
    imgW: Float,
    imgH: Float,
    mode: CropMode,
): Edit {
    if (imgW <= 1f || imgH <= 1f) return startEdit
    val minFrac = 0.08f
    var l = startEdit.left
    var t = startEdit.top
    var r = startEdit.right
    var b = startEdit.bottom
    val dx = totalDx / imgW
    val dy = totalDy / imgH

    if (handle == CropHandle.MOVE) {
        val w = r - l
        val h = b - t
        val nl = (l + dx).coerceIn(0f, (1f - w).coerceAtLeast(0f))
        val nt = (t + dy).coerceIn(0f, (1f - h).coerceAtLeast(0f))
        return startEdit.copy(
            left = nl,
            top = nt,
            right = nl + w,
            bottom = nt + h,
            strokes = emptyList(),
        )
    }

    if (mode == CropMode.FREE) {
        when (handle) {
            CropHandle.LEFT -> l = (l + dx).coerceIn(0f, r - minFrac)
            CropHandle.RIGHT -> r = (r + dx).coerceIn(l + minFrac, 1f)
            CropHandle.TOP -> t = (t + dy).coerceIn(0f, b - minFrac)
            CropHandle.BOTTOM -> b = (b + dy).coerceIn(t + minFrac, 1f)
            CropHandle.TOP_LEFT -> {
                l = (l + dx).coerceIn(0f, r - minFrac)
                t = (t + dy).coerceIn(0f, b - minFrac)
            }
            CropHandle.TOP_RIGHT -> {
                r = (r + dx).coerceIn(l + minFrac, 1f)
                t = (t + dy).coerceIn(0f, b - minFrac)
            }
            CropHandle.BOTTOM_LEFT -> {
                l = (l + dx).coerceIn(0f, r - minFrac)
                b = (b + dy).coerceIn(t + minFrac, 1f)
            }
            CropHandle.BOTTOM_RIGHT -> {
                r = (r + dx).coerceIn(l + minFrac, 1f)
                b = (b + dy).coerceIn(t + minFrac, 1f)
            }
            CropHandle.MOVE -> Unit
        }
        return startEdit.copy(left = l, top = t, right = r, bottom = b, strokes = emptyList())
    }

    val sl = startEdit.left * imgW
    val st = startEdit.top * imgH
    val sr = startEdit.right * imgW
    val sb = startEdit.bottom * imgH
    val minPx = min(imgW, imgH) * minFrac
    val startSide = min(sr - sl, sb - st).coerceAtLeast(minPx)

    val (nl, nt, nr, nb) =
        when (handle) {
            CropHandle.TOP_LEFT -> {
                val maxSide = min(sr, sb)
                val safeMin = min(minPx, maxSide)
                val delta = (-totalDx - totalDy) * 0.5f
                val side = (startSide + delta).coerceIn(safeMin, maxSide)
                floatArrayOf(sr - side, sb - side, sr, sb)
            }
            CropHandle.TOP_RIGHT -> {
                val maxSide = min(imgW - sl, sb)
                val safeMin = min(minPx, maxSide)
                val delta = (totalDx - totalDy) * 0.5f
                val side = (startSide + delta).coerceIn(safeMin, maxSide)
                floatArrayOf(sl, sb - side, sl + side, sb)
            }
            CropHandle.BOTTOM_LEFT -> {
                val maxSide = min(sr, imgH - st)
                val safeMin = min(minPx, maxSide)
                val delta = (-totalDx + totalDy) * 0.5f
                val side = (startSide + delta).coerceIn(safeMin, maxSide)
                floatArrayOf(sr - side, st, sr, st + side)
            }
            CropHandle.BOTTOM_RIGHT -> {
                val maxSide = min(imgW - sl, imgH - st)
                val safeMin = min(minPx, maxSide)
                val delta = (totalDx + totalDy) * 0.5f
                val side = (startSide + delta).coerceIn(safeMin, maxSide)
                floatArrayOf(sl, st, sl + side, st + side)
            }
            CropHandle.LEFT -> {
                val cy = (st + sb) * 0.5f
                val maxSide = min(sr, min(cy * 2f, (imgH - cy) * 2f))
                val safeMin = min(minPx, maxSide)
                val side = (startSide - totalDx).coerceIn(safeMin, maxSide)
                floatArrayOf(sr - side, cy - side * 0.5f, sr, cy + side * 0.5f)
            }
            CropHandle.RIGHT -> {
                val cy = (st + sb) * 0.5f
                val maxSide = min(imgW - sl, min(cy * 2f, (imgH - cy) * 2f))
                val safeMin = min(minPx, maxSide)
                val side = (startSide + totalDx).coerceIn(safeMin, maxSide)
                floatArrayOf(sl, cy - side * 0.5f, sl + side, cy + side * 0.5f)
            }
            CropHandle.TOP -> {
                val cx = (sl + sr) * 0.5f
                val maxSide = min(sb, min(cx * 2f, (imgW - cx) * 2f))
                val safeMin = min(minPx, maxSide)
                val side = (startSide - totalDy).coerceIn(safeMin, maxSide)
                floatArrayOf(cx - side * 0.5f, sb - side, cx + side * 0.5f, sb)
            }
            CropHandle.BOTTOM -> {
                val cx = (sl + sr) * 0.5f
                val maxSide = min(imgH - st, min(cx * 2f, (imgW - cx) * 2f))
                val safeMin = min(minPx, maxSide)
                val side = (startSide + totalDy).coerceIn(safeMin, maxSide)
                floatArrayOf(cx - side * 0.5f, st, cx + side * 0.5f, st + side)
            }
            CropHandle.MOVE -> floatArrayOf(sl, st, sr, sb)
        }

    return startEdit.copy(
        left = (nl / imgW).coerceIn(0f, 1f),
        top = (nt / imgH).coerceIn(0f, 1f),
        right = (nr / imgW).coerceIn(0f, 1f),
        bottom = (nb / imgH).coerceIn(0f, 1f),
        strokes = emptyList(),
    )
}

private val TEXT_COLORS =
    listOf(
        android.graphics.Color.WHITE to "White",
        android.graphics.Color.BLACK to "Black",
        android.graphics.Color.parseColor("#FFD54F") to "Yellow",
        android.graphics.Color.parseColor("#FB7185") to "Coral",
        android.graphics.Color.parseColor("#38BDF8") to "Blue",
        android.graphics.Color.parseColor("#34D399") to "Emerald",
    )

@Composable
fun EditorScreen(target: EditorTarget, onDismiss: () -> Unit, onSave: (Edit) -> Unit) {
    val colors = StudioTheme.colors
    val haptics = rememberAppHaptics()
    var draft by target::draft
    val undo = target.undo
    val redo = target.redo
    var tool by rememberSaveable { mutableStateOf("Crop") }
    var cropModeName by rememberSaveable { mutableStateOf(CropMode.FREE.name) }
    val cropMode = CropMode.entries.firstOrNull { it.name == cropModeName } ?: CropMode.FREE
    var brush by rememberSaveable { mutableFloatStateOf(36f) }
    var darkCanvas by remember(colors.isDark) { mutableStateOf(colors.isDark) }
    var play by rememberSaveable { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    var sliderBaseline by remember { mutableStateOf<Edit?>(null) }
    var textUndoArmed by remember(tool) { mutableStateOf(true) }

    fun pushUndo(previous: Edit) {
        undo.add(previous)
        if (undo.size > 80) undo.removeAt(0)
        redo.clear()
    }
    fun checkpoint() {
        pushUndo(draft)
    }
    fun change(edit: Edit) {
        if (edit != draft) {
            checkpoint()
            draft = edit
        }
    }
    fun sliderChange(edit: Edit) {
        if (sliderBaseline == null) sliderBaseline = draft
        draft = edit
    }
    fun sliderFinish() {
        val base = sliderBaseline
        if (base != null && base != draft) pushUndo(base)
        sliderBaseline = null
    }
    fun leave() {
        if (draft != target.edit) discard = true else onDismiss()
    }

    val source by
        produceState<Bitmap?>(null, target.media.file) {
            value =
                withContext(Dispatchers.IO) {
                    runCatching { MediaEngine.firstFrame(target.media.file) }
                        .onFailure { error = it.message }
                        .getOrNull()
                }
        }
    val rotatedSource by
        produceState<Bitmap?>(null, source, draft.turns) {
            val base = source ?: return@produceState
            val turns = ((draft.turns % 4) + 4) % 4
            if (turns == 0) {
                value = base
            } else {
                value =
                    withContext(Dispatchers.Default) {
                        Bitmap.createBitmap(
                            base,
                            0,
                            0,
                            base.width,
                            base.height,
                            Matrix().apply { postRotate(turns * 90f) },
                            true,
                        )
                    }
            }
        }
    val preview by
        produceState<Bitmap?>(null, source, draft, tool) {
            if (tool == "Crop") return@produceState
            val b = source ?: return@produceState
            if (value != null && (tool == "Erase" || tool == "Restore" || tool == "Text" || tool == "Outline")) {
                delay(40)
            }
            value = withContext(Dispatchers.Default) { MediaEngine.preview(target.media, b, draft) }
        }
    val current by rememberUpdatedState(draft)
    val currentCropMode by rememberUpdatedState(cropMode)

    Dialog(
        onDismissRequest = { leave() },
        properties =
            DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = colors.bg) {
            BackHandler { leave() }
            Scaffold(
                containerColor = colors.bg,
                contentColor = colors.textPrimary,
                topBar = {
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.width(76.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            IconButton(onClick = { leave() }) {
                                Icon(
                                    Icons.Rounded.Close,
                                    "Close editor",
                                    tint = colors.textPrimary,
                                )
                            }
                        }
                        Text(
                            if (target.media.animated) "Animation" else "Editor",
                            style = StudioType.TitleNav,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        Box(
                            modifier = Modifier.width(76.dp),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            val maxDur = target.media.duration.coerceAtLeast(8)
                            val effectiveEnd = draft.end.coerceAtMost(maxDur)
                            val canSave =
                                source != null &&
                                    (!target.media.animated || effectiveEnd - draft.start in 8..10000)
                            Button(
                                onClick = {
                                    haptics.confirm()
                                    onSave(draft)
                                },
                                enabled = canSave,
                                shape = CircleShape,
                                colors =
                                    ButtonDefaults.buttonColors(
                                        containerColor = colors.accentSolid,
                                        contentColor = colors.onAccentSolid,
                                        disabledContainerColor = colors.surfaceHigh,
                                        disabledContentColor = colors.textTertiary,
                                    ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Text("Save", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                },
            ) { insets ->
                Column(
                    Modifier.padding(insets).fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Fixed top preview/crop canvas (never fights scroll)
                    Box(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .heightIn(max = 360.dp)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .editorChecker(darkCanvas)
                            .align(Alignment.CenterHorizontally),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            play && target.media.animated ->
                                AnimationPlayback(target.media, draft, Modifier.fillMaxSize())
                            tool == "Crop" && rotatedSource != null ->
                                InteractiveCropCanvas(
                                    bitmap = rotatedSource!!,
                                    edit = draft,
                                    mode = currentCropMode,
                                    onDragStart = { checkpoint() },
                                    onCropChange = { draft = it },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            preview != null ->
                                Box(
                                    Modifier.fillMaxSize().pointerInput(tool, brush, play) {
                                        if (play) return@pointerInput
                                        var points = mutableListOf<BrushPoint>()
                                        detectDragGestures(
                                            onDragStart = { position ->
                                                if (tool == "Erase" || tool == "Restore") {
                                                    checkpoint()
                                                    points =
                                                        mutableListOf(
                                                            BrushPoint(
                                                                (position.x / size.width).coerceIn(
                                                                    0f,
                                                                    1f,
                                                                ),
                                                                (position.y / size.height).coerceIn(
                                                                    0f,
                                                                    1f,
                                                                ),
                                                            )
                                                        )
                                                    draft =
                                                        current.copy(
                                                            strokes =
                                                                current.strokes +
                                                                    Stroke(
                                                                        points.toList(),
                                                                        brush,
                                                                        tool == "Restore",
                                                                    )
                                                        )
                                                } else if (tool == "Text") checkpoint()
                                            },
                                            onDrag = { change, delta ->
                                                change.consume()
                                                if (tool == "Erase" || tool == "Restore") {
                                                    points.add(
                                                        BrushPoint(
                                                            (change.position.x / size.width)
                                                                .coerceIn(0f, 1f),
                                                            (change.position.y / size.height)
                                                                .coerceIn(0f, 1f),
                                                        )
                                                    )
                                                    draft =
                                                        current.copy(
                                                            strokes =
                                                                current.strokes.dropLast(1) +
                                                                    Stroke(
                                                                        points.toList(),
                                                                        brush,
                                                                        tool == "Restore",
                                                                    )
                                                        )
                                                } else if (tool == "Text")
                                                    draft =
                                                        current.copy(
                                                            textX =
                                                                (current.textX +
                                                                        delta.x / size.width)
                                                                    .coerceIn(0f, 1f),
                                                            textY =
                                                                (current.textY +
                                                                        delta.y / size.height)
                                                                    .coerceIn(0f, 1f),
                                                        )
                                            },
                                        )
                                    },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        preview!!.asComposeImage(),
                                        "Edited sticker preview",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            else -> CircularProgressIndicator(color = colors.accent)
                        }
                    }

                    // Action row: Undo/Redo, Play/Pause, Canvas bg toggle
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = {
                                    if (undo.isNotEmpty()) {
                                        haptics.tick()
                                        redo.add(draft)
                                        draft = undo.removeAt(undo.lastIndex)
                                    }
                                },
                                enabled = undo.isNotEmpty(),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Undo,
                                    "Undo",
                                    tint =
                                        if (undo.isNotEmpty()) colors.textPrimary
                                        else colors.textTertiary,
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (redo.isNotEmpty()) {
                                        haptics.tick()
                                        undo.add(draft)
                                        draft = redo.removeAt(redo.lastIndex)
                                    }
                                },
                                enabled = redo.isNotEmpty(),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Redo,
                                    "Redo",
                                    tint =
                                        if (redo.isNotEmpty()) colors.textPrimary
                                        else colors.textTertiary,
                                )
                            }
                        }
                        if (target.media.animated) {
                            Box(
                                modifier =
                                    Modifier.size(48.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            haptics.tick()
                                            play = !play
                                        },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier =
                                        Modifier.size(40.dp)
                                            .clip(CircleShape)
                                            .background(colors.accentSoft),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        if (play) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        if (play) "Pause preview" else "Play selection",
                                        tint = colors.accent,
                                    )
                                }
                            }
                        }
                        TextButton(onClick = { darkCanvas = !darkCanvas }) {
                            Text(
                                if (darkCanvas) "Light bg" else "Dark bg",
                                color = colors.textSecondary,
                            )
                        }
                    }

                    // Borderless tonal tool chips
                    Row(
                        Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        (if (target.media.animated) listOf("Crop", "Trim")
                            else listOf("Crop", "Erase", "Restore", "Text", "Outline"))
                            .forEach { label ->
                                EditorPillChip(
                                    label = label,
                                    selected = tool == label,
                                    onClick = {
                                        haptics.tick()
                                        tool = label
                                        play = false
                                    },
                                )
                            }
                    }

                    // Scrollable tool panel
                    Surface(
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        color = colors.surfaceCard,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        Column(
                            Modifier.fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            when (tool) {
                                "Crop" -> {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        EditorPillChip(
                                            label = "Free",
                                            selected = cropMode == CropMode.FREE,
                                            onClick = {
                                                haptics.tick()
                                                cropModeName = CropMode.FREE.name
                                            },
                                        )
                                        EditorPillChip(
                                            label = "1:1 Square",
                                            selected = cropMode == CropMode.SQUARE,
                                            onClick = {
                                                haptics.tick()
                                                cropModeName = CropMode.SQUARE.name
                                                rotatedSource?.let { bmp ->
                                                    change(
                                                        centerSquareCrop(
                                                            draft,
                                                            bmp.width,
                                                            bmp.height,
                                                        )
                                                    )
                                                }
                                            },
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Surface(
                                            onClick = {
                                                haptics.tick()
                                                change(
                                                    draft.copy(
                                                        turns = (draft.turns + 1) % 4,
                                                        left = 0f,
                                                        top = 0f,
                                                        right = 1f,
                                                        bottom = 1f,
                                                        strokes = emptyList(),
                                                    )
                                                )
                                            },
                                            shape = CircleShape,
                                            color = colors.surfaceHigh,
                                        ) {
                                            Row(
                                                Modifier.padding(
                                                    horizontal = 14.dp,
                                                    vertical = 10.dp,
                                                ),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Rotate90DegreesCcw,
                                                    null,
                                                    tint = colors.textPrimary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Text(
                                                    "Rotate 90°",
                                                    style = StudioType.RowTitle,
                                                    color = colors.textPrimary,
                                                )
                                            }
                                        }
                                        TextButton(
                                            onClick = {
                                                haptics.tick()
                                                val reset =
                                                    draft.copy(
                                                        left = 0f,
                                                        top = 0f,
                                                        right = 1f,
                                                        bottom = 1f,
                                                        strokes = emptyList(),
                                                    )
                                                val next =
                                                    if (
                                                        cropMode == CropMode.SQUARE &&
                                                            rotatedSource != null
                                                    )
                                                        centerSquareCrop(
                                                            reset,
                                                            rotatedSource!!.width,
                                                            rotatedSource!!.height,
                                                        )
                                                    else reset
                                                change(next)
                                            }
                                        ) {
                                            Text("Reset", color = colors.textSecondary)
                                        }
                                    }
                                    Text(
                                        "Drag corners or edges to crop, or drag inside to move.",
                                        style = StudioType.Caption,
                                        color = colors.textSecondary,
                                    )
                                    if (draft.strokes.isNotEmpty())
                                        Text(
                                            "Changing crop or rotation clears brush strokes (Undo restores them).",
                                            style = StudioType.Caption,
                                            color = colors.amber,
                                        )
                                }
                                "Erase",
                                "Restore" -> {
                                    Text(
                                        if (tool == "Erase")
                                            "Brush over areas to make them transparent."
                                        else "Brush over erased areas to bring them back.",
                                        style = StudioType.Body,
                                        color = colors.textSecondary,
                                    )
                                    LabeledSlider(
                                        "Brush size · ${brush.toInt()} px",
                                        brush,
                                        8f..100f,
                                        onChange = { brush = it },
                                    )
                                }
                                "Text" -> {
                                    TextField(
                                        value = draft.text,
                                        onValueChange = {
                                            if (it.length <= 200) {
                                                if (textUndoArmed) {
                                                    checkpoint()
                                                    textUndoArmed = false
                                                }
                                                draft = draft.copy(text = it)
                                            }
                                        },
                                        label = { Text("Sticker text") },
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
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        TEXT_COLORS.forEach { (argb, colorName) ->
                                            val selected = draft.textColor == argb
                                            Box(
                                                Modifier.size(48.dp)
                                                    .clip(CircleShape)
                                                    .semantics {
                                                        contentDescription = "Text color $colorName"
                                                    }
                                                    .selectable(
                                                        selected = selected,
                                                        role = Role.RadioButton,
                                                        onClick = {
                                                            haptics.tick()
                                                            change(draft.copy(textColor = argb))
                                                        },
                                                    ),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Box(
                                                    Modifier.size(34.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            if (selected) colors.accent
                                                            else
                                                                colors.textTertiary.copy(
                                                                    alpha = 0.35f
                                                                )
                                                        ),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Box(
                                                        Modifier.size(if (selected) 26.dp else 30.dp)
                                                            .clip(CircleShape)
                                                            .background(Color(argb))
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    LabeledSlider(
                                        "Size · ${draft.textSize.toInt()}",
                                        draft.textSize,
                                        20f..100f,
                                        onChange = { sliderChange(draft.copy(textSize = it)) },
                                        onFinish = { sliderFinish() },
                                    )
                                    Text(
                                        "Drag directly on the canvas to position text.",
                                        style = StudioType.Caption,
                                        color = colors.textSecondary,
                                    )
                                }
                                "Outline" ->
                                    LabeledSlider(
                                        "White outline · ${draft.outline.toInt()} px",
                                        draft.outline,
                                        0f..20f,
                                        onChange = { sliderChange(draft.copy(outline = it)) },
                                        onFinish = { sliderFinish() },
                                    )
                                "Trim" -> {
                                    val maxDur = target.media.duration.coerceAtLeast(8)
                                    val effectiveEnd = draft.end.coerceAtMost(maxDur)
                                    Text(
                                        "${"%.2f".format(draft.start / 1000f)}s – ${"%.2f".format(effectiveEnd / 1000f)}s · ${"%.2f".format((effectiveEnd - draft.start).coerceAtLeast(0) / 1000f)}s",
                                        style = StudioType.SectionTitle,
                                        color = colors.textPrimary,
                                    )
                                    Row(
                                        Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        listOf(3000 to "3s", 5000 to "5s", 10000 to "10s").forEach {
                                            (lenMs, label) ->
                                            EditorPillChip(
                                                label = label,
                                                selected = false,
                                                onClick = {
                                                    haptics.tick()
                                                    val s =
                                                        draft.start.coerceIn(
                                                            0,
                                                            (maxDur - 8).coerceAtLeast(0),
                                                        )
                                                    val e = min(maxDur, s + lenMs)
                                                    val adjStart =
                                                        if (e - s < lenMs && e == maxDur)
                                                            max(0, maxDur - lenMs)
                                                        else s
                                                    change(draft.copy(start = adjStart, end = e))
                                                },
                                            )
                                        }
                                        if (target.media.duration <= 10000) {
                                            EditorPillChip(
                                                label = "Full",
                                                selected =
                                                    draft.start == 0 && draft.end >= maxDur,
                                                onClick = {
                                                    haptics.tick()
                                                    change(draft.copy(start = 0, end = maxDur))
                                                },
                                            )
                                        }
                                    }
                                    RangeSlider(
                                        value =
                                            draft.start.toFloat().coerceIn(0f, maxDur.toFloat())..draft
                                                .end
                                                .toFloat()
                                                .coerceIn(0f, maxDur.toFloat()),
                                        onValueChange = { range ->
                                            sliderChange(
                                                draft.copy(
                                                    start = range.start.toInt(),
                                                    end = range.endInclusive.toInt(),
                                                )
                                            )
                                        },
                                        onValueChangeFinished = { sliderFinish() },
                                        valueRange = 0f..maxDur.toFloat(),
                                        colors =
                                            SliderDefaults.colors(
                                                thumbColor = colors.accent,
                                                activeTrackColor = colors.accentSolid,
                                                inactiveTrackColor = colors.surfaceHigh,
                                            ),
                                    )
                                    if (effectiveEnd - draft.start !in 8..10000)
                                        Text(
                                            "Select between 0.008 and 10 seconds to save.",
                                            color = colors.coral,
                                            style = StudioType.Caption,
                                        )
                                }
                            }
                            error?.let {
                                Text(it, color = colors.coral, style = StudioType.Caption)
                            }
                            Spacer(Modifier.height(16.dp))
                        }
                    }
                }
            }
            if (discard)
                AlertDialog(
                    onDismissRequest = { discard = false },
                    containerColor = colors.surfaceCard,
                    title = { Text("Discard these edits?", color = colors.textPrimary) },
                    text = {
                        Text(
                            "Your saved sticker and original stay untouched.",
                            color = colors.textSecondary,
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = onDismiss) {
                            Text("Discard", color = colors.coral)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { discard = false }) {
                            Text("Keep editing", color = colors.textSecondary)
                        }
                    },
                )
        }
    }
}

@Composable
private fun EditorPillChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = StudioTheme.colors
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) colors.accentSoft else colors.surfaceHigh,
    ) {
        Text(
            label,
            style = StudioType.Caption,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) colors.accent else colors.textSecondary,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun InteractiveCropCanvas(
    bitmap: Bitmap,
    edit: Edit,
    mode: CropMode,
    onDragStart: () -> Unit,
    onCropChange: (Edit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val hitRadiusPx = with(density) { 36.dp.toPx() }
    val armPx = with(density) { 22.dp.toPx() }
    val handleStrokePx = with(density) { 4.dp.toPx() }
    val borderStrokePx = with(density) { 2.dp.toPx() }
    val gridStrokePx = with(density) { 1.dp.toPx() }
    val pillLenPx = with(density) { 28.dp.toPx() }
    val pillThickPx = with(density) { 4.dp.toPx() }

    val latestEdit by rememberUpdatedState(edit)
    val latestMode by rememberUpdatedState(mode)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnCropChange by rememberUpdatedState(onCropChange)

    Box(modifier = modifier) {
        Image(
            bitmap = bitmap.asComposeImage(),
            contentDescription = "Crop preview",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        Canvas(
            Modifier.fillMaxSize().pointerInput(bitmap.width, bitmap.height) {
                var activeHandle: CropHandle? = null
                var dragStartEdit: Edit? = null
                var totalDx = 0f
                var totalDy = 0f

                detectDragGestures(
                    onDragStart = { startPos ->
                        val rect = computeFittedRect(size, bitmap.width, bitmap.height)
                        val e = latestEdit
                        val cl = rect.left + e.left * rect.width
                        val ct = rect.top + e.top * rect.height
                        val cr = rect.left + e.right * rect.width
                        val cb = rect.top + e.bottom * rect.height

                        val corners =
                            listOf(
                                CropHandle.TOP_LEFT to Offset(cl, ct),
                                CropHandle.TOP_RIGHT to Offset(cr, ct),
                                CropHandle.BOTTOM_LEFT to Offset(cl, cb),
                                CropHandle.BOTTOM_RIGHT to Offset(cr, cb),
                            )
                        val cornerHit =
                            corners
                                .map { (h, pt) -> h to hypot(startPos.x - pt.x, startPos.y - pt.y) }
                                .filter { it.second <= hitRadiusPx }
                                .minByOrNull { it.second }
                                ?.first

                        activeHandle =
                            when {
                                cornerHit != null -> cornerHit
                                abs(startPos.x - cl) <= hitRadiusPx &&
                                    startPos.y in (ct - hitRadiusPx)..(cb + hitRadiusPx) ->
                                    CropHandle.LEFT
                                abs(startPos.x - cr) <= hitRadiusPx &&
                                    startPos.y in (ct - hitRadiusPx)..(cb + hitRadiusPx) ->
                                    CropHandle.RIGHT
                                abs(startPos.y - ct) <= hitRadiusPx &&
                                    startPos.x in (cl - hitRadiusPx)..(cr + hitRadiusPx) ->
                                    CropHandle.TOP
                                abs(startPos.y - cb) <= hitRadiusPx &&
                                    startPos.x in (cl - hitRadiusPx)..(cr + hitRadiusPx) ->
                                    CropHandle.BOTTOM
                                startPos.x in cl..cr && startPos.y in ct..cb -> CropHandle.MOVE
                                else -> null
                            }

                        if (activeHandle != null) {
                            dragStartEdit = e
                            totalDx = 0f
                            totalDy = 0f
                            latestOnDragStart()
                        }
                    },
                    onDragEnd = {
                        activeHandle = null
                        dragStartEdit = null
                    },
                    onDragCancel = {
                        activeHandle = null
                        dragStartEdit = null
                    },
                    onDrag = { change, dragAmount ->
                        val h = activeHandle ?: return@detectDragGestures
                        val startE = dragStartEdit ?: return@detectDragGestures
                        change.consume()
                        totalDx += dragAmount.x
                        totalDy += dragAmount.y
                        val rect = computeFittedRect(size, bitmap.width, bitmap.height)
                        latestOnCropChange(
                            applyCropDrag(
                                startEdit = startE,
                                handle = h,
                                totalDx = totalDx,
                                totalDy = totalDy,
                                imgW = rect.width,
                                imgH = rect.height,
                                mode = latestMode,
                            )
                        )
                    },
                )
            }
        ) {
            val rect =
                computeFittedRect(
                    IntSize(size.width.toInt(), size.height.toInt()),
                    bitmap.width,
                    bitmap.height,
                )
            val cl = rect.left + edit.left * rect.width
            val ct = rect.top + edit.top * rect.height
            val cr = rect.left + edit.right * rect.width
            val cb = rect.top + edit.bottom * rect.height
            val cw = cr - cl
            val ch = cb - ct
            val scrim = Color.Black.copy(alpha = 0.58f)

            drawRect(scrim, topLeft = Offset.Zero, size = Size(size.width, ct.coerceAtLeast(0f)))
            drawRect(
                scrim,
                topLeft = Offset(0f, cb),
                size = Size(size.width, (size.height - cb).coerceAtLeast(0f)),
            )
            drawRect(scrim, topLeft = Offset(0f, ct), size = Size(cl.coerceAtLeast(0f), ch))
            drawRect(
                scrim,
                topLeft = Offset(cr, ct),
                size = Size((size.width - cr).coerceAtLeast(0f), ch),
            )

            val gridColor = Color.White.copy(alpha = 0.35f)
            for (i in 1..2) {
                val gx = cl + cw * i / 3f
                val gy = ct + ch * i / 3f
                drawLine(gridColor, Offset(gx, ct), Offset(gx, cb), strokeWidth = gridStrokePx)
                drawLine(gridColor, Offset(cl, gy), Offset(cr, gy), strokeWidth = gridStrokePx)
            }

            drawRect(
                color = Color.White,
                topLeft = Offset(cl, ct),
                size = Size(cw, ch),
                style = ComposeStroke(width = borderStrokePx),
            )

            val midX = (cl + cr) * 0.5f
            val midY = (ct + cb) * 0.5f
            val pillRadius = CornerRadius(pillThickPx / 2f, pillThickPx / 2f)
            drawRoundRect(
                Color.White,
                topLeft = Offset(midX - pillLenPx / 2f, ct - pillThickPx / 2f),
                size = Size(pillLenPx, pillThickPx),
                cornerRadius = pillRadius,
            )
            drawRoundRect(
                Color.White,
                topLeft = Offset(midX - pillLenPx / 2f, cb - pillThickPx / 2f),
                size = Size(pillLenPx, pillThickPx),
                cornerRadius = pillRadius,
            )
            drawRoundRect(
                Color.White,
                topLeft = Offset(cl - pillThickPx / 2f, midY - pillLenPx / 2f),
                size = Size(pillThickPx, pillLenPx),
                cornerRadius = pillRadius,
            )
            drawRoundRect(
                Color.White,
                topLeft = Offset(cr - pillThickPx / 2f, midY - pillLenPx / 2f),
                size = Size(pillThickPx, pillLenPx),
                cornerRadius = pillRadius,
            )

            val arm = min(armPx, min(cw, ch) * 0.4f)
            val lStroke =
                ComposeStroke(
                    width = handleStrokePx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                )
            val cornersPath =
                Path().apply {
                    moveTo(cl, ct + arm); lineTo(cl, ct); lineTo(cl + arm, ct)
                    moveTo(cr - arm, ct); lineTo(cr, ct); lineTo(cr, ct + arm)
                    moveTo(cl, cb - arm); lineTo(cl, cb); lineTo(cl + arm, cb)
                    moveTo(cr - arm, cb); lineTo(cr, cb); lineTo(cr, cb - arm)
                }
            drawPath(cornersPath, Color.White, style = lStroke)
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit = {},
) {
    val colors = StudioTheme.colors
    Column {
        Text(label, style = StudioType.Caption, color = colors.textSecondary)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            onValueChangeFinished = onFinish,
            valueRange = range,
            colors =
                SliderDefaults.colors(
                    thumbColor = colors.accent,
                    activeTrackColor = colors.accentSolid,
                    inactiveTrackColor = colors.surfaceHigh,
                ),
        )
    }
}

@Composable
private fun AnimationPlayback(media: Incoming, edit: Edit, modifier: Modifier) {
    val colors = StudioTheme.colors
    var failure by remember { mutableStateOf<String?>(null) }
    var currentFrame by remember { mutableStateOf<Bitmap?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            currentFrame?.let { if (!it.isRecycled) it.recycle() }
            currentFrame = null
        }
    }
    LaunchedEffect(media.file, edit) {
        val pendingRecycle = ArrayDeque<Bitmap>()
        try {
            while (true) {
                val emitted =
                    withContext(Dispatchers.IO) {
                        val source = FrameSource.open(media, edit.start)
                        val clock = android.os.SystemClock.elapsedRealtime()
                        var emittedFrame = false
                        try {
                            var before = if (media.kind == "video") edit.start else 0
                            while (true) {
                                val next = source.next() ?: break
                                val after = next.second
                                try {
                                    if (after > edit.start && before < edit.end) {
                                        emittedFrame = true
                                        val rendered =
                                            withContext(Dispatchers.Default) {
                                                Renderer.render(next.first, edit, false)
                                            }
                                        val prev = currentFrame
                                        currentFrame = rendered
                                        if (prev != null && prev !== rendered && !prev.isRecycled) {
                                            pendingRecycle.addLast(prev)
                                            if (pendingRecycle.size > 2) {
                                                val old = pendingRecycle.removeFirst()
                                                if (!old.isRecycled) old.recycle()
                                            }
                                        }
                                        delay(
                                            (clock + minOf(after, edit.end) -
                                                    edit.start -
                                                    android.os.SystemClock.elapsedRealtime())
                                                .coerceAtLeast(0)
                                        )
                                    }
                                } finally {
                                    next.first.recycle()
                                }
                                before = after
                                if (after >= edit.end) break
                            }
                        } finally {
                            source.close()
                        }
                        emittedFrame
                    }
                if (!emitted) {
                    failure = "Cannot play this selection"
                    break
                }
            }
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (e: Exception) {
            failure = e.message ?: "Cannot play this media"
        } finally {
            while (pendingRecycle.isNotEmpty()) {
                val old = pendingRecycle.removeFirst()
                if (old !== currentFrame && !old.isRecycled) old.recycle()
            }
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        currentFrame?.takeIf { !it.isRecycled }?.let {
            Image(
                it.asComposeImage(),
                "Cropped and trimmed animation preview",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } ?: CircularProgressIndicator(color = colors.accent)
        failure?.let { Text(it, color = colors.coral, style = StudioType.Caption) }
    }
}
