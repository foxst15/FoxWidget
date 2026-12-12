package com.foxwidget.app

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.foxwidget.app.data.PrefsManager
import com.foxwidget.app.ui.GlassFlipView
import com.foxwidget.app.util.I18n

/**
 * Đồng hồ lật kính lỏng toàn màn hình (đồng hồ để bàn / đầu giường), cùng phong cách với widget.
 * Chạm: ẩn/hiện hàng thông tin · Nhấn giữ: đổi giao diện thẻ (tối / sáng / tím) · Back: thoát.
 */
class FlipClockActivity : AppCompatActivity() {

    private lateinit var clock: GlassFlipView
    private lateinit var prefs: PrefsManager
    private val handler = Handler(Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            clock.tick()
            // căn nhịp theo từng giây để thẻ lật đúng lúc đổi phút
            val delay = 1000L - (System.currentTimeMillis() % 1000L) + 5L
            handler.postDelayed(this, delay)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PrefsManager(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        clock = GlassFlipView(this)
        root.addView(
            clock,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        val hint = TextView(this).apply {
            setTextColor(Color.parseColor("#80FFFFFF"))
            textSize = 12f
            gravity = Gravity.CENTER
            text = I18n.tr("Chạm: ẩn/hiện thông tin · Nhấn giữ: đổi giao diện · Back: thoát")
            setPadding(dp(16), dp(24), dp(16), 0)
        }
        root.addView(
            hint,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP)
        )
        hint.animate().alpha(0f).setStartDelay(4000).setDuration(800).start()

        root.setOnClickListener { clock.showInfo = !clock.showInfo }
        root.setOnLongClickListener {
            clock.cycleTheme()
            prefs.flipTheme = clock.theme
            true
        }
        setContentView(root)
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
