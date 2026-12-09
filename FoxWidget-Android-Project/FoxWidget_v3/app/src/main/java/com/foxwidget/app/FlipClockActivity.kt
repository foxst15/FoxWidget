package com.foxwidget.app

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.foxwidget.app.data.PrefsManager
import com.foxwidget.app.ui.FlipClockView
import com.foxwidget.app.util.FlipPainter
import com.foxwidget.app.util.I18n
import com.foxwidget.app.util.VietHolidays
import com.foxwidget.app.util.VietLunarCalendar
import java.util.Calendar

/**
 * Đồng hồ lật toàn màn hình (đồng hồ để bàn / đồng hồ đầu giường).
 * Chạm: bật/tắt giây · Nhấn giữ: đổi giao diện (tối / sáng / tím) · Nút Back: thoát.
 */
class FlipClockActivity : AppCompatActivity() {

    private lateinit var clock: FlipClockView
    private lateinit var dateText: TextView
    private lateinit var hintText: TextView
    private lateinit var prefs: PrefsManager
    private val handler = Handler(Looper.getMainLooper())
    private var flipTheme = FlipPainter.THEME_DARK
    private var lastDay = -1

    private val ticker = object : Runnable {
        override fun run() {
            clock.tick()
            updateDate()
            handler.postDelayed(this, 250L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PrefsManager(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        clock = FlipClockView(this).apply {
            is24h = prefs.clock24h
            showSeconds = false
        }
        root.addView(clock, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        dateText = TextView(this).apply {
            setTextColor(Color.parseColor("#D8DCEA"))
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(dp(16), 0, dp(16), dp(28))
        }
        root.addView(dateText, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ))

        hintText = TextView(this).apply {
            setTextColor(Color.parseColor("#80FFFFFF"))
            textSize = 12f
            gravity = Gravity.CENTER
            text = I18n.tr("Chạm: bật/tắt giây · Nhấn giữ: đổi giao diện · Back: thoát")
            setPadding(dp(16), dp(24), dp(16), 0)
        }
        root.addView(hintText, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP
        ))
        hintText.animate().alpha(0f).setStartDelay(4000).setDuration(800).start()

        root.setOnClickListener {
            clock.showSeconds = !clock.showSeconds
            clock.tick()
        }
        root.setOnLongClickListener {
            flipTheme = (flipTheme + 1) % 3
            clock.setTheme(flipTheme)
            val bg = if (flipTheme == FlipPainter.THEME_LIGHT) Color.parseColor("#E9EBF2") else Color.BLACK
            root.setBackgroundColor(bg)
            dateText.setTextColor(if (flipTheme == FlipPainter.THEME_LIGHT) Color.parseColor("#3A4156") else Color.parseColor("#D8DCEA"))
            true
        }
        setContentView(root)
    }

    private fun updateDate() {
        val now = Calendar.getInstance()
        val d = now.get(Calendar.DAY_OF_YEAR) * 10000 + now.get(Calendar.YEAR)
        if (d == lastDay) return
        lastDay = d
        val parts = mutableListOf(VietLunarCalendar.formatSolarDateFull(now), VietLunarCalendar.formatLunarDateFull(now))
        val hol = VietHolidays.todayLine(now)
        if (hol.isNotEmpty()) parts += hol
        dateText.text = parts.joinToString("  ·  ")
    }

    override fun onResume() {
        super.onResume()
        val c = WindowInsetsControllerCompat(window, window.decorView)
        c.hide(WindowInsetsCompat.Type.systemBars())
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
