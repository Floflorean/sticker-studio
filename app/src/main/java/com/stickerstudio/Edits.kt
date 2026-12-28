package com.stickerstudio

import android.graphics.*
import kotlin.math.*
import org.json.JSONArray
import org.json.JSONObject

data class BrushPoint(val x: Float, val y: Float)

data class Stroke(val points: List<BrushPoint>, val size: Float, val restore: Boolean)

data class Edit(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
    val turns: Int = 0,
    val strokes: List<Stroke> = emptyList(),
    val text: String = "",
    val textX: Float = .5f,
    val textY: Float = .8f,
    val textSize: Float = 48f,
    val outline: Float = 8f,
    val start: Int = 0,
    val end: Int = 10000,
    val textColor: Int = Color.WHITE,
) {
    fun json(): String =
        JSONObject()
            .apply {
                put("left", left)
                put("top", top)
                put("right", right)
                put("bottom", bottom)
                put("turns", turns)
                put("text", text)
                put("textX", textX)
                put("textY", textY)
                put("textSize", textSize)
                put("outline", outline)
                put("start", start)
                put("end", end)
                put("textColor", textColor)
                put(
                    "strokes",
                    JSONArray().apply {
                        strokes.forEach { s ->
                            put(
                                JSONObject().apply {
                                    put("size", s.size)
                                    put("restore", s.restore)
                                    put(
                                        "points",
                                        JSONArray().apply {
                                            s.points.forEach { p ->
                                                put(JSONArray(listOf(p.x, p.y)))
                                            }
                                        },
                                    )
                                }
                            )
                        }
                    },
                )
            }
            .toString()

    companion object {
        fun parse(raw: String): Edit =
            runCatching {
                    val o = JSONObject(raw)
                    Edit(
                        o.optDouble("left", 0.0).toFloat(),
                        o.optDouble("top", 0.0).toFloat(),
                        o.optDouble("right", 1.0).toFloat(),
                        o.optDouble("bottom", 1.0).toFloat(),
                        o.optInt("turns"),
                        buildList {
                            val a = o.optJSONArray("strokes") ?: JSONArray()
                            for (i in 0 until a.length()) {
                                val s = a.getJSONObject(i)
                                val ps = s.getJSONArray("points")
                                add(
                                    Stroke(
                                        (0 until ps.length()).map {
                                            BrushPoint(
                                                ps.getJSONArray(it).getDouble(0).toFloat(),
                                                ps.getJSONArray(it).getDouble(1).toFloat(),
                                            )
                                        },
                                        s.getDouble("size").toFloat(),
                                        s.getBoolean("restore"),
                                    )
                                )
                            }
                        },
                        o.optString("text"),
                        o.optDouble("textX", .5).toFloat(),
                        o.optDouble("textY", .8).toFloat(),
                        o.optDouble("textSize", 48.0).toFloat(),
                        o.optDouble("outline", 8.0).toFloat(),
                        o.optInt("start"),
                        o.optInt("end", 10000),
                        o.optInt("textColor", Color.WHITE),
                    )
                }
                .getOrDefault(Edit())
    }
}

object AlphaDilation {
    /** Baseline reference algorithm (kept internal for bit-exact benchmark & test comparison). */
    internal fun dilateBaseline(
        alphaValues: IntArray,
        size: Int,
        radius: Int,
        checkpoint: () -> Unit = {},
    ): IntArray {
        val dilated = IntArray(size * size)
        val deque = IntArray(size)
        for (dy in -radius..radius) {
            checkpoint()
            val reach = sqrt((radius * radius - dy * dy).toDouble()).toInt()
            for (y in 0 until size) {
                val sy = y + dy
                if (sy !in 0 until size) continue
                var head = 0
                var tail = 0
                var next = 0
                val rowOff = sy * size
                val dstOff = y * size
                for (x in 0 until size) {
                    while (next <= min(size - 1, x + reach)) {
                        while (tail > head && alphaValues[rowOff + deque[tail - 1]] <= alphaValues[rowOff + next])
                            tail--
                        deque[tail++] = next++
                    }
                    while (tail > head && deque[head] < x - reach) head++
                    val at = dstOff + x
                    val v = alphaValues[rowOff + deque[head]]
                    if (v > dilated[at]) dilated[at] = v
                }
            }
        }
        return dilated
    }

