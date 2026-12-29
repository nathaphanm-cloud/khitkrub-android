package app.khitkrub.android.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import org.json.JSONObject
import uniffi.khitkrub_ffi.CellView
import uniffi.khitkrub_ffi.DocInfo
import uniffi.khitkrub_ffi.FormatState
import uniffi.khitkrub_ffi.KhitKrubDocument
import uniffi.khitkrub_ffi.SelectionInfo
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What the screen does for shortcuts that need Android (clipboard, files). */
interface SheetHost {
    fun copy(cut: Boolean)
    fun paste()
    fun save()
    fun saveAs()
    fun open()
    fun find()
    fun error(message: String)
}

/**
 * One open workbook on screen: the engine document, the scroll and zoom, the cell editor and the
 * keyboard. Every change bumps [revision], which redraws the grid and the toolbars.
 */
private const val TILE_R = 64
private const val TILE_C = 16

class SheetState(doc: KhitKrubDocument, val host: SheetHost, zoom: Float, var readOnly: Boolean, var gridlines: Boolean) {
    var doc: KhitKrubDocument = doc
        private set
    var revision by mutableIntStateOf(0)
        private set
    var info: DocInfo = doc.info(); private set
    var selection: SelectionInfo = doc.selection(); private set
    var format: FormatState = doc.formatState(); private set

    var zoom by mutableStateOf(zoom.coerceIn(0.4f, 3f)); private set
    var scrollX by mutableStateOf(0f)
    var scrollY by mutableStateOf(0f)

    // Geometry: left edge of every column / top of every row in sheet units, prefix sums.
    private var colX = FloatArray(1)
    private var rowY = FloatArray(1)
    private var colW = FloatArray(0)
    private var rowH = FloatArray(0)
    val usedRows get() = info.maxRow.toInt()
    val usedCols get() = info.maxCol.toInt()
    private var extraRows = 0
    private var extraCols = 0

    // Cell editor.
    var editing by mutableStateOf(false); private set
    var editInFormulaBar by mutableStateOf(false); private set
    var editValue by mutableStateOf(TextFieldValue("")); 
    var editSession by mutableIntStateOf(0); private set

    var ensureVisible: (Int, Int) -> Unit = { _, _ -> }
    var findRequest: () -> Unit = {}

    private val cache = HashMap<String, List<CellView>>()
    private var objectsCache: List<uniffi.khitkrub_ffi.SheetObject>? = null
    private val chartCache = HashMap<UInt, List<uniffi.khitkrub_ffi.DrawOp>>()
    private val imageCache = HashMap<String, androidx.compose.ui.graphics.ImageBitmap?>()

    /** Charts and pictures on the active sheet. */
    fun objects(): List<uniffi.khitkrub_ffi.SheetObject> = objectsCache ?: doc.objects().also { objectsCache = it }
    fun chartOps(i: UInt): List<uniffi.khitkrub_ffi.DrawOp> = chartCache.getOrPut(i) { doc.chartOps(i) }
    fun image(i: UInt): androidx.compose.ui.graphics.ImageBitmap? = imageCache.getOrPut("${info.activeSheet}:$i") {
        val b = doc.imageBytes(i)
        runCatching<androidx.compose.ui.graphics.ImageBitmap?> { android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }.getOrNull()
    }

    init { rebuildGeometry() }

    fun replace(d: KhitKrubDocument) {
        doc = d; scrollX = 0f; scrollY = 0f; editing = false; refresh()
    }

    /** After any engine change: re-read the document's state and redraw. */
    fun refresh() {
        info = doc.info()
        selection = doc.selection()
        format = doc.formatState()
        cache.clear()
        objectsCache = null
        chartCache.clear()
        imageCache.clear()
        rebuildGeometry()
        revision++
    }

    private fun rebuildGeometry() {
        val rows = min(1_048_576, max(usedRows + 200, 300) + extraRows)
        val cols = min(16_384, max(usedCols + 26, 40) + extraCols)
        colW = doc.colWidths(0u, (cols - 1).toUInt()).toFloatArray()
        rowH = doc.rowHeights(0u, (rows - 1).toUInt()).toFloatArray()
        colX = FloatArray(cols + 1).also { a -> for (i in 0 until cols) a[i + 1] = a[i] + colW[i] }
        rowY = FloatArray(rows + 1).also { a -> for (i in 0 until rows) a[i + 1] = a[i] + rowH[i] }
    }

