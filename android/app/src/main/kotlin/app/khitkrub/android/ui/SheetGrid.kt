package app.khitkrub.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uniffi.khitkrub_ffi.CellView
import uniffi.khitkrub_ffi.columnName
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val HeaderBg = Color(0xFFF1F5F4)
private val HeaderSel = Color(0xFFCDE7E3)
private val GridLine = Color(0xFFE1E5E4)
private val Accent = Color(0xFF0F7B6C)
private val SelFill = Color(0x220F7B6C)

/** Context-menu entries the grid asks the screen to run. */
enum class GridAction { Cut, Copy, Paste, Clear, InsertRow, DeleteRow, InsertCol, DeleteCol, SortAsc, SortDesc, ColWidth, RowHeight, AutofitCol, AutofitRow, HideCol, HideRow, Unhide }

/**
 * The spreadsheet itself: headers, cells, the selection and the in-cell editor. Geometry (column
 * left edges and row top edges in sheet units, 96 per inch) comes from [SheetState]; this only
 * draws the part on screen and turns touches, mouse clicks and keys into calls back to it.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SheetGrid(
    state: SheetState,
    modifier: Modifier = Modifier,
    gridFocus: FocusRequester,
    onAction: (GridAction) -> Unit,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 256)
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var menuAt by remember { mutableStateOf<IntOffset?>(null) }
    var resizing by remember { mutableStateOf<String?>(null) }
    val editorFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var fling by remember { mutableStateOf<Job?>(null) }
    // Text layouts, overflow widths, header labels and chart pictures, kept until the workbook
    // or the zoom changes: a scroll frame only draws.
    val layouts = remember { HashMap<Long, TextLayoutResult>() }
    val widths = remember { HashMap<Long, Float>() }
    val headers = remember { HashMap<String, TextLayoutResult>() }
    val charts = remember { HashMap<UInt, ImageBitmap>() }
    val cacheKey = remember { longArrayOf(-1, -1) }
    @Suppress("UNUSED_VARIABLE") val rev = state.revision // redraw on every change

    val unit = density.density * state.zoom // px per sheet unit
    val headW = 44f * density.density
    val headH = 24f * density.density

    // Read the zoom when the touch happens: the pointer handlers outlive this composition.
    fun cellAt(p: Offset): Pair<Int, Int>? {
        val unit = density.density * state.zoom
        if (p.x < headW || p.y < headH) return null
        val x = (p.x - headW) / unit + state.scrollX
        val y = (p.y - headH) / unit + state.scrollY
        return state.rowAt(y) to state.colAt(x)
    }

    fun ensureVisible(r: Int, c: Int) {
        val w = (viewSize.width - headW) / unit
        val h = (viewSize.height - headH) / unit
        val x0 = state.colLeft(c); val x1 = state.colLeft(c + 1)
        val y0 = state.rowTop(r); val y1 = state.rowTop(r + 1)
        // A cell wider or taller than the view: show its left / top edge, where typing starts.
        if (x0 < state.scrollX || x1 - x0 > w) state.scrollX = x0
        else if (x1 > state.scrollX + w) state.scrollX = max(0f, x1 - w)
        if (y0 < state.scrollY || y1 - y0 > h) state.scrollY = y0
        else if (y1 > state.scrollY + h) state.scrollY = max(0f, y1 - h)
    }
    state.ensureVisible = ::ensureVisible
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    // Closing the on-screen keyboard (Back, the keyboard's hide key) finishes the entry: the
    // window resizes for the keyboard, so the grid grows back by the keyboard's height.
    val shrunkBy = remember { intArrayOf(0, 0) } // [height when typing began, lowest height since]
    LaunchedEffect(viewSize.height, state.editing) {
        val hgt = viewSize.height
        if (!state.editing) { shrunkBy[0] = 0; shrunkBy[1] = 0; return@LaunchedEffect }
        if (shrunkBy[0] == 0) { shrunkBy[0] = hgt; shrunkBy[1] = hgt }
        shrunkBy[1] = min(shrunkBy[1], hgt)
        val keyboardGap = 180f * density.density // more than the formula bar can grow (150 dp)
        if (shrunkBy[0] - shrunkBy[1] > keyboardGap && hgt - shrunkBy[1] > keyboardGap) {
            state.commitEdit(0, 0); gridFocus.requestFocus()
        }
    }
    // The keyboard shrinks the grid: keep the cell being typed in on screen.
    LaunchedEffect(viewSize, state.editing, state.editSession) {
        if (state.editing && viewSize.height > 0) ensureVisible(state.selection.activeRow.toInt(), state.selection.activeCol.toInt())
    }

    Box(
        modifier
            .clipToBounds()
            .onSizeChanged { viewSize = it }
            .focusRequester(gridFocus)
            .focusable()
            .onPreviewKeyEvent { e -> if (state.editing) false else state.onGridKey(e) }
            // Header edges first: drag a column header's right edge or a row header's bottom edge
            // to resize (touch or mouse); double-tap the edge to fit the contents.
            .pointerInput(Unit) {
                var lastUp = 0L
                var lastEdge = ""
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val mouse = down.type == PointerType.Mouse
                    val zone = (if (mouse) 5f else 14f) * density.density
                    val p = down.position
                    val u = density.density * state.zoom
                    var col = -1; var row = -1
                    if (p.y < headH && p.x > headW) {
                        val x = (p.x - headW) / u + state.scrollX
                        val c = state.colAt(x)
                        val right = headW + (state.colLeft(c + 1) - state.scrollX) * u
                        val left = headW + (state.colLeft(c) - state.scrollX) * u
                        col = if (abs(p.x - right) <= zone) c else if (c > 0 && abs(p.x - left) <= zone) c - 1 else -1
                    } else if (p.x < headW && p.y > headH) {
                        val y = (p.y - headH) / u + state.scrollY
                        val r = state.rowAt(y)
                        val bottom = headH + (state.rowTop(r + 1) - state.scrollY) * u
                        val top = headH + (state.rowTop(r) - state.scrollY) * u
                        row = if (abs(p.y - bottom) <= zone) r else if (r > 0 && abs(p.y - top) <= zone) r - 1 else -1
                    }
                    if ((col < 0 && row < 0) || state.readOnly) return@awaitEachGesture
                    down.consume()
                    fling?.cancel()
                    val edge = if (col >= 0) "c$col" else "r$row"
                    if (edge == lastEdge && down.uptimeMillis - lastUp < viewConfiguration.doubleTapTimeoutMillis) {
                        lastEdge = ""
                        if (col >= 0) state.autofitCol(col) else state.autofitRow(row)
                        while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); e.changes.forEach { it.consume() }; if (e.changes.none { it.pressed }) break }
                        return@awaitEachGesture
                    }
                    resizing = edge
                    val start = if (col >= 0) state.colWidth(col) else state.rowHeight(row)
                    var size = start
                    var dragged = false
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = e.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) { ch.consume(); break }
                        val d = ch.position - p
                        size = start + (if (col >= 0) d.x else d.y) / (density.density * state.zoom)
                        if (abs(if (col >= 0) d.x else d.y) > 1f) dragged = true
                        if (col >= 0) state.previewColWidth(col, size) else state.previewRowHeight(row, size)
                        ch.consume()
                    }
                    resizing = null
                    if (dragged) { if (col >= 0) state.setColWidth(col, size) else state.setRowHeight(row, size) }
                    lastUp = down.uptimeMillis; lastEdge = edge
                }
            }
            // Mouse first (Initial pass): click selects, drag extends, right click opens the menu,
            // the wheel scrolls (Ctrl+wheel zooms). Touch falls through to the detectors below.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var dragging = false
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = e.changes.firstOrNull() ?: continue
                        if (ch.type != PointerType.Mouse || ch.isConsumed) continue
                        when (e.type) {
                            PointerEventType.Scroll -> {
                                val d = ch.scrollDelta
                                if (e.keyboardModifiers.isCtrlPressed) state.zoomTo(state.zoom * if (d.y < 0) 1.1f else 0.9f)
                                else state.scrollBy(d.x * 40f, d.y * 40f)
                                ch.consume()
                            }
                            PointerEventType.Press -> {
                                gridFocus.requestFocus()
                                val hit = cellAt(ch.position)
                                if (e.buttons.isSecondaryPressed) {
                                    if (hit != null && !state.isSelected(hit.first, hit.second)) state.selectCell(hit.first, hit.second)
                                    menuAt = IntOffset(ch.position.x.roundToInt(), ch.position.y.roundToInt())
                                } else if (hit != null) {
                                    if (state.editing) state.commitEdit(0, 0)
                                    if (e.keyboardModifiers.isShiftPressed) state.extendTo(hit.first, hit.second) else state.selectCell(hit.first, hit.second)
                                    dragging = true
                                } else {
                                    headerClick(state, ch.position, headW, headH, density.density * state.zoom)
                                }
                                ch.consume()
                            }
                            PointerEventType.Move -> if (dragging && e.buttons.isPrimaryPressed) {
                                cellAt(ch.position)?.let { state.extendTo(it.first, it.second) }
                                ch.consume()
                            }
                            PointerEventType.Release -> { dragging = false; ch.consume() }
                            else -> {}
                        }
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { p ->
                        gridFocus.requestFocus()
                        val hit = cellAt(p)
                        if (hit == null) { headerClick(state, p, headW, headH, density.density * state.zoom); return@detectTapGestures }
                        if (state.editing) {
                            // A tap while typing finishes the entry and closes the keyboard; on
                            // another cell it also moves there.
                            state.commitEdit(0, 0)
                            keyboard?.hide()
                            if (!state.isActive(hit.first, hit.second)) state.selectCell(hit.first, hit.second)
                            return@detectTapGestures
                        }
                        // A tap selects; a tap on the selected cell opens the menu (as Excel on
                        // phones). Typing: double-tap, the keyboard button, or a hardware key.
                        if (state.isActive(hit.first, hit.second)) menuAt = IntOffset(p.x.roundToInt(), p.y.roundToInt())
                        else state.selectCell(hit.first, hit.second)
                    },
                    onDoubleTap = { p ->
                        gridFocus.requestFocus()
                        cellAt(p)?.let {
                            if (state.editing) state.commitEdit(0, 0)
                            if (!state.isActive(it.first, it.second)) state.selectCell(it.first, it.second)
                            if (!state.readOnly) state.beginEdit(null)
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                // Long press, then drag: select a range; lifting there opens the menu.
                detectDragGesturesAfterLongPress(
                    onDragStart = { p -> cellAt(p)?.let { if (!state.isSelected(it.first, it.second)) state.selectCell(it.first, it.second) } },
                    onDrag = { ch, _ -> cellAt(ch.position)?.let { state.extendTo(it.first, it.second) } },
                    onDragEnd = { menuAt = state.selectionCorner(headW, headH, density.density * state.zoom) },
                )
            }
            .pointerInput(Unit) {
                // One finger pans (and flings on release), two fingers pinch-zoom.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fling?.cancel()
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var pinched = false
                    var moved = 0f
                    val slop = viewConfiguration.touchSlop
                    val holdMs = viewConfiguration.longPressTimeoutMillis
                    while (true) {
                        val ev = awaitPointerEvent()
                        if (ev.changes.any { it.isConsumed }) break
                        // Held still past the long-press time: leave the gesture to range selection.
                        if (moved < slop && ev.changes.first().uptimeMillis - down.uptimeMillis > holdMs) { pinched = true; break }
                        val pressed = ev.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        val z = ev.calculateZoom()
                        val pan = ev.calculatePan()
                        if (pressed.size > 1) pinched = true
                        if (z != 1f && pressed.size > 1) state.zoomTo(state.zoom * z)
                        moved += pan.getDistance()
                        if (moved < slop && pressed.size == 1) continue
                        if (pan != Offset.Zero) {
                            val u = density.density * state.zoom
                            state.scrollBy(-pan.x / u, -pan.y / u)
                        }
                        ev.changes.firstOrNull()?.let { tracker.addPosition(it.uptimeMillis, it.position) }
                        if (pan.getDistance() > 0.5f) ev.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                    if (!pinched) {
                        val v = tracker.calculateVelocity()
                        if (abs(v.x) + abs(v.y) > 300f) {
                            fling = scope.launch {
                                val u = density.density * state.zoom
                                var lastX = 0f; var lastY = 0f
                                AnimationState(initialValue = Offset.Zero, typeConverter = Offset.VectorConverter, initialVelocity = Offset(v.x, v.y))
                                    .animateDecay(exponentialDecay(frictionMultiplier = 1.2f)) {
                                        state.scrollBy(-(value.x - lastX) / u, -(value.y - lastY) / u)
                                        lastX = value.x; lastY = value.y
                                    }
                            }
                        }
                    }
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val zBits = state.zoom.toRawBits().toLong()
            if (cacheKey[0] != state.revision.toLong() || cacheKey[1] != zBits) {
                layouts.clear(); widths.clear(); charts.clear()
                cacheKey[0] = state.revision.toLong(); cacheKey[1] = zBits
            }
            fun layoutOf(cv: CellView, maxW: Int): TextLayoutResult =
                layouts.getOrPut(key(cv.row.toInt(), cv.col.toInt()) xor (maxW.toLong() shl 42)) { layoutCell(measurer, cv, state.zoom, maxW) }
            fun widthOf(cv: CellView): Float = widths.getOrPut(key(cv.row.toInt(), cv.col.toInt())) { layoutOf(cv, Constraints.Infinity).size.width + 6f * unit }
            fun header(t: String): TextLayoutResult = headers.getOrPut(t) { measurer.measure(t, TextStyle(fontSize = 12.sp, color = Color(0xFF475569))) }
            val w = size.width; val h = size.height
            val c0 = state.colAt(state.scrollX); val r0 = state.rowAt(state.scrollY)
            val c1 = state.colAt(state.scrollX + (w - headW) / unit)
            val r1 = state.rowAt(state.scrollY + (h - headH) / unit)
            fun sx(c: Int) = headW + (state.colLeft(c) - state.scrollX) * unit
            fun sy(r: Int) = headH + (state.rowTop(r) - state.scrollY) * unit
            val sel = state.selection

            clipRect(headW, headH, w, h) {
                val cells = state.viewport(r0, c0, r1, c1)
                val filled = HashSet<Long>(cells.size * 2)
                cells.forEach { if (it.text.isNotEmpty() || it.hiddenByMerge) filled.add(key(it.row.toInt(), it.col.toInt())) }
                // Fills.
                cells.forEach { cv ->
                    if (cv.fill >= 0 && !cv.hiddenByMerge) {
                        val r = cv.row.toInt(); val c = cv.col.toInt()
                        drawRect(Color(0xFF000000 or cv.fill.toLong()), Offset(sx(c), sy(r)), Size(sx(c + cv.colSpan.toInt()) - sx(c), sy(r + cv.rowSpan.toInt()) - sy(r)))
                    }
                }
                // Gridlines.
                if (state.gridlines) {
                    for (c in c0..c1 + 1) { val x = sx(c); drawLine(GridLine, Offset(x, headH), Offset(x, h)) }
                    for (r in r0..r1 + 1) { val y = sy(r); drawLine(GridLine, Offset(headW, y), Offset(w, y)) }
                }
                // Merged areas hide the lines inside them.
                cells.filter { (it.rowSpan > 1u || it.colSpan > 1u) && !it.hiddenByMerge }.forEach { cv ->
                    val r = cv.row.toInt(); val c = cv.col.toInt()
                    val bg = if (cv.fill >= 0) Color(0xFF000000 or cv.fill.toLong()) else Color.White
                    drawRect(bg, Offset(sx(c) + 1, sy(r) + 1), Size(sx(c + cv.colSpan.toInt()) - sx(c) - 2, sy(r + cv.rowSpan.toInt()) - sy(r) - 2))
                }
                // Text.
                cells.forEach { cv ->
                    if (cv.text.isEmpty() || cv.hiddenByMerge) return@forEach
                    val r = cv.row.toInt(); val c = cv.col.toInt()
                    var right = c + cv.colSpan.toInt()
                    val left0 = c
                    var leftC = left0
                    // Unwrapped text runs over empty neighbours, as in Excel.
                    if (!cv.wrap && cv.colSpan == 1u) {
                        if (cv.align != "r") while (right <= c1 + 20 && !filled.contains(key(r, right)) && widthOf(cv) > sx(right) - sx(c)) right++
                        if (cv.align != "l") while (leftC > 0 && !filled.contains(key(r, leftC - 1)) && widthOf(cv) > sx(right) - sx(leftC)) leftC--
                    }
                    val x0 = sx(leftC); val x1 = sx(right)
                    val y0 = sy(r); val y1 = sy(r + cv.rowSpan.toInt())
                    val pad = 3f * unit
                    val layout = layoutOf(cv, if (cv.wrap) (sx(c + cv.colSpan.toInt()) - sx(c) - 2 * pad).toInt().coerceAtLeast(1) else Constraints.Infinity)
                    val tw = layout.size.width.toFloat(); val th = layout.size.height.toFloat()
                    drawDataBar(cv, sx(c), y0, sx(c + cv.colSpan.toInt()), y1)
                    val iconW = drawCfIcon(cv, sx(c), y0, y1)
                    val ox = if (cv.wrap) sx(c) + pad + iconW else when (cv.align) {
                        "r" -> x1 - pad - tw
                        "c" -> (x0 + x1 - tw) / 2
                        else -> x0 + pad + iconW
                    }
                    val oy = when (cv.valign) {
                        "t" -> y0 + 1
                        "m" -> (y0 + y1 - th) / 2
                        else -> y1 - th - 1
                    }
                    clipRect(x0, y0, x1, y1) { drawText(layout, topLeft = Offset(ox, oy)) }
                }
                // Cells with only a bar or an icon (the value hidden).
                cells.forEach { cv ->
                    if (cv.text.isNotEmpty() || cv.hiddenByMerge) return@forEach
                    val r = cv.row.toInt(); val c = cv.col.toInt()
                    drawDataBar(cv, sx(c), sy(r), sx(c + 1), sy(r + 1))
                    drawCfIcon(cv, sx(c), sy(r), sy(r + 1))
                }
                // Borders.
                cells.forEach { cv ->
                    if (cv.hiddenByMerge) return@forEach
                    val r = cv.row.toInt(); val c = cv.col.toInt()
                    drawCellBorders(cv, sx(c), sy(r), sx(c + cv.colSpan.toInt()), sy(r + cv.rowSpan.toInt()), unit)
                }
                // Charts and pictures.
                for (o in state.objects()) {
                    val ox = headW + (state.colLeft(o.col.toInt()) + o.dx - state.scrollX) * unit
                    val oy = headH + (state.rowTop(o.row.toInt()) + o.dy - state.scrollY) * unit
                    val ow = o.width * unit; val oh = o.height * unit
                    if (ox > w || oy > h || ox + ow < headW || oy + oh < headH) continue
                    if (o.kind == "image") state.image(o.index)?.let { drawPicture(it, ox, oy, ow, oh) }
                    else {
                        // Drawn once into a picture at this zoom, then only copied while scrolling.
                        val bw = ow.roundToInt().coerceIn(1, 4096); val bh = oh.roundToInt().coerceIn(1, 4096)
                        val pic = charts.getOrPut(o.index) {
                            val bmp = ImageBitmap(bw, bh)
                            CanvasDrawScope().draw(this, layoutDirection, androidx.compose.ui.graphics.Canvas(bmp), Size(bw.toFloat(), bh.toFloat())) {
                                drawChart(state.chartOps(o.index), 0f, 0f, bw.toFloat(), bh.toFloat(), unit * 96f / 72f, measurer)
                            }
                            bmp
                        }
                        drawPicture(pic, ox, oy, ow, oh)
                    }
                }
                // Selection.
                val sx0 = sx(sel.startCol.toInt()); val sx1 = sx(sel.endCol.toInt() + 1)
                val sy0 = sy(sel.startRow.toInt()); val sy1 = sy(sel.endRow.toInt() + 1)
                if (sel.startRow != sel.endRow || sel.startCol != sel.endCol) drawRect(SelFill, Offset(sx0, sy0), Size(sx1 - sx0, sy1 - sy0))
                drawRect(Accent, Offset(sx0, sy0), Size(sx1 - sx0, sy1 - sy0), style = Stroke(2.5f * density.density))
                drawRect(Accent, Offset(sx1 - 4 * density.density, sy1 - 4 * density.density), Size(7 * density.density, 7 * density.density))
            }
            // Column headers.
            drawRect(HeaderBg, Offset(headW, 0f), Size(w - headW, headH))
            clipRect(headW, 0f, w, headH) {
                for (c in c0..c1) {
                    val x0 = sx(c); val x1 = sx(c + 1)
                    if (c in sel.startCol.toInt()..sel.endCol.toInt()) drawRect(HeaderSel, Offset(x0, 0f), Size(x1 - x0, headH))
                    drawLine(GridLine, Offset(x1, 0f), Offset(x1, headH))
                    val t = header(columnName(c.toUInt()))
                    drawText(t, topLeft = Offset((x0 + x1 - t.size.width) / 2, (headH - t.size.height) / 2))
                }
            }
            // Row headers.
            drawRect(HeaderBg, Offset(0f, headH), Size(headW, h - headH))
            clipRect(0f, headH, headW, h) {
                for (r in r0..r1) {
                    val y0 = sy(r); val y1 = sy(r + 1)
                    if (y1 - y0 < 1f) continue
                    if (r in sel.startRow.toInt()..sel.endRow.toInt()) drawRect(HeaderSel, Offset(0f, y0), Size(headW, y1 - y0))
                    drawLine(GridLine, Offset(0f, y1), Offset(headW, y1))
                    val t = header((r + 1).toString())
                    drawText(t, topLeft = Offset((headW - t.size.width) / 2, (y0 + y1 - t.size.height) / 2))
                }
            }
            // Resize handles: the edges of the selected columns / rows (and the one being dragged).
            if (!state.readOnly) {
                val hr = 5f * density.density
                val ec = sel.endCol.toInt(); val er = sel.endRow.toInt()
                val dragC = resizing?.takeIf { it.startsWith("c") }?.drop(1)?.toIntOrNull()
                val dragR = resizing?.takeIf { it.startsWith("r") }?.drop(1)?.toIntOrNull()
                val hx = sx((dragC ?: ec) + 1)
                if (hx > headW) {
                    drawLine(Accent, Offset(hx, 0f), Offset(hx, headH), 2f * density.density)
                    drawCircle(Color.White, hr + 1.5f * density.density, Offset(hx, headH / 2)); drawCircle(Accent, hr, Offset(hx, headH / 2))
                    if (dragC != null) drawLine(Accent.copy(alpha = .6f), Offset(hx, headH), Offset(hx, h), 1.5f * density.density)
                }
                val hy = sy((dragR ?: er) + 1)
                if (hy > headH) {
                    drawLine(Accent, Offset(0f, hy), Offset(headW, hy), 2f * density.density)
                    drawCircle(Color.White, hr + 1.5f * density.density, Offset(headW / 2, hy)); drawCircle(Accent, hr, Offset(headW / 2, hy))
                    if (dragR != null) drawLine(Accent.copy(alpha = .6f), Offset(headW, hy), Offset(w, hy), 1.5f * density.density)
                }
            }
            drawRect(HeaderBg, Offset.Zero, Size(headW, headH))
            drawLine(Color(0xFFCBD5D1), Offset(headW, 0f), Offset(headW, h))
            drawLine(Color(0xFFCBD5D1), Offset(0f, headH), Offset(w, headH))
        }

        // In-cell editor: a real text field, so Gboard, Thai keyboards and voice typing work.
        if (state.editing && !state.editInFormulaBar) {
            val r = state.selection.activeRow.toInt(); val c = state.selection.activeCol.toInt()
            // Over the cell, but always inside the grid: a very wide or tall cell (long wrapped
            // text) gets an editor the size of the visible area, never one over the toolbars.
            val maxW = (viewSize.width - headW).coerceAtLeast(80f * density.density)
            val maxH = ((viewSize.height - headH) * 0.5f).coerceAtLeast(40f * density.density)
            val cw = ((state.colLeft(c + 1) - state.colLeft(c)) * unit).coerceIn(min(120f * density.density, maxW), maxW)
            val ch = ((state.rowTop(r + 1) - state.rowTop(r)) * unit).coerceIn(32f * density.density, maxH)
            val x = (headW + (state.colLeft(c) - state.scrollX) * unit).coerceIn(headW, max(headW, viewSize.width - cw))
            val y = (headH + (state.rowTop(r) - state.scrollY) * unit).coerceIn(headH, max(headH, viewSize.height - ch))
            with(density) {
                BasicTextField(
                    value = state.editValue,
                    onValueChange = { state.editValue = it },
                    singleLine = ch < 60f * density.density,
                    maxLines = if (ch < 60f * density.density) 1 else 20,
                    textStyle = TextStyle(fontSize = (11f * state.zoom * 1.333f).coerceIn(14f, 28f).sp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { state.commitEdit(1, 0); gridFocus.requestFocus() }),
                    modifier = Modifier
                        .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                        .size(cw.toDp(), ch.toDp())
                        .background(Color.White)
                        .border(2.dp, Accent)
                        .focusRequester(editorFocus)
                        .onPreviewKeyEvent { e -> state.onEditorKey(e) { gridFocus.requestFocus() } },
                )
            }
            LaunchedEffect(state.editSession) { editorFocus.requestFocus() }
        }

        DropdownMenu(expanded = menuAt != null, onDismissRequest = { menuAt = null }, offset = with(density) { androidx.compose.ui.unit.DpOffset((menuAt?.x ?: 0).toDp(), ((menuAt?.y ?: 0) - viewSize.height).toDp()) }) {
            @Composable fun item(label: String, a: GridAction) = DropdownMenuItem(text = { Text(label) }, onClick = { menuAt = null; onAction(a) })
            if (!state.readOnly) DropdownMenuItem(text = { Text("แก้ไขเซลล์") }, onClick = { menuAt = null; state.beginEdit(null) })
            item("ตัด", GridAction.Cut); item("คัดลอก", GridAction.Copy); item("วาง", GridAction.Paste)
            item("ล้างเนื้อหา", GridAction.Clear)
            HorizontalDivider()
            item("แทรกแถว", GridAction.InsertRow); item("ลบแถว", GridAction.DeleteRow)
            item("แทรกคอลัมน์", GridAction.InsertCol); item("ลบคอลัมน์", GridAction.DeleteCol)
            HorizontalDivider()
            item("ความกว้างคอลัมน์…", GridAction.ColWidth); item("ความสูงแถว…", GridAction.RowHeight)
            item("ปรับความกว้างพอดีอัตโนมัติ", GridAction.AutofitCol); item("ปรับความสูงพอดีอัตโนมัติ", GridAction.AutofitRow)
            item("ซ่อนคอลัมน์", GridAction.HideCol); item("ซ่อนแถว", GridAction.HideRow); item("ยกเลิกการซ่อน", GridAction.Unhide)
            HorizontalDivider()
            item("เรียง ก → ฮ / A → Z", GridAction.SortAsc); item("เรียง ฮ → ก / Z → A", GridAction.SortDesc)
        }
    }
}

/** A click on a row or column header selects the whole row or column (to the used edge). */
private fun headerClick(state: SheetState, p: Offset, headW: Float, headH: Float, unit: Float) {
    if (p.x < headW && p.y > headH) {
        val r = state.rowAt((p.y - headH) / unit + state.scrollY)
        state.selectRange(r, 0, r, max(state.usedCols, 25))
    } else if (p.y < headH && p.x > headW) {
        val c = state.colAt((p.x - headW) / unit + state.scrollX)
        state.selectRange(0, c, max(state.usedRows, 99), c)
    }
}

