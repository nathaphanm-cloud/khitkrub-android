package app.khitkrub.android.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatAlignLeft
import androidx.compose.material.icons.filled.FormatAlignRight
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.FormatColorText
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

val Teal = Color(0xFF0F5C5C)
val Gold = Color(0xFFE2B33C)

/** Menu entries that need the activity (files and sharing). */
enum class FileAction { Save, SaveAs, ExportPdf, ExportCsv, Share, Close }

@Composable
fun SheetScreen(state: SheetState, onFile: (FileAction) -> Unit, onToggleReadOnly: () -> Unit, onToggleGridlines: () -> Unit) {
    val gridFocus = remember { FocusRequester() }
    val formulaFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var menu by remember { mutableStateOf(false) }
    var findOpen by remember { mutableStateOf(false) }
    var renameSheet by remember { mutableStateOf<Int?>(null) }
    var sizeDialog by remember { mutableStateOf<String?>(null) }
    @Suppress("UNUSED_VARIABLE") val rev = state.revision

    LaunchedEffect(Unit) { gridFocus.requestFocus() }
    // Every edit (double-tap, the keyboard button, a key typed on the grid) types in the formula bar.
    LaunchedEffect(state.editSession) {
        if (state.editing) { formulaFocus.requestFocus(); keyboard?.show() }
    }
    // Back while typing: keep the entry and close the keyboard, don't leave the workbook.
    androidx.activity.compose.BackHandler(enabled = state.editing) {
        state.commitEdit(0, 0)
        keyboard?.hide()
        gridFocus.requestFocus()
    }

    Column(Modifier.fillMaxSize().background(Color.White).statusBarsPadding().navigationBarsPadding().imePadding()) {
        // Title bar.
        Row(Modifier.fillMaxWidth().background(Teal).padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onFile(FileAction.Close) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "กลับ", tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text(state.info.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (state.readOnly) "อ่านอย่างเดียว" else if (state.info.dirty) "ยังไม่ได้บันทึก" else "บันทึกแล้ว", color = Gold, fontSize = 12.sp)
            }
            IconButton(onClick = { state.run("edit.undo") }, enabled = state.info.canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, "เลิกทำ", tint = if (state.info.canUndo) Color.White else Color.White.copy(alpha = .4f)) }
            IconButton(onClick = { state.run("edit.redo") }, enabled = state.info.canRedo) { Icon(Icons.AutoMirrored.Filled.Redo, "ทำซ้ำ", tint = if (state.info.canRedo) Color.White else Color.White.copy(alpha = .4f)) }
            IconButton(onClick = { onFile(FileAction.Save) }) { Icon(Icons.Filled.Save, "บันทึก", tint = Color.White) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "เพิ่มเติม", tint = Color.White) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    @Composable fun item(t: String, f: () -> Unit) = DropdownMenuItem(text = { Text(t) }, onClick = { menu = false; f() })
                    item("บันทึกเป็น…") { onFile(FileAction.SaveAs) }
                    item("ส่งออก PDF") { onFile(FileAction.ExportPdf) }
                    item("ส่งออก CSV") { onFile(FileAction.ExportCsv) }
                    item("แชร์ไฟล์") { onFile(FileAction.Share) }
                    HorizontalDivider()
                    item("ค้นหา (Ctrl+F)") { findOpen = true }
                    item(if (state.readOnly) "ปิดโหมดอ่านอย่างเดียว" else "เปิดโหมดอ่านอย่างเดียว") { onToggleReadOnly() }
                    item(if (state.gridlines) "ซ่อนเส้นตาราง" else "แสดงเส้นตาราง") { onToggleGridlines() }
                    item("ตรึงแถวบนสุด") { state.run("view.freezeTopRow") }
                    item("ความกว้างคอลัมน์…") { sizeDialog = "col" }
                    item("ความสูงแถว…") { sizeDialog = "row" }
                    item("ปรับความกว้างคอลัมน์อัตโนมัติ") { state.run("home.autofitColumnWidth", JSONObject().put("cols", state.selCols)) }
                    item("ปรับความสูงแถวอัตโนมัติ") { state.run("home.autofitRowHeight", JSONObject().put("rows", state.selRows)) }
                    HorizontalDivider()
                    item("ซูม 100%") { state.zoomTo(1f) }
                }
            }
        }

        if (!state.readOnly) Toolbar(state, gridFocus)

        // Formula bar: the name box and a real text field (Thai IME, voice typing, paste).
        // Typing always happens here (no editor floating over the grid): it grows to a few lines
        // for long text, and the cell below stays visible.
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp, max = 160.dp).border(0.5.dp, if (state.editing) Teal else Color(0xFFD7DEDC)), verticalAlignment = Alignment.CenterVertically) {
            Text(state.selection.name, Modifier.width(76.dp).padding(start = 8.dp), fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            VerticalDivider(Modifier.height(24.dp))
            Icon(Icons.Filled.Functions, null, Modifier.padding(horizontal = 6.dp).size(18.dp), tint = Teal)
            if (state.editing) {
                IconButton(onClick = { state.cancelEdit(); gridFocus.requestFocus() }, Modifier.size(32.dp)) { Icon(Icons.Filled.Close, "ยกเลิก", tint = Color(0xFFB91C1C)) }
                IconButton(onClick = { state.commitEdit(0, 0); gridFocus.requestFocus() }, Modifier.size(32.dp)) { Icon(Icons.Filled.Check, "ตกลง", tint = Teal) }
            }
            val shown = if (state.editing) state.editValue else androidx.compose.ui.text.input.TextFieldValue(state.doc.editText(state.selection.activeRow, state.selection.activeCol))
            BasicTextField(
                value = shown,
                onValueChange = { if (state.editing) state.editValue = it },
                readOnly = state.readOnly,
                singleLine = !state.editing,
                maxLines = if (state.editing) 6 else 1,
                textStyle = TextStyle(fontSize = 16.sp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { state.commitEdit(1, 0); gridFocus.requestFocus() }),
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 8.dp).heightIn(max = 150.dp).focusRequester(formulaFocus)
                    .onFocusChanged { if (it.isFocused && !state.editing && !state.readOnly) state.beginEdit(null, inFormulaBar = true) }
                    .onPreviewKeyEvent { e -> state.onEditorKey(e) { gridFocus.requestFocus() } },
            )
            IconButton(onClick = { if (!state.editing) state.beginEdit(null); keyboard?.show() }, Modifier.size(40.dp)) { Icon(Icons.Filled.Keyboard, "พิมพ์ในเซลล์", tint = Teal) }
        }

        SheetGrid(state, Modifier.weight(1f).fillMaxWidth(), gridFocus) { a ->
            when (a) {
                GridAction.Cut -> state.host.copy(true)
                GridAction.Copy -> state.host.copy(false)
                GridAction.Paste -> state.host.paste()
                GridAction.Clear -> state.run("edit.clearContents")
                GridAction.InsertRow -> state.run("home.insertRows", JSONObject().put("rows", "${state.selection.startRow.toInt() + 1}:${state.selection.endRow.toInt() + 1}"))
                GridAction.DeleteRow -> state.run("home.deleteRows", JSONObject().put("rows", "${state.selection.startRow.toInt() + 1}:${state.selection.endRow.toInt() + 1}"))
                GridAction.InsertCol -> state.run("home.insertColumns", JSONObject().put("cols", colSpan(state)))
                GridAction.DeleteCol -> state.run("home.deleteColumns", JSONObject().put("cols", colSpan(state)))
                GridAction.SortAsc -> state.run("data.sortAscending")
                GridAction.SortDesc -> state.run("data.sortDescending")
                GridAction.ColWidth -> sizeDialog = "col"
                GridAction.RowHeight -> sizeDialog = "row"
                GridAction.AutofitCol -> state.run("home.autofitColumnWidth", JSONObject().put("cols", state.selCols))
                GridAction.AutofitRow -> state.run("home.autofitRowHeight", JSONObject().put("rows", state.selRows))
                GridAction.HideCol -> state.run("home.hideColumns", JSONObject().put("cols", state.selCols))
                GridAction.HideRow -> state.run("home.hideRows", JSONObject().put("rows", state.selRows))
                GridAction.Unhide -> { state.run("home.unhideRows", JSONObject().put("rows", state.selRows)); state.run("home.unhideColumns", JSONObject().put("cols", state.selCols)) }
            }
        }

        // Sheet tabs.
        Row(Modifier.fillMaxWidth().background(Color(0xFFF1F5F4)).horizontalScroll(rememberScrollState()).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            state.info.sheetNames.forEachIndexed { i, name -> SheetTab(name, i == state.info.activeSheet.toInt(), { state.run("sheet.activate", JSONObject().put("sheet", i)); state.scrollX = 0f; state.scrollY = 0f }, { renameSheet = i }) }
            if (!state.readOnly) IconButton(onClick = { state.run("home.insertSheet") }, Modifier.size(36.dp)) { Icon(Icons.Filled.Add, "เพิ่มชีต", tint = Teal) }
        }
    }

    state.findRequest = { findOpen = true }
    if (findOpen) FindDialog(state) { findOpen = false; gridFocus.requestFocus() }
    renameSheet?.let { i -> RenameSheetDialog(state, i) { renameSheet = null } }
    sizeDialog?.let { k -> SizeDialog(state, k == "col") { sizeDialog = null; gridFocus.requestFocus() } }
}

