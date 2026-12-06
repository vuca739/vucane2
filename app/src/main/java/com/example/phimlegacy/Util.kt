package com.example.phimlegacy

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

object Colors {
    val BG = Color.parseColor("#12141D")
    val SURFACE = Color.parseColor("#1C2030")
    val SURFACE2 = Color.parseColor("#262B3D")
    val ACCENT = Color.parseColor("#9FE3D8")
    val TEXT = Color.WHITE
    val SUB = Color.parseColor("#9AA0B4")
}

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun roundRect(color: Int, radiusPx: Float, strokeColor: Int = 0, strokePx: Int = 0): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(color)
    g.cornerRadius = radiusPx
    if (strokePx > 0) g.setStroke(strokePx, strokeColor)
    return g
}

fun Context.label(text: String, sp: Float = 14f, color: Int = Colors.TEXT, bold: Boolean = false): TextView {
    val t = TextView(this)
    t.text = text
    t.textSize = sp
    t.setTextColor(color)
    if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
    return t
}

fun Context.iconButton(resId: Int, tint: Int, sizeDp: Int = 40): ImageButton {
    val b = ImageButton(this)
    b.setImageResource(resId)
    b.setColorFilter(tint)
    b.background = null
    b.scaleType = ImageView.ScaleType.CENTER_INSIDE
    b.setPadding(dp(8), dp(8), dp(8), dp(8))
    b.layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    return b
}

/** Thanh tiêu đề có nút quay lại (‹) */
fun Context.topBar(title: String, onBack: () -> Unit): LinearLayout {
    val bar = LinearLayout(this)
    bar.orientation = LinearLayout.HORIZONTAL
    bar.gravity = Gravity.CENTER_VERTICAL
    bar.setBackgroundColor(Colors.BG)
    bar.setPadding(dp(4), dp(4), dp(12), dp(4))
    val back = label("‹", 28f, Colors.ACCENT)
    back.gravity = Gravity.CENTER
    back.setOnClickListener { onBack() }
    bar.addView(back, LinearLayout.LayoutParams(dp(44), dp(44)))
    val t = label(title, 17f, Colors.TEXT, true)
    t.maxLines = 1
    t.ellipsize = android.text.TextUtils.TruncateAt.END
    bar.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
    return bar
}

fun hideKeyboard(v: View) {
    val imm = v.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    imm.hideSoftInputFromWindow(v.windowToken, 0)
}

fun showKeyboard(v: View) {
    val imm = v.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT)
}

/** Đọc chuỗi từ JSON, null -> "" (org.json trả "null" cho JSON null) */
fun JSONObject.str(key: String): String {
    if (!has(key) || isNull(key)) return ""
    return opt(key)?.toString() ?: ""
}

abstract class TabPage(ctx: Context) : FrameLayout(ctx) {
    open fun onShow() {}
}