    /**
     * Optimized exact circular dilation:
     * - Precomputes per-row max alpha so empty transparent rows are skipped completely.
     * - Caches horizontal max-filtered source rows by (sy, reach) instead of recomputing
     *   the sliding-window deque once per (y, dy) pair (up to 2x fewer deque passes).
     * - Bit-exact identical output to [dilateBaseline].
     */
    fun dilate(
        alphaValues: IntArray,
        size: Int,
        radius: Int,
        checkpoint: () -> Unit = {},
    ): IntArray {
        val dilated = IntArray(size * size)
        if (radius <= 0) {
            System.arraycopy(alphaValues, 0, dilated, 0, dilated.size)
            return dilated
        }
        val rowHasInk = BooleanArray(size)
        var anyInk = false
        for (sy in 0 until size) {
            val rowOff = sy * size
            var has = false
            for (x in 0 until size) {
                if (alphaValues[rowOff + x] != 0) {
                    has = true
                    break
                }
            }
            if (has) {
                rowHasInk[sy] = true
                anyInk = true
            }
        }
        if (!anyInk) return dilated

        // Precompute reach per |dy| (0..radius) and group rows by reach.
        val reachTable = IntArray(radius + 1) { absDy ->
            sqrt((radius * radius - absDy * absDy).toDouble()).toInt()
        }
        val deque = IntArray(size)
        val filteredRow = IntArray(size)

        // Outer loop over source rows with ink: compute horizontal max once per (sy, reach).
        for (sy in 0 until size) {
            if (!rowHasInk[sy]) continue
            checkpoint()
            val rowOff = sy * size
            var lastReach = -1
            var lastStart = 0
            var lastEnd = 0
            for (absDy in 0..radius) {
                val reach = reachTable[absDy]
                if (reach != lastReach) {
                    lastReach = reach
                    var head = 0
                    var tail = 0
                    var next = 0
                    var minX = size
                    var maxX = -1
                    for (x in 0 until size) {
                        val right = min(size - 1, x + reach)
                        while (next <= right) {
                            val nv = alphaValues[rowOff + next]
                            while (tail > head && alphaValues[rowOff + deque[tail - 1]] <= nv) tail--
                            deque[tail++] = next++
                        }
                        val left = x - reach
                        while (tail > head && deque[head] < left) head++
                        val v = alphaValues[rowOff + deque[head]]
                        filteredRow[x] = v
                        if (v != 0) {
                            if (x < minX) minX = x
                            maxX = x
                        }
                    }
                    lastStart = minX
                    lastEnd = maxX
                }
                if (lastStart > lastEnd) continue
                val y1 = sy - absDy
                if (y1 >= 0) {
                    val dstOff = y1 * size
                    for (x in lastStart..lastEnd) {
                        val v = filteredRow[x]
                        if (v > dilated[dstOff + x]) dilated[dstOff + x] = v
                    }
                }
                if (absDy != 0) {
                    val y2 = sy + absDy
                    if (y2 < size) {
                        val dstOff = y2 * size
                        for (x in lastStart..lastEnd) {
                            val v = filteredRow[x]
                            if (v > dilated[dstOff + x]) dilated[dstOff + x] = v
                        }
                    }
                }
            }
        }
        return dilated
    }
}