private fun key(r: Int, c: Int) = (r.toLong() shl 20) or c.toLong()

private fun cellStyle(cv: CellView, zoom: Float): TextStyle = TextStyle(
    fontSize = (cv.fontSize * 1.333f * zoom).coerceAtLeast(1f).sp, // pt → sheet units (96/in) → sp at this zoom
    fontWeight = if (cv.bold) FontWeight.Bold else FontWeight.Normal,
    fontStyle = if (cv.italic) FontStyle.Italic else FontStyle.Normal,
    textDecoration = when {
        cv.underline && cv.strike -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
        cv.underline -> TextDecoration.Underline
        cv.strike -> TextDecoration.LineThrough
        else -> null
    },
    color = if (cv.color >= 0) Color(0xFF000000 or cv.color.toLong()) else Color(0xFF111827),
)

private fun layoutCell(m: androidx.compose.ui.text.TextMeasurer, cv: CellView, zoom: Float, maxW: Int): TextLayoutResult =
    m.measure(cv.text, cellStyle(cv, zoom), softWrap = cv.wrap, maxLines = if (cv.wrap) 20 else 1, constraints = if (maxW == Constraints.Infinity) Constraints() else Constraints(maxWidth = maxW))

private fun measureWidth(m: androidx.compose.ui.text.TextMeasurer, cv: CellView, zoom: Float, unit: Float): Float =
    layoutCell(m, cv, zoom, Constraints.Infinity).size.width + 6f * unit
