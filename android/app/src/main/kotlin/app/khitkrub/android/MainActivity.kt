package app.khitkrub.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.core.content.FileProvider
import app.khitkrub.android.ui.FileAction
import app.khitkrub.android.ui.Gold
import app.khitkrub.android.ui.HomeScreen
import app.khitkrub.android.ui.SheetHost
import app.khitkrub.android.ui.SheetScreen
import app.khitkrub.android.ui.SheetState
import app.khitkrub.android.ui.Teal
import uniffi.khitkrub_ffi.KhitKrubDocument
import uniffi.khitkrub_ffi.KhitKrubException
import java.io.File

private const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

class MainActivity : ComponentActivity(), SheetHost {
    private lateinit var storage: DocumentStorage
    private var sheet by mutableStateOf<SheetState?>(null)
    private var fileUri by mutableStateOf<Uri?>(null)
    private var fileName by mutableStateOf("สมุดงาน1.xlsx")
    private var recent by mutableStateOf(emptyList<RecentFile>())
    private var draftTitle by mutableStateOf<String?>(null)
    private var passwordFor by mutableStateOf<Uri?>(null)

    private val openLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { storage.keepAccess(it); openUri(it, null) } }
    private val saveAsLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument(XLSX)) { uri ->
        uri ?: return@registerForActivityResult
        storage.keepAccess(uri)
        fileUri = uri
        fileName = storage.displayName(uri).let { if (it.contains('.')) it else "$it.xlsx" }
        save()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        storage = DocumentStorage(this)
        System.setProperty("jna.nosys", "true")
        refreshHome()
        handleIntent(intent)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Teal, secondary = Gold)) {
                val s = sheet
                if (s == null) {
                    HomeScreen(
                        recent = recent,
                        draftTitle = draftTitle,
                        onNew = { show(KhitKrubDocument.newBlank(), null, "สมุดงาน1.xlsx") },
                        onSample = { id -> runCatching { KhitKrubDocument.newSample(id) }.onSuccess { show(it, null, "ตัวอย่าง.xlsx") }.onFailure { error(it.message ?: "") } },
                        onOpen = ::open,
                        onRecent = { f -> openUri(Uri.parse(f.uri), null) },
                        onForget = { f -> storage.forget(f.uri); refreshHome() },
                        onDraft = ::restoreDraft,
                    )
                } else {
                    BackHandler { close() }
                    SheetScreen(
                        s,
                        onFile = { a ->
                            when (a) {
                                FileAction.Save -> save()
                                FileAction.SaveAs -> saveAs()
                                FileAction.ExportPdf -> export("pdf", "application/pdf")
                                FileAction.ExportCsv -> export("csv", "text/csv")
                                FileAction.Share -> share()
                                FileAction.Close -> close()
                            }
                        },
                        onToggleReadOnly = { s.readOnly = !s.readOnly; storage.readOnly = s.readOnly; s.refresh() },
                        onToggleGridlines = { s.gridlines = !s.gridlines; storage.gridlines = s.gridlines; s.refresh() },
                    )
                }
                passwordFor?.let { uri -> PasswordDialog({ passwordFor = null }) { pw -> passwordFor = null; openUri(uri, pw) } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** A spreadsheet opened from Files, a mail or a chat app. */
    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) intent.data?.let { openUri(it, null) }
    }

    private fun refreshHome() {
        recent = storage.recent()
        draftTitle = storage.draft()?.second
    }

    private fun show(doc: KhitKrubDocument, uri: Uri?, name: String) {
        fileUri = uri
        fileName = name
        val s = sheet
        if (s == null) sheet = SheetState(doc, this, storage.zoom, storage.readOnly, storage.gridlines) else s.replace(doc)
    }

    private fun openUri(uri: Uri, password: String?) {
        try {
            val name = storage.displayName(uri)
            val doc = KhitKrubDocument.open(name, storage.read(uri), password)
            storage.remember(uri, name)
            show(doc, uri, name)
        } catch (e: KhitKrubException.PasswordRequired) {
            passwordFor = uri
        } catch (e: SecurityException) {
            error("ไม่มีสิทธิ์เข้าถึงไฟล์นี้แล้ว กรุณาเปิดใหม่จากปุ่มเปิดไฟล์")
        } catch (e: Exception) {
            error("เปิดไฟล์ไม่ได้: ${e.message}")
        }
    }

    private fun restoreDraft() {
        val (bytes, title, uri) = storage.draft() ?: return
        runCatching { KhitKrubDocument.open("draft.xlsx", bytes, null) }
            .onSuccess { show(it, uri?.let(Uri::parse), title) }
            .onFailure { error("กู้คืนไม่ได้: ${it.message}"); storage.clearDraft(); refreshHome() }
    }

    private fun close() {
        sheet?.let { s -> s.zoom.let { storage.zoom = it }; if (s.info.dirty) keepDraft(s) else storage.clearDraft() }
        sheet = null
        refreshHome()
    }

    override fun onStop() {
        super.onStop()
        sheet?.let { s -> if (s.info.dirty) keepDraft(s) }
    }

    private fun keepDraft(s: SheetState) {
        runCatching { storage.saveDraft(s.doc.save("draft.xlsx", false), fileName, fileUri?.toString()) }
    }

    // SheetHost ------------------------------------------------------------------------------

    private val clipboard get() = getSystemService(ClipboardManager::class.java)

    override fun copy(cut: Boolean) {
        val s = sheet ?: return
        try {
            val text = s.doc.copy(cut && !s.readOnly)
            clipboard.setPrimaryClip(ClipData.newPlainText("KhitKrub", text))
            s.refresh()
        } catch (e: Exception) { error(e.message ?: "คัดลอกไม่ได้") }
    }

    override fun paste() {
        val s = sheet ?: return
        if (s.readOnly) return error("โหมดอ่านอย่างเดียว")
        val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        try { s.doc.paste(text) } catch (e: Exception) { error(e.message ?: "วางไม่ได้") }
        s.refresh()
    }

    override fun save() {
        val s = sheet ?: return
        val uri = fileUri
        val xlsx = fileName.endsWith(".xlsx", true) || fileName.endsWith(".xlsm", true)
        if (uri == null || !xlsx || !(storage.canWrite(uri) || uri.scheme == "file")) return saveAs()
        try {
            storage.write(uri, s.doc.save(fileName, true))
            storage.remember(uri, fileName)
            storage.clearDraft()
            s.refresh()
            Toast.makeText(this, "บันทึกแล้ว", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            error("บันทึกไม่ได้: ${e.message}")
        }
    }

    override fun saveAs() {
        val base = fileName.substringBeforeLast('.')
        saveAsLauncher.launch("$base.xlsx")
    }

    override fun open() {
        openLauncher.launch(arrayOf(XLSX, "application/vnd.ms-excel", "application/vnd.ms-excel.sheet.macroEnabled.12", "application/vnd.ms-excel.sheet.binary.macroEnabled.12", "application/vnd.oasis.opendocument.spreadsheet", "text/csv", "text/comma-separated-values", "text/tab-separated-values", "text/plain"))
    }

    override fun find() { sheet?.findRequest?.invoke() }

    override fun error(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun export(ext: String, mime: String) {
        val s = sheet ?: return
        val name = fileName.substringBeforeLast('.') + "." + ext
        try {
            storage.saveToDownloads(name, mime, s.doc.save(name, false))
            Toast.makeText(this, "บันทึก $name ไว้ใน Downloads/KhitKrub แล้ว", Toast.LENGTH_LONG).show()
        } catch (e: Exception) { error("ส่งออกไม่ได้: ${e.message}") }
    }

    private fun share() {
        val s = sheet ?: return
        try {
            val dir = File(cacheDir, "exports").apply { mkdirs() }
            val name = fileName.substringBeforeLast('.') + ".xlsx"
            val f = File(dir, name).apply { writeBytes(s.doc.save(name, false)) }
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(XLSX).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "แชร์ไฟล์"))
        } catch (e: Exception) { error("แชร์ไม่ได้: ${e.message}") }
    }
}

@androidx.compose.runtime.Composable
private fun PasswordDialog(onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var pw by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ไฟล์นี้มีรหัสผ่าน") },
        text = { OutlinedTextField(pw, { pw = it }, label = { Text("รหัสผ่าน") }, singleLine = true, visualTransformation = PasswordVisualTransformation()) },
        confirmButton = { TextButton(onClick = { onOk(pw) }) { Text("เปิด") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } },
    )
}