private fun colSpan(s: SheetState): String {
    val a = uniffi.khitkrub_ffi.columnName(s.selection.startCol); val b = uniffi.khitkrub_ffi.columnName(s.selection.endCol)
    return "$a:$b"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SheetTab(name: String, active: Boolean, onClick: () -> Unit, onLong: () -> Unit) {
    Box(
        Modifier.padding(horizontal = 3.dp).clip(RoundedCornerShape(16.dp))
            .background(if (active) Teal else Color.White)
            .border(1.dp, if (active) Teal else Color(0xFFD7DEDC), RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLong)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) { Text(name, color = if (active) Color.White else Color(0xFF1F2937), fontSize = 13.sp) }
}

private val Palette = listOf(
    "none" to Color.Transparent, "#FFFF00" to Color(0xFFFFFF00), "#92D050" to Color(0xFF92D050), "#00B0F0" to Color(0xFF00B0F0),
    "#FFC000" to Color(0xFFFFC000), "#FF0000" to Color(0xFFFF0000), "#C00000" to Color(0xFFC00000), "#7030A0" to Color(0xFF7030A0),
    "#0070C0" to Color(0xFF0070C0), "#00B050" to Color(0xFF00B050), "#D9D9D9" to Color(0xFFD9D9D9), "#000000" to Color(0xFF000000),
)

private val NumberFormats = listOf(
    "ทั่วไป" to JSONObject().put("format", "General"),
    "ตัวเลข 0.00" to JSONObject().put("format", "Number"),
    "สกุลเงิน ฿" to JSONObject().put("code", "#,##0.00 \"฿\""),
    "บัญชี" to JSONObject().put("format", "Accounting"),
    "วันที่สั้น" to JSONObject().put("format", "Short Date"),
    "วันที่แบบยาว (ไทย)" to JSONObject().put("code", "[\$-th-TH]d mmmm bbbb"),
    "เวลา" to JSONObject().put("format", "Time"),
    "เปอร์เซ็นต์" to JSONObject().put("format", "Percentage"),
    "ข้อความ" to JSONObject().put("format", "Text"),
)

@Composable
private fun Toolbar(state: SheetState, gridFocus: FocusRequester) {
    val f = state.format
    var colorMenu by remember { mutableStateOf<String?>(null) }
    var numMenu by remember { mutableStateOf(false) }
    var sizeMenu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().background(Color(0xFFF7FAF9)).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        @Composable fun B(icon: ImageVector, label: String, on: Boolean = false, act: () -> Unit) = IconButton(onClick = { act(); gridFocus.requestFocus() }, Modifier.size(40.dp).padding(2.dp).clip(RoundedCornerShape(8.dp)).background(if (on) Color(0xFFCDE7E3) else Color.Transparent)) { Icon(icon, label, tint = Color(0xFF1F2937)) }
        B(Icons.Filled.ContentCut, "ตัด") { state.host.copy(true) }
        B(Icons.Filled.ContentCopy, "คัดลอก") { state.host.copy(false) }
        B(Icons.Filled.ContentPaste, "วาง") { state.host.paste() }
        VerticalDivider(Modifier.height(24.dp).padding(horizontal = 2.dp))
        Box {
            TextButton(onClick = { sizeMenu = true }) { Text("${f.fontSize.toInt()}", color = Color(0xFF1F2937)) }
            DropdownMenu(sizeMenu, { sizeMenu = false }) { listOf(8, 9, 10, 11, 12, 14, 16, 18, 20, 24, 28, 36).forEach { s -> DropdownMenuItem(text = { Text("$s") }, onClick = { sizeMenu = false; state.run("home.fontSize", JSONObject().put("size", s)) }) } }
        }
        B(Icons.Filled.FormatBold, "ตัวหนา", f.bold) { state.run("home.bold") }
        B(Icons.Filled.FormatItalic, "ตัวเอียง", f.italic) { state.run("home.italic") }
        B(Icons.Filled.FormatUnderlined, "ขีดเส้นใต้", f.underline) { state.run("home.underline") }
        B(Icons.Filled.FormatStrikethrough, "ขีดฆ่า", f.strike) { state.run("home.strikethrough") }
        Box { B(Icons.Filled.FormatColorText, "สีตัวอักษร") { colorMenu = "home.fontColor" }; ColorMenu(colorMenu == "home.fontColor", { colorMenu = null }) { c -> state.run("home.fontColor", JSONObject().put("color", if (c == "none") "auto" else c)) } }
        Box { B(Icons.Filled.FormatColorFill, "สีพื้น") { colorMenu = "home.fillColor" }; ColorMenu(colorMenu == "home.fillColor", { colorMenu = null }) { c -> state.run("home.fillColor", JSONObject().put("color", c)) } }
        VerticalDivider(Modifier.height(24.dp).padding(horizontal = 2.dp))
        B(Icons.Filled.FormatAlignLeft, "ชิดซ้าย", f.align == "l") { state.run("home.alignLeft") }
        B(Icons.Filled.FormatAlignCenter, "กึ่งกลาง", f.align == "c") { state.run("home.alignCenter") }
        B(Icons.Filled.FormatAlignRight, "ชิดขวา", f.align == "r") { state.run("home.alignRight") }
        B(Icons.AutoMirrored.Filled.WrapText, "ตัดข้อความ", f.wrap) { state.run("home.wrapText") }
        B(Icons.Filled.MergeType, "ผสานและจัดกึ่งกลาง") { state.run("home.mergeCenter") }
        VerticalDivider(Modifier.height(24.dp).padding(horizontal = 2.dp))
        Box {
            TextButton(onClick = { numMenu = true }) { Text("รูปแบบตัวเลข", color = Color(0xFF1F2937), fontSize = 13.sp) }
            DropdownMenu(numMenu, { numMenu = false }) { NumberFormats.forEach { (t, p) -> DropdownMenuItem(text = { Text(t) }, onClick = { numMenu = false; state.run("home.numberFormat", JSONObject(p.toString())) }) } }
        }
        B(Icons.Filled.Percent, "เปอร์เซ็นต์") { state.run("home.percent") }
        TextButton(onClick = { state.run("home.comma") }) { Text(",", fontSize = 18.sp, color = Color(0xFF1F2937)) }
        TextButton(onClick = { state.run("home.increaseDecimal") }) { Text(".0→.00", fontSize = 12.sp, color = Color(0xFF1F2937)) }
        TextButton(onClick = { state.run("home.decreaseDecimal") }) { Text(".00→.0", fontSize = 12.sp, color = Color(0xFF1F2937)) }
        B(Icons.Filled.Functions, "ผลรวมอัตโนมัติ") { state.run("formulas.autoSum") }
        B(Icons.Filled.Search, "ค้นหา") { state.host.find() }
    }
}

