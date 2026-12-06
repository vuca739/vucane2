package com.example.phimlegacy

import android.os.Bundle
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
    }

    override fun onResume() {
        super.onResume()
        if (current >= 0) pages[current].onShow()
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
