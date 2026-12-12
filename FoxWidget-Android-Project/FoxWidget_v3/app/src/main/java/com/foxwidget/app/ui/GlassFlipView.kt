package com.foxwidget.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import com.foxwidget.app.data.PrefsManager
import com.foxwidget.app.util.FlipInfo
import com.foxwidget.app.util.FlipInfoBuilder
import com.foxwidget.app.util.FlipLayoutCalc
import com.foxwidget.app.util.GlassFlipPainter
import java.util.Calendar
import java.util.Locale
import kotlin.math.min

/**
 * Đồng hồ lật kính lỏng toàn màn hình: cùng phong cách với widget, nhưng có hoạt ảnh lật thật khi đổi phút / giờ.
 * Màn hình dọc: hai thẻ xếp chồng; màn hình ngang: hai thẻ cạnh nhau (giống widget).
 */
class GlassFlipView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private class Flipper {
        var shown = ""
        var target = ""
        var startMs = 0L
        var animating = false
    }

    private val prefs = PrefsManager(context)
    private val painter = GlassFlipPainter(prefs.flipTheme, false)
    private val hour = Flipper()
    private val minute = Flipper()
    private var info: FlipInfo? = null
    private var infoAt = 0L
    private var first = true
    private var tag: String? = null

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val panelFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val panelStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val panel = RectF()

    var showInfo = true
        set(value) {
            field = value
            invalidate()
        }

    val theme: Int get() = painter.theme

    fun cycleTheme() {
        painter.theme = (painter.theme + 1) % 3
        invalidate()
    }

    /** Gọi khoảng mỗi giây: cập nhật giờ (số nào đổi sẽ tự lật) và làm mới hàng thông tin mỗi 30 giây. */
    fun tick() {
        val now = Calendar.getInstance()
        val h24 = now.get(Calendar.HOUR_OF_DAY)
        val is24 = prefs.clock24h
        val hh = if (is24) h24 else (if (h24 % 12 == 0) 12 else h24 % 12)
        tag = if (is24) null else (if (h24 < 12) "AM" else "PM")
        update(hour, String.format(Locale.US, "%02d", hh))
        update(minute, String.format(Locale.US, "%02d", now.get(Calendar.MINUTE)))
        first = false

        val t = SystemClock.uptimeMillis()
        if (info == null || t - infoAt > 30_000L) {
            info = FlipInfoBuilder.build(context)
            infoAt = t
        }
        invalidate()
    }

    private fun update(f: Flipper, text: String) {
        if (first) {
            f.shown = text; f.target = text; f.animating = false
        } else if (text != f.target) {
            if (f.animating) f.shown = f.target
            f.target = text
            f.startMs = SystemClock.uptimeMillis()
            f.animating = true
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val d = resources.displayMetrics.density

        // nền tối có ánh tím
        bg.shader = LinearGradient(0f, 0f, w, h, Color.parseColor("#06031A"), Color.parseColor("#170B42"), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, bg)
        bg.shader = RadialGradient(w * 0.85f, h * 0.95f, min(w, h) * 0.9f, Color.argb(120, 91, 63, 224), 0x00000000, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, bg)

        // khung kính
        val stacked = h > w * 1.12f
        val pw: Float
        val ph: Float
        if (stacked) {
            pw = w * 0.92f
            ph = min(h * 0.88f, pw * 1.55f)
        } else {
            val ar = 1.75f
            var hh = h * 0.9f
            var ww = hh * ar
            if (ww > w * 0.94f) {
                ww = w * 0.94f
                hh = ww / ar
            }
            pw = ww
            ph = hh
        }
        panel.set((w - pw) / 2f, (h - ph) / 2f, (w + pw) / 2f, (h + ph) / 2f)
        val radius = min(pw, ph) * 0.11f
        panelFill.shader = LinearGradient(
            panel.left, panel.top, panel.right, panel.bottom,
            Color.argb(235, 24, 10, 64), Color.argb(235, 58, 31, 176), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(panel, radius, radius, panelFill)
        panelStroke.strokeWidth = 1.5f * d
        panelStroke.color = Color.argb(70, 255, 255, 255)
        canvas.drawRoundRect(panel, radius, radius, panelStroke)

        val layout = FlipLayoutCalc.calc(panel, d, stacked, showInfo)
        var anim = false
        anim = drawFlip(canvas, layout.cards[0], hour, tag) or anim
        anim = drawFlip(canvas, layout.cards[1], minute, null) or anim
        layout.info?.let { r -> info?.let { painter.drawInfo(canvas, r, it, d) } }
        if (anim) postInvalidateOnAnimation()
    }

    /** Vẽ một thẻ; trả về true nếu đang trong hoạt ảnh lật. */
    private fun drawFlip(c: Canvas, r: RectF, f: Flipper, tag: String?): Boolean {
        if (f.animating) {
            val p = (SystemClock.uptimeMillis() - f.startMs) / FLIP_MS.toFloat()
            if (p >= 1f) {
                f.shown = f.target
                f.animating = false
            } else {
                val mid = r.centerY()
                // phần cố định: nửa trên của số mới (lộ ra), nửa dưới của số cũ (bị che dần)
                painter.drawHalf(c, r, f.target, true, tag = tag)
                painter.drawHalf(c, r, f.shown, false)
                if (p < 0.5f) {
                    c.save()
                    c.scale(1f, 1f - 2f * p, r.centerX(), mid)
                    painter.drawHalf(c, r, f.shown, true, shade = p * 1.2f, tag = tag)
                    c.restore()
                } else {
                    c.save()
                    c.scale(1f, 2f * p - 1f, r.centerX(), mid)
                    painter.drawHalf(c, r, f.target, false, shade = (1f - p) * 1.2f)
                    c.restore()
                }
                painter.drawBorderAndCrease(c, r)
                return true
            }
        }
        painter.drawCard(c, r, f.shown, tag)
        return false
    }

    companion object {
        private const val FLIP_MS = 520L
    }
}