@Composable
private fun ColorMenu(open: Boolean, onDismiss: () -> Unit, pick: (String) -> Unit) {
    DropdownMenu(open, onDismiss) {
        Palette.chunked(4).forEach { row ->
            Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (code, c) ->
                    Box(Modifier.size(32.dp).clip(CircleShape).background(if (code == "none") Color.White else c).border(1.dp, Color(0xFFCBD5D1), CircleShape).clickable { onDismiss(); pick(code) }, contentAlignment = Alignment.Center) {
                        if (code == "none") Icon(Icons.Filled.Close, "ไม่มีสี", Modifier.size(16.dp), tint = Color(0xFF6B7280))
                    }
                }
            }
        }
    }
}

@Composable
private fun FindDialog(state: SheetState, onClose: () -> Unit) {
    var what by remember { mutableStateOf("") }
    var with by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("ค้นหาและแทนที่") },
        text = {
            Column {
                OutlinedTextField(what, { what = it }, label = { Text("ค้นหา") }, singleLine = true)
                if (!state.readOnly) OutlinedTextField(with, { with = it }, label = { Text("แทนที่ด้วย") }, singleLine = true)
                if (note.isNotEmpty()) Text(note, Modifier.padding(top = 8.dp), color = Teal)
            }
        },
        confirmButton = {
            Row {
                if (!state.readOnly) TextButton(onClick = {
                    val r = state.run("edit.replace", JSONObject().put("what", what).put("with", with).put("all", true).put("within", "sheet"))
                    note = r?.let { runCatching { "แทนที่ ${JSONObject(it).optInt("replaced")} เซลล์" }.getOrNull() } ?: ""
                }) { Text("แทนที่ทั้งหมด") }
                TextButton(onClick = {
                    val r = state.run("edit.find", JSONObject().put("what", what))
                    note = if (r == null) "ไม่พบ" else ""
                    state.ensureVisible(state.selection.activeRow.toInt(), state.selection.activeCol.toInt())
                }) { Text("ค้นหาถัดไป") }
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("ปิด") } },
    )
}