    // Row and column sizes ---------------------------------------------------------------------

    fun colWidth(c: Int): Float = if (c < colW.size) colW[c] else 64f
    fun rowHeight(r: Int): Float = if (r < rowH.size) rowH[r] else 20f

    /** While dragging a header edge: the new size shows at once, before it is applied. */
    fun previewColWidth(c: Int, w: Float) {
        if (c >= colW.size) return
        colW[c] = w.coerceIn(2f, 2000f)
        for (i in c until colW.size) colX[i + 1] = colX[i] + colW[i]
        revision++
    }

    fun previewRowHeight(r: Int, h: Float) {
        if (r >= rowH.size) return
        rowH[r] = h.coerceIn(2f, 1000f)
        for (i in r until rowH.size) rowY[i + 1] = rowY[i] + rowH[i]
        revision++
    }

    /** The columns a size applies to: the selected whole columns when `c` is one of them, else `c`. */
    private fun colsFor(c: Int): String {
        val whole = selection.startRow.toInt() == 0 && selection.endRow.toInt() >= max(usedRows, 99)
        val (a, b) = if (whole && c in selection.startCol.toInt()..selection.endCol.toInt()) selection.startCol.toInt() to selection.endCol.toInt() else c to c
        return uniffi.khitkrub_ffi.columnName(a.toUInt()) + ":" + uniffi.khitkrub_ffi.columnName(b.toUInt())
    }

    private fun rowsFor(r: Int): String {
        val whole = selection.startCol.toInt() == 0 && selection.endCol.toInt() >= max(usedCols, 25)
        val (a, b) = if (whole && r in selection.startRow.toInt()..selection.endRow.toInt()) selection.startRow.toInt() to selection.endRow.toInt() else r to r
        return "${a + 1}:${b + 1}"
    }

    fun setColWidth(c: Int, w: Float) { run("home.columnWidth", JSONObject().put("cols", colsFor(c)).put("width", w.roundToInt().coerceAtLeast(2))) }
    fun setRowHeight(r: Int, h: Float) { run("home.rowHeight", JSONObject().put("rows", rowsFor(r)).put("height", h.roundToInt().coerceAtLeast(2))) }
    fun autofitCol(c: Int) { run("home.autofitColumnWidth", JSONObject().put("cols", colsFor(c))) }
    fun autofitRow(r: Int) { run("home.autofitRowHeight", JSONObject().put("rows", rowsFor(r))) }

    /** The selection's columns / rows, for the menus. */
    val selCols: String get() = uniffi.khitkrub_ffi.columnName(selection.startCol) + ":" + uniffi.khitkrub_ffi.columnName(selection.endCol)
    val selRows: String get() = "${selection.startRow.toInt() + 1}:${selection.endRow.toInt() + 1}"

    fun colLeft(c: Int): Float = if (c < colX.size) colX[c] else colX.last() + (c - colX.size + 1) * 64f
    fun rowTop(r: Int): Float = if (r < rowY.size) rowY[r] else rowY.last() + (r - rowY.size + 1) * 20f
    fun colAt(x: Float): Int = search(colX, x)
    fun rowAt(y: Float): Int = search(rowY, y)
    private fun search(a: FloatArray, v: Float): Int {
        if (v >= a.last()) return a.size - 1
        var lo = 0; var hi = a.size - 1
        while (lo < hi - 1) { val m = (lo + hi) / 2; if (a[m] <= v) lo = m else hi = m }
        return lo
    }

    /**
     * The cells in a range, read from the engine in tiles of 64 rows × 16 columns that stay cached
     * until the next change: scrolling only reads the tiles coming into view, once.
     */
    fun viewport(r0: Int, c0: Int, r1: Int, c1: Int): List<CellView> {
        val out = ArrayList<CellView>()
        for (tr in (r0 / TILE_R)..(r1 / TILE_R)) for (tc in (c0 / TILE_C)..(c1 / TILE_C)) {
            val tile = cache.getOrPut("$tr:$tc") {
                val a = tr * TILE_R; val b = tc * TILE_C
                doc.viewport(a.toUInt(), b.toUInt(), (a + TILE_R - 1).toUInt(), (b + TILE_C - 1).toUInt())
            }
            for (cv in tile) if (cv.row.toInt() in r0..r1 && cv.col.toInt() in c0..c1) out.add(cv)
        }
        return out
    }

