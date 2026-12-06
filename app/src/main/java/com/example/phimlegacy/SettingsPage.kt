package com.example.phimlegacy

import android.content.Context
import android.content.res.ColorStateList
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.SwitchCompat

/**
 * Một mục nhập link:  [Tiêu đề]                 ⚙ (sửa)  ✓ (cập nhật)
 * - Mặc định ô nhập bị khoá. Bấm ⚙ để mở khoá chỉnh sửa (bấm lần nữa để huỷ).
 * - Bấm ✓ để lưu lại, ô nhập khoá trở lại.
 */
class LinkSection(
    ctx: Context,
    title: String,
    hint: String,
    footer: String,
    private val read: () -> String,
    private val write: (String) -> Unit
) : LinearLayout(ctx) {

    private val field = EditText(ctx)
    private val gear: ImageButton = ctx.iconButton(R.drawable.ic_gear, Colors.SUB, 38)
    private val save: ImageButton = ctx.iconButton(R.drawable.ic_check, Colors.ACCENT, 38)
    private var editing = false
    var onSaved: (() -> Unit)? = null

    init {
        orientation = LinearLayout.VERTICAL

        val head = LinearLayout(ctx)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(ctx.label(title, 13f, Colors.SUB, true), LinearLayout.LayoutParams(0, WRAP, 1f))
        gear.contentDescription = "Sửa"
        save.contentDescription = "Cập nhật"
        head.addView(gear)
        head.addView(save)
        addView(head, LinearLayout.LayoutParams(MATCH, WRAP))

        field.setText(read())
        field.hint = hint
        field.setHintTextColor(Colors.SUB)
        field.setTextColor(Colors.TEXT)
        field.textSize = 15f
        field.setSingleLine(true)
        field.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        field.setPadding(ctx.dp(14), ctx.dp(12), ctx.dp(14), ctx.dp(12))
        val fl = LinearLayout.LayoutParams(MATCH, WRAP)
        fl.topMargin = ctx.dp(4)
        addView(field, fl)

        val foot = ctx.label(footer, 12f, Colors.SUB)
        foot.setPadding(ctx.dp(4), ctx.dp(6), ctx.dp(4), 0)
        addView(foot, LinearLayout.LayoutParams(MATCH, WRAP))

        gear.setOnClickListener {
            if (!editing) {
                setEditing(true)
            } else {
                field.setText(read())
                setEditing(false)
            }
        }
        save.setOnClickListener { commit() }
        setEditing(false)
    }

    private fun setEditing(on: Boolean) {
        editing = on
        field.isFocusable = on
        field.isFocusableInTouchMode = on
        field.isCursorVisible = on
        field.isLongClickable = on
        field.alpha = if (on) 1f else 0.6f
        field.background = if (on) roundRect(Colors.SURFACE, context.dp(10).toFloat(), Colors.ACCENT, context.dp(1))
        else roundRect(Colors.SURFACE, context.dp(10).toFloat())
        gear.setColorFilter(if (on) Colors.ACCENT else Colors.SUB)
        save.isEnabled = on
        save.alpha = if (on) 1f else 0.3f
        if (on) {
            field.requestFocus()
            field.setSelection(field.text.length)
            showKeyboard(field)
        } else {
            field.clearFocus()
            hideKeyboard(field)
        }
    }

    fun refresh() {
        if (!editing) field.setText(read())
    }

    private fun commit() {
        if (!editing) return
        val v = field.text.toString().trim()
        if (v.isNotEmpty() && !(v.startsWith("http://") || v.startsWith("https://"))) {
            Toast.makeText(context, "URL không hợp lệ", Toast.LENGTH_SHORT).show()
            return
        }
        write(v)
        field.setText(read())
        setEditing(false)
        Toast.makeText(context, "Đã cập nhật", Toast.LENGTH_SHORT).show()
        onSaved?.invoke()
    }
}

class SettingsPage(ctx: Context) : TabPage(ctx) {
    private val apiSection: LinkSection
    private val m3uSection: LinkSection

