package app.khitkrub.android.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import uniffi.khitkrub_ffi.BorderSide
import uniffi.khitkrub_ffi.CellView
import uniffi.khitkrub_ffi.DrawOp
import kotlin.math.max
import kotlin.math.roundToInt

private fun rgb(c: Int, fallback: Color = Color.Black) = if (c >= 0) Color(0xFF000000 or c.toLong()) else fallback
private fun argb(c: Long) = Color(c.toInt())

/** One edge of a cell, from (x0,y0) to (x1,y1); `px` is screen pixels per sheet pixel. */
fun DrawScope.drawBorder(b: BorderSide, x0: Float, y0: Float, x1: Float, y1: Float, px: Float) {
    if (b.width <= 0f) return
    val color = rgb(b.color)
    val w = max(1f, b.width * px * 0.75f)
    val effect = when (b.dash.toInt()) {
        1 -> PathEffect.dashPathEffect(floatArrayOf(4 * w, 2 * w))
        2 -> PathEffect.dashPathEffect(floatArrayOf(w, w))
        else -> null
    }
    if (b.dash.toInt() == 3) {
        // Double: two hairlines a little apart.
        val gap = max(1.5f, px)
        val horizontal = y0 == y1
        val d = if (horizontal) Offset(0f, gap) else Offset(gap, 0f)
        drawLine(color, Offset(x0, y0) - d, Offset(x1, y1) - d, 1f)
        drawLine(color, Offset(x0, y0) + d, Offset(x1, y1) + d, 1f)
    } else {
        drawLine(color, Offset(x0, y0), Offset(x1, y1), w, pathEffect = effect)
    }
}

fun DrawScope.drawCellBorders(cv: CellView, x0: Float, y0: Float, x1: Float, y1: Float, px: Float) {
    drawBorder(cv.borderTop, x0, y0, x1, y0, px)
    drawBorder(cv.borderBottom, x0, y1, x1, y1, px)
    drawBorder(cv.borderLeft, x0, y0, x0, y1, px)
    drawBorder(cv.borderRight, x1, y0, x1, y1, px)
}

/** Conditional formatting: data bar behind the text. */
fun DrawScope.drawDataBar(cv: CellView, x0: Float, y0: Float, x1: Float, y1: Float) {
    if (cv.bar < 0f) return
    val pad = 2f
    val w = (x1 - x0 - 2 * pad) * cv.bar.coerceIn(0f, 1f)
    val c = rgb(cv.barColor, Color(0xFF638EC6))
    drawRect(c.copy(alpha = 0.55f), Offset(x0 + pad, y0 + pad), Size(w, y1 - y0 - 2 * pad))
}

/**
 * Conditional formatting: the icon at the left of the cell. Arrows point up/side/down; traffic
 * lights, signs and the rest are coloured dots from red (lowest) to green (highest); ratings and
 * bars fill in steps. Returns the width the icon takes, so text moves over.
 */
fun DrawScope.drawCfIcon(cv: CellView, x0: Float, y0: Float, y1: Float): Float {
    if (cv.iconSet.isEmpty()) return 0f
    val n = cv.iconSet.takeWhile { it.isDigit() }.toIntOrNull() ?: 3
    val level = if (n <= 1) 1f else cv.icon.toFloat() / (n - 1)
    val color = when {
        level >= 0.75f -> Color(0xFF16A34A)
        level >= 0.4f -> Color(0xFFEAB308)
        else -> Color(0xFFDC2626)
    }
    val s = (y1 - y0) * 0.6f
    val cx = x0 + 3f + s / 2; val cy = (y0 + y1) / 2
    val set = cv.iconSet.lowercase()
    when {
        "arrow" in set -> {
            val p = Path()
            when {
                level >= 0.75f -> { p.moveTo(cx, cy - s / 2); p.lineTo(cx + s / 2, cy + s / 2); p.lineTo(cx - s / 2, cy + s / 2) }
                level >= 0.4f -> { p.moveTo(cx + s / 2, cy); p.lineTo(cx - s / 2, cy - s / 2); p.lineTo(cx - s / 2, cy + s / 2) }
                else -> { p.moveTo(cx, cy + s / 2); p.lineTo(cx + s / 2, cy - s / 2); p.lineTo(cx - s / 2, cy - s / 2) }
            }
            p.close(); drawPath(p, color)
        }
        "rating" in set || "bars" in set || "boxes" in set || "quarters" in set -> {
            val steps = max(n - 1, 1)
            val bw = s / (steps * 1.5f)
            for (i in 0 until steps) {
                val h = s * (i + 1) / steps
                drawRect(if (i < cv.icon.toInt()) Color(0xFF2563EB) else Color(0xFFCBD5E1), Offset(x0 + 3f + i * bw * 1.5f, cy + s / 2 - h), Size(bw, h))
            }
        }
        else -> drawCircle(color, s / 2, Offset(cx, cy))
    }
    return s + 6f
}

