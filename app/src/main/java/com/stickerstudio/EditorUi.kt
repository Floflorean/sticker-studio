@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.stickerstudio

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
        return startEdit.copy(left = nl, top = nt, right = nl + w, bottom = nt + h, strokes = emptyList())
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

    // Pixel-locked 1:1 square crop
    val sl = startEdit.left * imgW
    val st = startEdit.top * imgH
    val sr = startEdit.right * imgW
    val sb = startEdit.bottom * imgH
    val minPx = max(imgW, imgH) * minFrac
    val startSide = min(sr - sl, sb - st).coerceAtLeast(minPx)

    val (nl, nt, nr, nb) =
        when (handle) {
            CropHandle.TOP_LEFT -> {
                val maxSide = min(sr, sb)
                val delta = (-totalDx - totalDy) * 0.5f
                val side = (startSide + delta).coerceIn(minPx, maxSide)
                floatArrayOf(sr - side, sb - side, sr, sb)
            }
            CropHandle.TOP_RIGHT -> {
                val maxSide = min(imgW - sl, sb)
                val delta = (totalDx - totalDy) * 0.5f
                val side = (startSide + delta).coerceIn(minPx, maxSide)
                floatArrayOf(sl, sb - side, sl + side, sb)
            }
            CropHandle.BOTTOM_LEFT -> {
                val maxSide = min(sr, imgH - st)
                val delta = (-totalDx + totalDy) * 0.5f
                val side = (startSide + delta).coerceIn(minPx, maxSide)
                floatArrayOf(sr - side, st, sr, st + side)
            }
            CropHandle.BOTTOM_RIGHT -> {
                val maxSide = min(imgW - sl, imgH - st)
                val delta = (totalDx + totalDy) * 0.5f
                val side = (startSide + delta).coerceIn(minPx, maxSide)
                floatArrayOf(sl, st, sl + side, st + side)
            }
            CropHandle.LEFT -> {
                val cy = (st + sb) * 0.5f
                val maxSide = min(sr, min(cy * 2f, (imgH - cy) * 2f))
                val side = (startSide - totalDx).coerceIn(minPx, maxSide)
                floatArrayOf(sr - side, cy - side * 0.5f, sr, cy + side * 0.5f)
            }
            CropHandle.RIGHT -> {
                val cy = (st + sb) * 0.5f
                val maxSide = min(imgW - sl, min(cy * 2f, (imgH - cy) * 2f))
                val side = (startSide + totalDx).coerceIn(minPx, maxSide)
                floatArrayOf(sl, cy - side * 0.5f, sl + side, cy + side * 0.5f)
            }
            CropHandle.TOP -> {
                val cx = (sl + sr) * 0.5f
                val maxSide = min(sb, min(cx * 2f, (imgW - cx) * 2f))
                val side = (startSide - totalDy).coerceIn(minPx, maxSide)
                floatArrayOf(cx - side * 0.5f, sb - side, cx + side * 0.5f, sb)
            }
            CropHandle.BOTTOM -> {
                val cx = (sl + sr) * 0.5f
                val maxSide = min(imgH - st, min(cx * 2f, (imgW - cx) * 2f))
                val side = (startSide + totalDy).coerceIn(minPx, maxSide)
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
        android.graphics.Color.WHITE,
        android.graphics.Color.BLACK,
        android.graphics.Color.parseColor("#FFD54F"),
        android.graphics.Color.parseColor("#EF5350"),
        android.graphics.Color.parseColor("#4FC3F7"),
        android.graphics.Color.parseColor("#F48FB1"),
    )

@Composable
fun EditorScreen(target: EditorTarget, onDismiss: () -> Unit, onSave: (Edit) -> Unit) {
    var draft by target::draft
    val undo = target.undo
    val redo = target.redo
    var tool by remember { mutableStateOf("Crop") }
    var cropMode by remember { mutableStateOf(CropMode.FREE) }
    var brush by remember { mutableFloatStateOf(36f) }
    var dark by remember { mutableStateOf(false) }
    var play by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    // Used so a continuous slider drag becomes a single undo step.
    var sliderBaseline by remember { mutableStateOf<Edit?>(null) }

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
        if (base != null && base != draft) {
            pushUndo(base)
        }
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
            val b = source
            if (b != null)
                value =
                    withContext(Dispatchers.Default) { MediaEngine.preview(target.media, b, draft) }
        }
    val current by rememberUpdatedState(draft)
    val currentCropMode by rememberUpdatedState(cropMode)

    Dialog(
        onDismissRequest = { leave() },
        properties =
            DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize()) {
            BackHandler { leave() }
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Text(if (target.media.animated) "Animation studio" else "Photo studio")
                        },
                        navigationIcon = {
                            IconButton(onClick = { leave() }) {
                                Icon(Icons.Outlined.Close, "Close editor")
                            }
                        },
                        actions = {
                            Button(
                                onClick = { onSave(draft) },
                                enabled =
                                    source != null &&
                                        (!target.media.animated ||
                                            draft.end - draft.start in 8..10000),
                                modifier = Modifier.padding(end = 8.dp),
                            ) {
                                Text("Save")
                            }
                        },
                    )
                }
            ) { insets ->
                Column(
                    Modifier.padding(insets).fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // FIXED TOP SECTION: canvas + quick actions + tool chips (never fights scroll!)
                    Box(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .heightIn(max = 360.dp)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(24.dp))
                            .checker(dark)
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
                                        Modifier.fillMaxSize(),
                                    )
                                }
                            else -> CircularProgressIndicator()
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row {
                            IconButton(
                                onClick = {
                                    if (undo.isNotEmpty()) {
                                        redo.add(draft)
                                        draft = undo.removeAt(undo.lastIndex)
                                    }
                                },
                                enabled = undo.isNotEmpty(),
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Undo, "Undo")
                            }
                            IconButton(
                                onClick = {
                                    if (redo.isNotEmpty()) {
                                        undo.add(draft)
                                        draft = redo.removeAt(redo.lastIndex)
                                    }
                                },
                                enabled = redo.isNotEmpty(),
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Redo, "Redo")
                            }
                        }
                        if (target.media.animated)
                            FilledTonalIconButton(onClick = { play = !play }) {
                                Icon(
                                    if (play) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                    if (play) "Pause preview" else "Play selection",
                                )
                            }
                        TextButton(onClick = { dark = !dark }) {
                            Text(if (dark) "Light bg" else "Dark bg")
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        (if (target.media.animated) listOf("Crop", "Trim")
                            else listOf("Crop", "Erase", "Restore", "Text", "Outline"))
                            .forEach { label ->
                                FilterChip(
                                    selected = tool == label,
                                    onClick = {
                                        tool = label
                                        play = false
                                    },
                                    label = { Text(label) },
                                )
                            }
                    }

                    // SCROLLABLE BOTTOM SECTION: active tool controls
                    Column(
                        Modifier.weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when (tool) {
                            "Crop" -> {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    FilterChip(
                                        selected = cropMode == CropMode.FREE,
                                        onClick = { cropMode = CropMode.FREE },
                                        label = { Text("Free") },
                                    )
                                    FilterChip(
                                        selected = cropMode == CropMode.SQUARE,
                                        onClick = {
                                            cropMode = CropMode.SQUARE
                                            rotatedSource?.let { bmp ->
                                                change(centerSquareCrop(draft, bmp.width, bmp.height))
                                            }
                                        },
                                        label = { Text("1:1 Square") },
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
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
                                        }
                                    ) {
                                        Icon(Icons.Outlined.Rotate90DegreesCcw, null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Rotate 90°")
                                    }
                                    TextButton(
                                        onClick = {
                                            val reset =
                                                draft.copy(
                                                    left = 0f,
                                                    top = 0f,
                                                    right = 1f,
                                                    bottom = 1f,
                                                    strokes = emptyList(),
                                                )
                                            val next =
                                                if (cropMode == CropMode.SQUARE && rotatedSource != null)
                                                    centerSquareCrop(
                                                        reset,
                                                        rotatedSource!!.width,
                                                        rotatedSource!!.height,
                                                    )
                                                else reset
                                            change(next)
                                        }
                                    ) {
                                        Text("Reset crop")
                                    }
                                }
                                Text(
                                    "Drag corners or edges to crop, or drag inside the box to move it.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (draft.strokes.isNotEmpty())
                                    Text(
                                        "Changing crop or rotation resets brush strokes. Undo restores them.",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                            }
                            "Erase",
                            "Restore" -> {
                                Text(
                                    if (tool == "Erase")
                                        "Brush over the background to remove it."
                                    else "Brush over erased areas to bring the image back."
                                )
                                LabeledSlider(
                                    "Brush size · ${brush.toInt()} px",
                                    brush,
                                    8f..100f,
                                    onChange = { brush = it },
                                )
                            }
                            "Text" -> {
                                OutlinedTextField(
                                    value = draft.text,
                                    onValueChange = {
                                        if (it.length <= 200) change(draft.copy(text = it))
                                    },
                                    label = { Text("Sticker text") },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Color", style = MaterialTheme.typography.labelLarge)
                                    TEXT_COLORS.forEach { argb ->
                                        val selected = draft.textColor == argb
                                        Box(
                                            Modifier.size(30.dp)
                                                .clip(CircleShape)
                                                .background(Color(argb))
                                                .border(
                                                    width = if (selected) 3.dp else 1.dp,
                                                    color =
                                                        if (selected)
                                                            MaterialTheme.colorScheme.primary
                                                        else Color.Gray.copy(alpha = 0.6f),
                                                    shape = CircleShape,
                                                )
                                                .clickable { change(draft.copy(textColor = argb)) }
                                        )
                                    }
                                }
                                LabeledSlider(
                                    "Text size · ${draft.textSize.toInt()}",
                                    draft.textSize,
                                    20f..100f,
                                    onChange = { sliderChange(draft.copy(textSize = it)) },
                                    onFinish = { sliderFinish() },
                                )
                                Text(
                                    "Drag the text on the canvas to position it.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                Text(
                                    "${"%.2f".format(draft.start/1000f)}s – ${"%.2f".format(draft.end/1000f)}s · ${"%.2f".format((draft.end-draft.start)/1000f)}s selected",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Row(
                                    Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    listOf(3000 to "3s", 5000 to "5s", 10000 to "10s").forEach {
                                        (lenMs, label) ->
                                        AssistChip(
                                            onClick = {
                                                val s = draft.start.coerceIn(0, (maxDur - 8).coerceAtLeast(0))
                                                val e = min(maxDur, s + lenMs)
                                                val adjStart =
                                                    if (e - s < lenMs && e == maxDur)
                                                        max(0, maxDur - lenMs)
                                                    else s
                                                change(draft.copy(start = adjStart, end = e))
                                            },
                                            label = { Text(label) },
                                        )
                                    }
                                    if (target.media.duration <= 10000) {
                                        AssistChip(
                                            onClick = {
                                                change(draft.copy(start = 0, end = maxDur))
                                            },
                                            label = { Text("Full") },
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
                                )
                                if (draft.end - draft.start !in 8..10000)
                                    Text(
                                        "Select between 0.008 and 10 seconds to save.",
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                Text(
                                    "If a detailed animation cannot fit in 500 KB, shorten the selection and try again.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
            if (discard)
                AlertDialog(
                    onDismissRequest = { discard = false },
                    title = { Text("Discard these edits?") },
                    text = { Text("Your saved sticker and original will be kept.") },
                    confirmButton = { TextButton(onClick = onDismiss) { Text("Discard edits") } },
                    dismissButton = {
                        TextButton(onClick = { discard = false }) { Text("Keep editing") }
                    },
                )
        }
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

            // 4 dark scrim rectangles outside the crop area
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

            // Rule-of-thirds grid
            val gridColor = Color.White.copy(alpha = 0.35f)
            for (i in 1..2) {
                val gx = cl + cw * i / 3f
                val gy = ct + ch * i / 3f
                drawLine(gridColor, Offset(gx, ct), Offset(gx, cb), strokeWidth = gridStrokePx)
                drawLine(gridColor, Offset(cl, gy), Offset(cr, gy), strokeWidth = gridStrokePx)
            }

            // White crop border
            drawRect(
                color = Color.White,
                topLeft = Offset(cl, ct),
                size = Size(cw, ch),
                style = ComposeStroke(width = borderStrokePx),
            )

            // Edge pills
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

            // L-shaped corner handles
            val arm = min(armPx, min(cw, ch) * 0.4f)
            val lStroke = ComposeStroke(width = handleStrokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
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
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            onValueChangeFinished = onFinish,
            valueRange = range,
        )
    }
}

@Composable
private fun AnimationPlayback(media: Incoming, edit: Edit, modifier: Modifier) {
    var failure by remember { mutableStateOf<String?>(null) }
    val frame by
        produceState<Bitmap?>(null, media.file, edit) {
            try {
                while (true) {
                    withContext(Dispatchers.IO) {
                        val source = FrameSource.open(media, edit.start)
                        val clock = android.os.SystemClock.elapsedRealtime()
                        try {
                            var before = if (media.kind == "video") edit.start else 0
                            while (true) {
                                val next = source.next() ?: break
                                val after = next.second
                                try {
                                    if (after > edit.start && before < edit.end) {
                                        value =
                                            withContext(Dispatchers.Default) {
                                                Renderer.render(next.first, edit, false)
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
                    }
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (e: Exception) {
                failure = e.message ?: "Cannot play this media"
            }
        }
    Box(modifier, contentAlignment = Alignment.Center) {
        frame?.let {
            Image(
                it.asComposeImage(),
                "Cropped and trimmed animation preview",
                Modifier.fillMaxSize(),
            )
        } ?: CircularProgressIndicator()
        failure?.let { Text(it) }
    }
}
