package com.foxwidget.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import com.foxwidget.app.util.FlipPainter
import java.util.Calendar
import kotlin.math.min

/** Đồng hồ lật có hoạt ảnh lật thật: nửa trên gập xuống, nửa dưới của số mới mở ra. */
class FlipClockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private class Digit {
        var shown = '0'
        var target = '0'
        var startMs = 0L
        var animating = false
    }

    private val digits = Array(6) { Digit() }
    private val painter = FlipPainter(FlipPainter.style(FlipPainter.THEME_DARK))
    private val rect = RectF()

    var showSeconds = false
        set(value) {
            field = value
            requestLayout(); invalidate()
        }
    var is24h = true
    private var firstTick = true

    fun setTheme(theme: Int) {
        painter.style = FlipPainter.style(theme)
        invalidate()
    }

    /** Gọi mỗi giây (hoặc thường xuyên hơn) để cập nhật giờ; số nào đổi sẽ tự lật. */
    fun tick() {
        val now = Calendar.getInstance()
        val h = now.get(Calendar.HOUR_OF_DAY)
        val hh = if (is24h) h else (if (h % 12 == 0) 12 else h % 12)
        val text = String.format("%02d%02d%02d", hh, now.get(Calendar.MINUTE), now.get(Calendar.SECOND))
        val t = SystemClock.uptimeMillis()
        for (i in 0 until 6) {
            val d = digits[i]
            val ch = text[i]
            if (firstTick) {
                d.shown = ch; d.target = ch; d.animating = false
            } else if (ch != d.target) {
                if (d.animating) d.shown = d.target // kết thúc lượt lật dở dang
                d.target = ch
                d.startMs = t
                d.animating = true
            }
        }
        firstTick = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val count = if (showSeconds) 6 else 4
        val groups = count / 2
        val inner = 0.06f
        val pairGap = 0.34f
        val unitsW = count + groups * inner + (groups - 1) * pairGap
        val w = width.toFloat()
        val h = height.toFloat()
        val cw = min(w * 0.94f / unitsW, h * 0.62f / FlipPainter.CARD_RATIO)
        val ch = cw * FlipPainter.CARD_RATIO
        val total = unitsW * cw
        var x = (w - total) / 2f
        val top = (h - ch) / 2f
        val now = SystemClock.uptimeMillis()
        var anyAnimating = false

        for (i in 0 until count) {
            rect.set(x, top, x + cw, top + ch)
            val d = digits[i]
            if (d.animating) {
                val p = ((now - d.startMs) / FLIP_MS.toFloat())
                if (p >= 1f) {
                    d.shown = d.target; d.animating = false
                } else {
                    anyAnimating = true
                    drawFlipping(canvas, rect, d, p)
                }
            }
            if (!d.animating) painter.drawCard(canvas, rect, d.shown.toString())
            x += cw
            if (i % 2 == 0) x += inner * cw
            if (i % 2 == 1) {
                x += inner * cw
                if (i < count - 1) {
                    painter.drawColon(canvas, x + pairGap * cw / 2f, top, ch, cw * 0.045f)
                    x += pairGap * cw
                }
            }
        }
        if (anyAnimating) postInvalidateOnAnimation()
    }

    private fun drawFlipping(c: Canvas, r: RectF, d: Digit, p: Float) {
        val cur = d.shown.toString()
        val next = d.target.toString()
        val mid = r.centerY()
        // phần cố định: nửa trên của số mới (lộ ra), nửa dưới của số cũ (bị che dần)
        painter.drawHalf(c, r, next, true)
        painter.drawHalf(c, r, cur, false)
        if (p < 0.5f) {
            val s = 1f - 2f * p
            c.save()
            c.scale(1f, s, r.centerX(), mid)
            painter.drawHalf(c, r, cur, true, shade = p * 1.2f)
            c.restore()
        } else {
            val s = 2f * p - 1f
            c.save()
            c.scale(1f, s, r.centerX(), mid)
            painter.drawHalf(c, r, next, false, shade = (1f - p) * 1.2f)
            c.restore()
        }
        painter.drawSplitLine(c, r)
    }

    companion object {
        private const val FLIP_MS = 480L
    }
}