@Composable
private fun RenameSheetDialog(state: SheetState, index: Int, onClose: () -> Unit) {
    var name by remember { mutableStateOf(state.info.sheetNames.getOrElse(index) { "" }) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("ชีต") },
        text = { OutlinedTextField(name, { name = it }, label = { Text("ชื่อชีต") }, singleLine = true, enabled = !state.readOnly) },
        confirmButton = { TextButton(onClick = { state.run("sheet.rename", JSONObject().put("sheet", index).put("name", name)); onClose() }, enabled = !state.readOnly) { Text("เปลี่ยนชื่อ") } },
        dismissButton = {
            Row {
                if (!state.readOnly && state.info.sheetNames.size > 1) TextButton(onClick = { state.run("home.deleteSheet", JSONObject().put("sheet", index)); onClose() }) { Text("ลบชีต", color = Color(0xFFB91C1C)) }
                TextButton(onClick = onClose) { Text("ยกเลิก") }
            }
        },
    )
}

/** Column width / row height in pixels (as Excel's dialogs: 64 × 20 by default), for the selection. */
@Composable
private fun SizeDialog(state: SheetState, column: Boolean, onClose: () -> Unit) {
    val now = if (column) state.colWidth(state.selection.startCol.toInt()) else state.rowHeight(state.selection.startRow.toInt())
    var text by remember { mutableStateOf(now.toInt().toString()) }
    val target = if (column) "คอลัมน์ ${state.selCols}" else "แถว ${state.selRows}"
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (column) "ความกว้างคอลัมน์" else "ความสูงแถว") },
        text = {
            Column {
                Text(target, color = Color(0xFF6B7280), fontSize = 13.sp)
                OutlinedTextField(text, { t -> text = t.filter { it.isDigit() }.take(4) }, label = { Text("พิกเซล") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (if (column) listOf(48, 64, 100, 150, 220) else listOf(20, 28, 40, 60)).forEach { v ->
                        Box(Modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, Color(0xFFD7DEDC), RoundedCornerShape(12.dp)).clickable { text = v.toString() }.padding(horizontal = 10.dp, vertical = 4.dp)) { Text("$v", fontSize = 13.sp) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val v = text.toIntOrNull()
                if (v != null && v > 0) {
                    if (column) state.run("home.columnWidth", JSONObject().put("cols", state.selCols).put("width", v))
                    else state.run("home.rowHeight", JSONObject().put("rows", state.selRows).put("height", v))
                }
                onClose()
            }) { Text("ตกลง") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("ยกเลิก") } },
    )
}