/** A picture over the sheet. */
fun DrawScope.drawPicture(img: ImageBitmap, x: Float, y: Float, w: Float, h: Float) {
    drawImage(img, srcOffset = IntOffset.Zero, srcSize = IntSize(img.width, img.height), dstOffset = IntOffset(x.roundToInt(), y.roundToInt()), dstSize = IntSize(max(1, w.roundToInt()), max(1, h.roundToInt())))
}

/** A chart from the engine's drawing steps, given in points; `scale` is screen pixels per point. */
fun DrawScope.drawChart(ops: List<DrawOp>, x: Float, y: Float, w: Float, h: Float, scale: Float, measurer: TextMeasurer) {
    drawRect(Color.White, Offset(x, y), Size(w, h))
    translate(x, y) {
        for (o in ops) {
            val p = o.pts
            when (o.kind) {
                "rect" -> {
                    val tl = Offset(p[0] * scale, p[1] * scale); val sz = Size(p[2] * scale, p[3] * scale)
                    val r = CornerRadius(o.radius * scale)
                    if (o.fill != -1L) drawRoundRect(argb(o.fill), tl, sz, r)
                    if (o.stroke != -1L) drawRoundRect(argb(o.stroke), tl, sz, r, style = Stroke(max(1f, o.strokeWidth * scale)))
                }
                "line" -> if (p.size >= 4) {
                    val path = Path().apply { moveTo(p[0] * scale, p[1] * scale); var i = 2; while (i + 1 < p.size) { lineTo(p[i] * scale, p[i + 1] * scale); i += 2 } }
                    drawPath(path, argb(o.stroke), style = Stroke(max(1f, o.strokeWidth * scale), pathEffect = if (o.dash) PathEffect.dashPathEffect(floatArrayOf(6f * scale, 4f * scale)) else null))
                }
                "polygon" -> if (p.size >= 6) {
                    val path = Path().apply { moveTo(p[0] * scale, p[1] * scale); var i = 2; while (i + 1 < p.size) { lineTo(p[i] * scale, p[i + 1] * scale); i += 2 }; close() }
                    drawPath(path, argb(o.fill))
                    if (o.stroke != -1L) drawPath(path, argb(o.stroke), style = Stroke(max(1f, o.strokeWidth * scale)))
                }
                "wedge" -> {
                    val cx = p[0] * scale; val cy = p[1] * scale; val ro = p[2] * scale; val ri = p[3] * scale
                    val start = Math.toDegrees(p[4].toDouble()).toFloat() - 90f
                    val sweep = Math.toDegrees((p[5] - p[4]).toDouble()).toFloat()
                    val path = Path()
                    if (ri > 0f) {
                        path.arcTo(Rect(cx - ro, cy - ro, cx + ro, cy + ro), start, sweep, true)
                        path.arcTo(Rect(cx - ri, cy - ri, cx + ri, cy + ri), start + sweep, -sweep, false)
                    } else {
                        path.moveTo(cx, cy)
                        path.arcTo(Rect(cx - ro, cy - ro, cx + ro, cy + ro), start, sweep, false)
                    }
                    path.close()
                    drawPath(path, argb(o.fill))
                    if (o.stroke != -1L) drawPath(path, argb(o.stroke), style = Stroke(max(1f, o.strokeWidth * scale)))
                }
                "circle" -> {
                    val c = Offset(p[0] * scale, p[1] * scale); val r = p[2] * scale
                    if (o.fill != -1L) drawCircle(argb(o.fill), r, c)
                    if (o.stroke != -1L) drawCircle(argb(o.stroke), r, c, style = Stroke(max(1f, o.strokeWidth * scale)))
                }
                "text" -> if (o.text.isNotEmpty()) {
                    val t = measurer.measure(o.text, TextStyle(fontSize = (o.size * scale).toSp(), color = argb(o.fill), fontWeight = if (o.bold) FontWeight.Bold else FontWeight.Normal))
                    val ax = p[0] * scale; val ay = p[1] * scale
                    val tx = when (o.align) { "c" -> ax - t.size.width / 2f; "r" -> ax - t.size.width; else -> ax }
                    val ty = when (o.valign) { "m" -> ay - t.size.height / 2f; "b" -> ay - t.size.height; else -> ay }
                    if (o.rotation != 0f) rotate(Math.toDegrees(o.rotation.toDouble()).toFloat(), Offset(ax, ay)) { drawText(t, topLeft = Offset(tx, ty)) }
                    else drawText(t, topLeft = Offset(tx, ty))
                }
            }
        }
    }
    drawRect(Color(0xFFD1D5DB), Offset(x, y), Size(w, h), style = Stroke(1f))
}
