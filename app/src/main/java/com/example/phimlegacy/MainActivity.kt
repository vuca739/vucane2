package com.example.phimlegacy

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private lateinit var pages: List<TabPage>
    private lateinit var tabIcons: List<ImageView>
    private lateinit var tabLabels: List<TextView>
    private lateinit var container: FrameLayout
    private var current = -1

    // Xuất log: tạo file JSON do người dùng chọn chỗ lưu
    private val exportLauncher = registerForActivityResult(object : ActivityResultContracts.CreateDocument() {
        override fun createIntent(context: Context, input: String): Intent =
            super.createIntent(context, input).setType("application/json")
    }) { uri -> if (uri != null) writeLog(uri) }

    // Nhập log: chọn file JSON đã xuất trước đó
    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) askImport(uri)
    }

    fun exportLog() {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())
        exportLauncher.launch("phim-legacy-log-$stamp.json")
    }

    fun importLog() {
        importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
    }

    private fun writeLog(uri: Uri) {
        val text = Settings.exportLog()
        Api.background {
            val ok = try {
                contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
            } catch (e: Exception) {
                false
            }
            Api.post {
                Toast.makeText(this, if (ok) "Đã xuất log (yêu thích, lịch sử, tiến trình xem)" else "Không ghi được file", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun askImport(uri: Uri) {
        AlertDialog.Builder(this)
            .setTitle("Nhập log")
            .setMessage("Gộp: giữ dữ liệu hiện có và thêm dữ liệu từ file.\nGhi đè: xoá dữ liệu hiện có rồi thay bằng dữ liệu từ file.")
            .setPositiveButton("Gộp") { _, _ -> readLog(uri, false) }
            .setNeutralButton("Ghi đè") { _, _ -> readLog(uri, true) }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun readLog(uri: Uri, replace: Boolean) {
        Api.background {
            val result = try {
                val text = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: throw IllegalStateException("Không đọc được file")
                Settings.importLog(text, replace)
            } catch (e: Exception) {
                "Nhập thất bại: " + (e.message ?: "file không hợp lệ")
            }
            Api.post {
                Toast.makeText(this, result, Toast.LENGTH_LONG).show()
                if (current >= 0) pages[current].onShow()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Colors.BG)

        container = FrameLayout(this)
        root.addView(container, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setBackgroundColor(Colors.SURFACE)
        root.addView(bar, LinearLayout.LayoutParams(MATCH, dp(58)))

        pages = listOf(HomePage(this), FollowPage(this), TvPage(this), SettingsPage(this))
        val titles = listOf("Phim", "Theo dõi", "Truyền hình", "Cài đặt")
        val icons = listOf(R.drawable.ic_home, R.drawable.ic_star, R.drawable.ic_tv, R.drawable.ic_gear)

        val iv = ArrayList<ImageView>()
        val tv = ArrayList<TextView>()
        for (i in pages.indices) {
            val tab = LinearLayout(this)
            tab.orientation = LinearLayout.VERTICAL
            tab.gravity = Gravity.CENTER
            val icon = ImageView(this)
            icon.setImageResource(icons[i])
            tab.addView(icon, LinearLayout.LayoutParams(dp(24), dp(24)))
            val t = label(titles[i], 11f, Colors.SUB)
            t.gravity = Gravity.CENTER
            tab.addView(t, LinearLayout.LayoutParams(WRAP, WRAP))
            tab.setOnClickListener { select(i) }
            bar.addView(tab, LinearLayout.LayoutParams(0, MATCH, 1f))
            iv.add(icon)
            tv.add(t)
        }
        tabIcons = iv
        tabLabels = tv

        setContentView(root)
        select(0)
        AutoBackup.onLaunch(this)
    }

    fun refreshPage() {
        if (current >= 0) pages[current].onShow()
    }

    fun autoRestoreNow() {
        AutoBackup.manualRestore(this)
    }

    override fun onResume() {
        super.onResume()
        if (current >= 0) pages[current].onShow()
        AutoBackup.onResume(this)
    }

    private fun select(i: Int) {
        if (i != current) {
            container.removeAllViews()
            container.addView(pages[i], MATCH, MATCH)
            current = i
            for (k in pages.indices) {
                val on = k == i
                tabIcons[k].setColorFilter(if (on) Colors.ACCENT else Colors.SUB)
                tabLabels[k].setTextColor(if (on) Colors.ACCENT else Colors.SUB)
            }
        }
        pages[i].onShow()
    }
}