    fun zoomTo(z: Float) { zoom = z.coerceIn(0.4f, 3f) }

    fun scrollBy(dx: Float, dy: Float) {
        scrollX = max(0f, scrollX + dx)
        scrollY = max(0f, scrollY + dy)
        // Grow the sheet as you scroll towards its end.
        var grow = false
        if (scrollY > rowY.last() - 2000f && rowY.size < 1_048_577) { extraRows += 500; grow = true }
        if (scrollX > colX.last() - 1500f && colX.size < 16_385) { extraCols += 20; grow = true }
        if (grow) { rebuildGeometry(); revision++ }
    }

    // Selection ------------------------------------------------------------------------------

    fun isActive(r: Int, c: Int) = selection.activeRow.toInt() == r && selection.activeCol.toInt() == c
    fun isSelected(r: Int, c: Int) = r in selection.startRow.toInt()..selection.endRow.toInt() && c in selection.startCol.toInt()..selection.endCol.toInt()

    private var anchorR = 0
    private var anchorC = 0
    private var endR = 0
    private var endC = 0

    fun selectCell(r: Int, c: Int) { anchorR = r; anchorC = c; endR = r; endC = c; selectRange(r, c, r, c) }

    fun selectRange(r0: Int, c0: Int, r1: Int, c1: Int) {
        runCatching { doc.select(r0.toUInt(), c0.toUInt(), r1.toUInt(), c1.toUInt()) }
        selection = doc.selection(); format = doc.formatState(); revision++
    }

    /** Shift-extension from the anchor; the active cell stays at the anchor. */
    fun extendTo(r: Int, c: Int) {
        endR = r; endC = c
        val a1 = uniffi.khitkrub_ffi.columnName(min(anchorC, c).toUInt()) + (min(anchorR, r) + 1)
        val b1 = uniffi.khitkrub_ffi.columnName(max(anchorC, c).toUInt()) + (max(anchorR, r) + 1)
        val act = uniffi.khitkrub_ffi.columnName(anchorC.toUInt()) + (anchorR + 1)
        runCatching { doc.execute("selection.set", JSONObject().put("range", "$a1:$b1").put("active", act).toString()) }
        selection = doc.selection(); revision++
    }

    fun selectionCorner(headW: Float, headH: Float, unit: Float): IntOffset {
        val x = headW + (colLeft(selection.endCol.toInt() + 1) - scrollX) * unit
        val y = headH + (rowTop(selection.endRow.toInt() + 1) - scrollY) * unit
        return IntOffset(x.toInt(), y.toInt())
    }

    private fun move(dr: Int, dc: Int, extend: Boolean) {
        if (extend) {
            val nr = max(0, endR + dr); val nc = max(0, endC + dc)
            extendTo(nr, nc); ensureVisible(nr, nc)
        } else {
            val r = max(0, selection.activeRow.toInt() + dr); val c = max(0, selection.activeCol.toInt() + dc)
            selectCell(r, c); ensureVisible(r, c)
        }
    }

    // Commands -------------------------------------------------------------------------------

    /** Runs an engine command on the selection and redraws; errors go to the host. */
    fun run(id: String, params: JSONObject = JSONObject()): String? {
        if (readOnly && !id.startsWith("selection.") && !id.startsWith("sheet.activate") && id != "edit.copy") { host.error("โหมดอ่านอย่างเดียว"); return null }
        return try { doc.execute(id, params.toString()).also { refresh() } } catch (e: Exception) { host.error(e.message ?: id); refresh(); null }
    }

    // Editing --------------------------------------------------------------------------------

