package com.example.phimlegacy

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import org.json.JSONObject
import java.io.File

/**
 * Tự sao lưu / khôi phục log (yêu thích, lịch sử, tiến trình xem).
 *
 * Android KHÔNG báo cho app biết khi bị gỡ cài đặt, nên không thể "xuất lúc gỡ". Thay vào đó app
 * tự ghi log ra bộ nhớ trong (Download/PhimLegacy/PhimLegacy-log.json) mỗi khi thoát/ẩn app, nên luôn có
 * bản mới nhất còn lại sau khi gỡ. Khi cài lại, app quét bộ nhớ trong tìm file log và gộp vào dữ liệu hiện có.
 */
object AutoBackup {
    private const val NAME = "PhimLegacy-log.json"
    private const val DIR = "PhimLegacy"
    private const val PREFS = "phimlegacy_backup"

    @Volatile private var lastExport = 0L
    private var waitingPermission = false

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Quyền đọc/ghi tự do vào bộ nhớ trong (cần để quét tìm file log sau khi cài lại) */
    fun hasFileAccess(ctx: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= 30) {
            Environment.isExternalStorageManager()
        } else {
            ctx.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
                ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    // ------------------------------------------------------------------ Xuất

    /** Gọi mỗi khi một màn hình của app dừng (ẩn/thoát). Có giãn cách 3 giây, chạy nền. */
    fun exportAsync(ctx: Context) {
        val app = ctx.applicationContext
        // Chưa qua bước khôi phục đầu tiên thì chưa ghi, tránh ghi đè log cũ bằng dữ liệu rỗng
        if (!prefs(app).getBoolean("ready", false)) return
        val now = System.currentTimeMillis()
        if (now - lastExport < 3000) return
        lastExport = now
        Api.background { try { exportNow(app) } catch (e: Exception) { } }
    }

    fun exportNow(ctx: Context): Boolean {
        if (!Settings.hasData()) return false
        val bytes = Settings.exportLog().toByteArray(Charsets.UTF_8)
        if (hasFileAccess(ctx)) {
            val dir = File(Environment.getExternalStorageDirectory(), "Download/$DIR")
            if (!dir.exists() && !dir.mkdirs()) return false
            val tmp = File(dir, "$NAME.tmp")
            tmp.writeBytes(bytes)
            val dst = File(dir, NAME)
            if (dst.exists()) dst.delete()
            return tmp.renameTo(dst)
        }
        if (Build.VERSION.SDK_INT >= 29) return exportMediaStore(ctx, bytes)
        return false
    }

    @androidx.annotation.RequiresApi(29)
    private fun exportMediaStore(ctx: Context, bytes: ByteArray): Boolean {
        val resolver = ctx.contentResolver
        val coll = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        var found: Uri? = null
        resolver.query(
            coll, arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.DISPLAY_NAME}=? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
            arrayOf(NAME, "%$DIR%"), null
        )?.use { c -> if (c.moveToFirst()) found = ContentUris.withAppendedId(coll, c.getLong(0)) }
        val uri = found ?: run {
            val cv = ContentValues()
            cv.put(MediaStore.Downloads.DISPLAY_NAME, NAME)
            cv.put(MediaStore.Downloads.MIME_TYPE, "application/json")
            cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + DIR)
            resolver.insert(coll, cv)
        } ?: return false
        resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: return false
        return true
    }

    // ------------------------------------------------------------------ Quét & nạp

    private class Found(val text: String, val at: Long, val source: String)

    private fun looksLikeLog(head: String) = head.contains("phimlegacy")

    private fun scanFiles(): List<Found> {
        val out = ArrayList<Found>()
        val root = Environment.getExternalStorageDirectory()
        var visited = 0
        fun walk(d: File, depth: Int, maxDepth: Int) {
            if (depth > maxDepth || visited > 4000) return
            val list = d.listFiles() ?: return
            for (f in list) {
                visited++
                if (f.isDirectory) {
                    if (f.name != "Android" && !f.name.startsWith(".")) walk(f, depth + 1, maxDepth)
                } else if (f.name.endsWith(".json", true) && f.length() in 50L..8_000_000L) {
                    try {
                        val head = f.inputStream().use { s -> val b = ByteArray(512); val n = s.read(b); if (n > 0) String(b, 0, n, Charsets.UTF_8) else "" }
                        if (!looksLikeLog(head)) continue
                        val text = f.readText(Charsets.UTF_8)
                        out.add(Found(text, exportedAt(text, f.lastModified()), f.absolutePath))
                    } catch (e: Exception) { }
                }
            }
        }
        // Ưu tiên Download và Documents (sâu hơn), rồi tới thư mục gốc của bộ nhớ trong
        walk(File(root, "Download"), 0, 4)
        walk(File(root, "Documents"), 0, 4)
        walk(root, 0, 1)
        return out.distinctBy { it.source }
    }

    @androidx.annotation.RequiresApi(29)
    private fun scanMediaStore(ctx: Context): List<Found> {
        val out = ArrayList<Found>()
        val coll = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        try {
            ctx.contentResolver.query(
                coll, arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME),
                "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?", arrayOf("%.json"), null
            )?.use { c ->
                var n = 0
                while (c.moveToNext() && n < 200) {
                    n++
                    try {
                        val uri = ContentUris.withAppendedId(coll, c.getLong(0))
                        val text = ctx.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: continue
                        if (!looksLikeLog(text.take(512))) continue
                        out.add(Found(text, exportedAt(text, 0L), "Download/" + c.getString(1)))
                    } catch (e: Exception) { }
                }
            }
        } catch (e: Exception) { }
        return out
    }

    private fun exportedAt(text: String, fallback: Long): Long =
        try { JSONObject(text).optLong("exportedAt", fallback) } catch (e: Exception) { fallback }

    /** Quét tìm mọi file log, nạp (gộp) từ cũ tới mới vào dữ liệu hiện có, rồi đánh dấu đã xong. */
    private fun restore(act: Activity, manual: Boolean) {
        Api.background {
            var files = ArrayList<Found>()
            try { if (hasFileAccess(act)) files.addAll(scanFiles()) } catch (e: Exception) { }
            try { if (Build.VERSION.SDK_INT >= 29) files.addAll(scanMediaStore(act)) } catch (e: Exception) { }
            files = ArrayList(files.sortedBy { it.at })
            var okCount = 0
            var last = ""
            for (f in files) {
                try {
                    // Bỏ qua chính file tự sao lưu nếu dữ liệu hiện tại đã đủ mới? Gộp không gây hại nên luôn nạp.
                    last = Settings.importLog(f.text, false)
                    okCount++
                } catch (e: Exception) { }
            }
            prefs(act).edit().putBoolean("ready", true).apply()
            try { exportNow(act) } catch (e: Exception) { }
            Api.post {
                if (okCount > 0) {
                    Toast.makeText(act, "Đã tìm thấy $okCount file log trong bộ nhớ và gộp vào. $last", Toast.LENGTH_LONG).show()
                } else if (manual) {
                    Toast.makeText(act, "Không tìm thấy file log nào trong bộ nhớ trong", Toast.LENGTH_LONG).show()
                }
                (act as? MainActivity)?.refreshPage()
            }
        }
    }

    // ------------------------------------------------------------------ Luồng khởi động

    /** Gọi ở MainActivity.onCreate */
    fun onLaunch(act: Activity) {
        if (prefs(act).getBoolean("ready", false)) {
            exportAsync(act)
            return
        }
        if (hasFileAccess(act)) restore(act, false) else askPermission(act)
    }

    /** Gọi ở MainActivity.onResume: người dùng vừa quay lại từ màn hình cấp quyền */
    fun onResume(act: Activity) {
        if (!waitingPermission) return
        waitingPermission = false
        restore(act, true)
    }

    /** Nút "Quét & khôi phục log" trong Cài đặt */
    fun manualRestore(act: Activity) {
        if (hasFileAccess(act)) restore(act, true) else askPermission(act)
    }

    private fun askPermission(act: Activity) {
        AlertDialog.Builder(act)
            .setTitle("Tự sao lưu & khôi phục log")
            .setMessage(
                "App sẽ tự lưu log (theo dõi, lịch sử, phút đang xem) vào thư mục Download/PhimLegacy và tự quét bộ nhớ " +
                    "trong để nạp lại khi bạn cài lại app.\n\nCần cấp quyền truy cập bộ nhớ."
            )
            .setPositiveButton("Cho phép") { _, _ ->
                waitingPermission = true
                try {
                    if (Build.VERSION.SDK_INT >= 30) {
                        val i = Intent(
                            android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:" + act.packageName)
                        )
                        act.startActivity(i)
                    } else {
                        act.requestPermissions(
                            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE), 4711
                        )
                    }
                } catch (e: Exception) {
                    waitingPermission = false
                    restore(act, true)
                }
            }
            .setNegativeButton("Để sau") { _, _ -> restore(act, false) }
            .setCancelable(false)
            .show()
    }
}