    init {
        setBackgroundColor(Colors.BG)
        val scroll = ScrollView(ctx)
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(ctx.dp(16), ctx.dp(16), ctx.dp(16), ctx.dp(32))
        scroll.addView(col, MATCH, WRAP)
        addView(scroll, MATCH, MATCH)

        col.addView(ctx.label("Cài đặt", 26f, Colors.TEXT, true))

        apiSection = LinkSection(
            ctx, "Nguồn phim (API)", Settings.DEFAULT_API,
            "Địa chỉ gốc của API, mặc định " + Settings.DEFAULT_API + ". Đổi ở đây nếu nguồn đổi tên miền.",
            { Settings.apiBase }, { Settings.apiBase = it }
        )
        m3uSection = LinkSection(
            ctx, "Truyền hình (link M3U)", Settings.DEFAULT_M3U,
            "Mặc định: " + Settings.DEFAULT_M3U + "\nDán link M3U/M3U8 khác để đổi (để trống = dùng mặc định). Kéo xuống ở tab Truyền hình để tải lại.",
            { Settings.m3uUrl }, { Settings.m3uUrl = it }
        )
        col.addView(spaced(ctx, apiSection, 22))
        col.addView(spaced(ctx, m3uSection, 22))

        // Hình ảnh
        val img = LinearLayout(ctx)
        img.orientation = LinearLayout.VERTICAL
        img.addView(ctx.label("Hình ảnh", 13f, Colors.SUB, true))
        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.background = roundRect(Colors.SURFACE, ctx.dp(10).toFloat())
        row.setPadding(ctx.dp(14), ctx.dp(8), ctx.dp(10), ctx.dp(8))
        row.addView(ctx.label("Đổi ảnh sang JPG (wsrv.nl)", 15f, Colors.TEXT), LinearLayout.LayoutParams(0, WRAP, 1f))
        val sw = SwitchCompat(ctx)
        sw.isChecked = Settings.jpgProxy
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        sw.thumbTintList = ColorStateList(states, intArrayOf(Colors.ACCENT, Colors.SUB))
        sw.trackTintList = ColorStateList(states, intArrayOf(0x669FE3D8, 0x33FFFFFF))
        sw.setOnCheckedChangeListener { _, checked -> Settings.jpgProxy = checked }
        row.addView(sw)
        val rl = LinearLayout.LayoutParams(MATCH, WRAP)
        rl.topMargin = ctx.dp(4)
        img.addView(row, rl)
        val foot = ctx.label(
            "Mặc định tắt vì nguồn trả ảnh PNG. Nếu poster không hiện được, bật mục này để đổi ảnh sang JPG qua dịch vụ wsrv.nl.",
            12f, Colors.SUB
        )
        foot.setPadding(ctx.dp(4), ctx.dp(6), ctx.dp(4), 0)
        img.addView(foot)
        col.addView(spaced(ctx, img, 22))

        // Dữ liệu cá nhân: nhập/xuất log
        val data = LinearLayout(ctx)
        data.orientation = LinearLayout.VERTICAL
        data.addView(ctx.label("Dữ liệu cá nhân", 13f, Colors.SUB, true))
        val btns = LinearLayout(ctx)
        btns.orientation = LinearLayout.HORIZONTAL
        fun btn(text: String, filled: Boolean, onClick: () -> Unit): TextView {
            val t = ctx.label(text, 14f, if (filled) Colors.BG else Colors.TEXT, true)
            t.gravity = Gravity.CENTER
            t.setPadding(0, ctx.dp(12), 0, ctx.dp(12))
            t.background = if (filled) roundRect(Colors.ACCENT, ctx.dp(10).toFloat())
            else roundRect(Colors.SURFACE2, ctx.dp(10).toFloat())
            t.setOnClickListener { onClick() }
            return t
        }
        val l1 = LinearLayout.LayoutParams(0, WRAP, 1f)
        l1.rightMargin = ctx.dp(6)
        val l2 = LinearLayout.LayoutParams(0, WRAP, 1f)
        l2.leftMargin = ctx.dp(6)
        btns.addView(btn("Xuất log", true) { (ctx as? MainActivity)?.exportLog() }, l1)
        btns.addView(btn("Nhập log", false) { (ctx as? MainActivity)?.importLog() }, l2)
        val bl = LinearLayout.LayoutParams(MATCH, WRAP)
        bl.topMargin = ctx.dp(6)
        data.addView(btns, bl)
        val bl2 = LinearLayout.LayoutParams(MATCH, WRAP)
        bl2.topMargin = ctx.dp(8)
        data.addView(btn("Quét bộ nhớ & khôi phục log tự động", false) { (ctx as? MainActivity)?.autoRestoreNow() }, bl2)
        val dfoot = ctx.label(
            "Log gồm danh sách theo dõi, lịch sử đã xem và vị trí đang xem dở của từng tập (file .json). " +
                "Dùng để sao lưu hoặc chuyển sang máy khác; khi nhập có thể chọn gộp hoặc ghi đè.\n" +
                "App tự ghi log vào Download/PhimLegacy mỗi khi thoát; cài lại app sẽ tự quét bộ nhớ trong để nạp lại.",
            12f, Colors.SUB
        )
        dfoot.setPadding(ctx.dp(4), ctx.dp(6), ctx.dp(4), 0)
        data.addView(dfoot)
        col.addView(spaced(ctx, data, 22))
    }

    private fun spaced(ctx: Context, v: View, topDp: Int): View {
        val box = LinearLayout(ctx)
        box.setPadding(0, ctx.dp(topDp), 0, 0)
        box.addView(v, LinearLayout.LayoutParams(MATCH, WRAP))
        return box
    }

    override fun onShow() {
        apiSection.refresh()
        m3uSection.refresh()
    }
}