object Renderer {
    fun render(
        source: Bitmap,
        edit: Edit,
        still: Boolean = true,
        checkpoint: () -> Unit = {},
    ): Bitmap {
        val turns = ((edit.turns % 4) + 4) % 4
        val rotated =
            if (turns == 0) source
            else
                Bitmap.createBitmap(
                    source,
                    0,
                    0,
                    source.width,
                    source.height,
                    Matrix().apply { postRotate(turns * 90f) },
                    true,
                )
        val safeL = edit.left.coerceIn(0f, .95f)
        val safeT = edit.top.coerceIn(0f, .95f)
        val safeR = edit.right.coerceIn(safeL + .05f, 1f)
        val safeB = edit.bottom.coerceIn(safeT + .05f, 1f)
        val l = (safeL * rotated.width).toInt().coerceIn(0, (rotated.width - 1).coerceAtLeast(0))
        val t = (safeT * rotated.height).toInt().coerceIn(0, (rotated.height - 1).coerceAtLeast(0))
        val r = (safeR * rotated.width).toInt().coerceIn(l + 1, rotated.width)
        val b = (safeB * rotated.height).toInt().coerceIn(t + 1, rotated.height)
        val clean = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        try {
            // Keep brush coordinates fixed while changing the outline width.
            val margin = if (still) 28f else 0f
            val scale = min((512 - 2 * margin) / (r - l), (512 - 2 * margin) / (b - t))
            val w = (r - l) * scale
            val h = (b - t) * scale
            Canvas(clean)
                .drawBitmap(
                    rotated,
                    Rect(l, t, r, b),
                    RectF((512 - w) / 2, (512 - h) / 2, (512 + w) / 2, (512 + h) / 2),
                    Paint(3),
                )
        } catch (tErr: Throwable) {
            if (rotated !== source && !rotated.isRecycled) rotated.recycle()
            if (!clean.isRecycled) clean.recycle()
            throw tErr
        }
        if (rotated !== source) rotated.recycle()
        if (!still) return clean
        val mask = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        try {
            val mc = Canvas(mask)
            mc.drawColor(Color.WHITE)
            edit.strokes.forEach { s ->
                val p =
                    Paint(3).apply {
                        color = Color.WHITE
                        style = Paint.Style.STROKE
                        strokeWidth = s.size
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                        if (!s.restore) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                    }
                val path = Path()
                s.points.forEachIndexed { i, point ->
                    if (i == 0) path.moveTo(point.x * 512, point.y * 512)
                    else path.lineTo(point.x * 512, point.y * 512)
                }
                if (s.points.size == 1) {
                    val point = s.points[0]
                    mc.drawCircle(
                        point.x * 512,
                        point.y * 512,
                        s.size / 2,
                        p.apply { style = Paint.Style.FILL },
                    )
                } else mc.drawPath(path, p)
            }
            Canvas(clean)
                .drawBitmap(
                    mask,
                    0f,
                    0f,
                    Paint(3).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) },
                )
        } catch (tErr: Throwable) {
            if (!clean.isRecycled) clean.recycle()
            throw tErr
        } finally {
            if (!mask.isRecycled) mask.recycle()
        }
        val out = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(out)
            if (edit.outline > 0) {
                val pixels = IntArray(512 * 512)
                clean.getPixels(pixels, 0, 512, 0, 0, 512, 512)
                val alphaValues = IntArray(pixels.size) { pixels[it] ushr 24 }
                val radius = edit.outline.toInt().coerceIn(0, 20)
                val dilated = AlphaDilation.dilate(alphaValues, 512, radius, checkpoint)
                for (i in pixels.indices) pixels[i] = (dilated[i] shl 24) or 0x00ffffff
                val alpha = Bitmap.createBitmap(pixels, 512, 512, Bitmap.Config.ARGB_8888)
                try {
                    canvas.drawBitmap(alpha, 0f, 0f, null)
                } finally {
                    alpha.recycle()
                }
            }
            canvas.drawBitmap(clean, 0f, 0f, null)
            if (edit.text.isNotBlank()) {
                val outlineColor = if (edit.textColor == Color.BLACK) Color.WHITE else Color.BLACK
                val p =
                    Paint(3).apply {
                        textSize = edit.textSize
                        typeface = Typeface.create("sans-serif", Typeface.BOLD)
                        textAlign = Paint.Align.CENTER
                        color = outlineColor
                        style = Paint.Style.STROKE
                        strokeWidth = 6f
                    }
                val lines = edit.text.split('\n')
                lines.forEachIndexed { index, line ->
                    val y = edit.textY * 512 + index * edit.textSize * 1.1f
                    p.style = Paint.Style.STROKE
                    p.color = outlineColor
                    canvas.drawText(line, edit.textX * 512, y, p)
                    p.style = Paint.Style.FILL
                    p.color = edit.textColor
                    canvas.drawText(line, edit.textX * 512, y, p)
                }
            }
            return out
        } catch (tErr: Throwable) {
            if (!out.isRecycled) out.recycle()
            throw tErr
        } finally {
            if (!clean.isRecycled) clean.recycle()
        }
    }
}