    /** Starts editing the active cell: with its contents, or replacing them with [typed]. */
    fun beginEdit(typed: String?, inFormulaBar: Boolean = false) {
        if (readOnly) return
        val text = typed ?: doc.editText(selection.activeRow, selection.activeCol)
        editValue = TextFieldValue(text, TextRange(text.length))
        editInFormulaBar = true // the formula bar is the only editor (inFormulaBar kept for callers)
        editing = true
        editSession++
    }

    /** Puts the editor's text in the cell, then moves (Enter: down, Tab: right). */
    fun commitEdit(dr: Int, dc: Int) {
        if (!editing) return
        editing = false
        try { doc.setCell(selection.activeRow, selection.activeCol, editValue.text) } catch (e: Exception) { host.error(e.message ?: "ใส่ค่าไม่ได้") }
        refresh()
        if (dr != 0 || dc != 0) move(dr, dc, false)
    }

    fun cancelEdit() { editing = false; revision++ }

    fun onEditorKey(e: KeyEvent, backToGrid: () -> Unit): Boolean {
        if (e.type != KeyEventType.KeyDown) return false
        return when (e.key) {
            Key.Enter, Key.NumPadEnter -> { commitEdit(if (e.isShiftPressed) -1 else 1, 0); backToGrid(); true }
            Key.Tab -> { commitEdit(0, if (e.isShiftPressed) -1 else 1); backToGrid(); true }
            Key.Escape -> { cancelEdit(); backToGrid(); true }
            Key.Back -> { commitEdit(0, 0); backToGrid(); true }
            else -> false
        }
    }

    /** Keys on the grid itself (a hardware keyboard, or a tablet's keyboard cover). */
    fun onGridKey(e: KeyEvent): Boolean {
        if (e.type != KeyEventType.KeyDown) return false
        val ctrl = e.isCtrlPressed || e.isMetaPressed
        val shift = e.isShiftPressed
        if (ctrl) {
            when (e.key) {
                Key.C -> { host.copy(false); return true }
                Key.X -> { host.copy(true); return true }
                Key.V -> { host.paste(); return true }
                Key.Z -> { run(if (shift) "edit.redo" else "edit.undo"); return true }
                Key.Y -> { run("edit.redo"); return true }
                Key.S -> { if (shift) host.saveAs() else host.save(); return true }
                Key.O -> { host.open(); return true }
                Key.F -> { host.find(); return true }
                Key.A -> { run("edit.selectAll"); return true }
                Key.B -> { run("home.bold"); return true }
                Key.I -> { run("home.italic"); return true }
                Key.U -> { run("home.underline"); return true }
                Key.D -> { run("edit.fillDown"); return true }
                Key.R -> { run("edit.fillRight"); return true }
                Key.MoveHome -> { selectCell(0, 0); ensureVisible(0, 0); return true }
                Key.MoveEnd -> { selectCell(usedRows, usedCols); ensureVisible(usedRows, usedCols); return true }
                Key.Equals, Key.Plus -> { zoomTo(zoom * 1.1f); return true }
                Key.Minus -> { zoomTo(zoom / 1.1f); return true }
                else -> {}
            }
        }
        when (e.key) {
            Key.DirectionUp -> { move(-1, 0, shift); return true }
            Key.DirectionDown -> { move(1, 0, shift); return true }
            Key.DirectionLeft -> { move(0, -1, shift); return true }
            Key.DirectionRight -> { move(0, 1, shift); return true }
            Key.Enter, Key.NumPadEnter -> { move(if (shift) -1 else 1, 0, false); return true }
            Key.Tab -> { move(0, if (shift) -1 else 1, false); return true }
            Key.PageDown -> { move(20, 0, shift); return true }
            Key.PageUp -> { move(-20, 0, shift); return true }
            Key.MoveHome -> { selectCell(selection.activeRow.toInt(), 0); ensureVisible(selection.activeRow.toInt(), 0); return true }
            Key.Delete, Key.Backspace -> { run("edit.clearContents"); return true }
            Key.F2 -> { beginEdit(null); return true }
            else -> {}
        }
        if (ctrl || e.key == Key.Escape) return false
        val cp = e.utf16CodePoint
        if (cp >= 0x20 && !readOnly) {
            beginEdit(String(Character.toChars(cp)))
            return true
        }
        return false
    }
}
