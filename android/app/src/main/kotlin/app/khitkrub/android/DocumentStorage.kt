package app.khitkrub.android

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A file the start screen lists: where it is and what it is called. */
data class RecentFile(val uri: String, val name: String, val openedAt: Long)

/**
 * Files through Android's Storage Access Framework (open, save back to the same file, save as),
 * the recent-files list and the settings in SharedPreferences, and the unsaved draft kept in the
 * app's own storage so a workbook survives the app being closed.
 */
class DocumentStorage(private val context: Context) {
    private val prefs = context.getSharedPreferences("khitkrub", Context.MODE_PRIVATE)
    private val resolver: ContentResolver get() = context.contentResolver

    fun displayName(uri: Uri): String {
        if (uri.scheme == "file") return uri.lastPathSegment ?: "workbook.xlsx"
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (i >= 0) c.getString(i)?.let { return it }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "workbook.xlsx"
    }

    fun read(uri: Uri): ByteArray =
        resolver.openInputStream(uri)?.use { it.readBytes() } ?: error("เปิดไฟล์ไม่ได้")

    /** Writes over the file ("wt" truncates, so a shorter workbook leaves no old bytes behind). */
    fun write(uri: Uri, bytes: ByteArray) {
        resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: error("บันทึกไฟล์ไม่ได้")
    }

    /** Keeps access to a picked file after a restart, when the provider allows it. */
    fun keepAccess(uri: Uri) {
        runCatching {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }.recoverCatching {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun canWrite(uri: Uri): Boolean =
        resolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }

    /** Saves a copy to Downloads/KhitKrub (PDF and CSV exports), visible to other apps at once. */
    fun saveToDownloads(name: String, mime: String, bytes: ByteArray): Uri {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/KhitKrub")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("บันทึกลง Downloads ไม่ได้")
        resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        values.put(MediaStore.MediaColumns.SIZE, bytes.size.toLong())
        resolver.update(uri, values, null, null)
        return uri
    }

    // Recent files ----------------------------------------------------------------------------

    fun recent(): List<RecentFile> {
        val raw = prefs.getString("recent", "[]") ?: "[]"
        return runCatching {
            val a = JSONArray(raw)
            (0 until a.length()).map { a.getJSONObject(it) }.map { RecentFile(it.getString("uri"), it.getString("name"), it.optLong("at")) }
        }.getOrDefault(emptyList())
    }

    fun remember(uri: Uri, name: String) {
        val list = listOf(RecentFile(uri.toString(), name, System.currentTimeMillis())) + recent().filter { it.uri != uri.toString() }
        val a = JSONArray()
        list.take(20).forEach { a.put(JSONObject().put("uri", it.uri).put("name", it.name).put("at", it.openedAt)) }
        prefs.edit().putString("recent", a.toString()).apply()
    }

    fun forget(uri: String) {
        val a = JSONArray()
        recent().filter { it.uri != uri }.forEach { a.put(JSONObject().put("uri", it.uri).put("name", it.name).put("at", it.openedAt)) }
        prefs.edit().putString("recent", a.toString()).apply()
    }

    // Settings --------------------------------------------------------------------------------

    var zoom: Float
        get() = prefs.getFloat("zoom", 1f)
        set(v) = prefs.edit().putFloat("zoom", v).apply()

    var readOnly: Boolean
        get() = prefs.getBoolean("readOnly", false)
        set(v) = prefs.edit().putBoolean("readOnly", v).apply()

    var gridlines: Boolean
        get() = prefs.getBoolean("gridlines", true)
        set(v) = prefs.edit().putBoolean("gridlines", v).apply()

    // Draft -----------------------------------------------------------------------------------

    private val draftFile get() = File(context.filesDir, "draft/draft.xlsx")
    private val draftMeta get() = File(context.filesDir, "draft/draft.json")

    fun saveDraft(bytes: ByteArray, title: String, uri: String?) {
        draftFile.parentFile?.mkdirs()
        draftFile.writeBytes(bytes)
        draftMeta.writeText(JSONObject().put("title", title).put("uri", uri ?: "").put("at", System.currentTimeMillis()).toString())
    }

    /** The draft left by the last run: (bytes, title, uri or null). */
    fun draft(): Triple<ByteArray, String, String?>? {
        if (!draftFile.exists() || !draftMeta.exists()) return null
        return runCatching {
            val m = JSONObject(draftMeta.readText())
            Triple(draftFile.readBytes(), m.optString("title", "สมุดงาน.xlsx"), m.optString("uri").ifEmpty { null })
        }.getOrNull()
    }

    fun clearDraft() {
        draftFile.delete()
        draftMeta.delete()
    }
}
