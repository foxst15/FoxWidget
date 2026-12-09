package com.foxwidget.app.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.min

/**
 * Vẽ thẻ số kiểu đồng hồ lật (flip clock). Dùng chung cho widget (ảnh tĩnh) và màn hình đồng hồ lật (có hoạt ảnh lật).
 */
class FlipPainter(var style: Style) {

    class Style(
        val top: Int,
        val bottom: Int,
        val digit: Int,
        val line: Int,
        val gloss: Int
    )

    companion object {
        const val THEME_DARK = 0
        const val THEME_LIGHT = 1
        const val THEME_VIOLET = 2

        fun style(theme: Int): Style = when (theme) {
            THEME_LIGHT -> Style(
                Color.parseColor("#FFFFFF"), Color.parseColor("#EEF0F6"),
                Color.parseColor("#1E2433"), Color.parseColor("#C9CDDA"), Color.parseColor("#66FFFFFF")
            )
            THEME_VIOLET -> Style(
                Color.parseColor("#7A5BFF"), Color.parseColor("#5B3FE0"),
                Color.parseColor("#FFFFFF"), Color.parseColor("#2A1A8A"), Color.parseColor("#33FFFFFF")
            )
            else -> Style(
                Color.parseColor("#2C2C32"), Color.parseColor("#222227"),
                Color.parseColor("#F4F4F8"), Color.parseColor("#0D0D10"), Color.parseColor("#22FFFFFF")
            )
        }

        /** Tỉ lệ cao/rộng của một thẻ. */
        const val CARD_RATIO = 1.30f
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Vẽ nửa trên hoặc nửa dưới của một thẻ. [shade] 0..1 làm tối nửa thẻ (khi đang lật). */
    fun drawHalf(c: Canvas, r: RectF, text: String, top: Boolean, shade: Float = 0f) {
        val mid = r.centerY()
        val gap = max(1f, r.height() * 0.012f)
        val clipTop = if (top) r.top else mid + gap
        val clipBottom = if (top) mid - gap else r.bottom
        val radius = r.width() * 0.12f

        c.save()
        c.clipRect(r.left, clipTop, r.right, clipBottom)

        fill.color = if (top) style.top else style.bottom
        c.drawRoundRect(r, radius, radius, fill)

        if (top) {
            glossPaint.shader = LinearGradient(0f, r.top, 0f, mid, style.gloss, 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawRoundRect(r, radius, radius, glossPaint)
        }

        textPaint.color = style.digit
        textPaint.textSize = r.height() * 0.74f
        val fm = textPaint.fontMetrics
        val baseline = r.centerY() - (fm.ascent + fm.descent) / 2f
        c.drawText(text, r.centerX(), baseline, textPaint)

        if (!top) {
            // bóng đổ ngay dưới đường chia
            shadePaint.shader = LinearGradient(
                0f, mid, 0f, mid + r.height() * 0.18f, 0x44000000, 0x00000000, Shader.TileMode.CLAMP
            )
            c.drawRect(r.left, mid, r.right, mid + r.height() * 0.18f, shadePaint)
        }
        if (shade > 0f) {
            shadePaint.shader = null
            shadePaint.color = Color.argb((shade.coerceIn(0f, 1f) * 150).toInt(), 0, 0, 0)
            c.drawRect(r.left, clipTop, r.right, clipBottom, shadePaint)
        }
        c.restore()
    }

    fun drawSplitLine(c: Canvas, r: RectF) {
        val mid = r.centerY()
        val t = max(2f, r.height() * 0.012f) * 1.4f
        linePaint.color = style.line
        c.drawRect(r.left, mid - t / 2f, r.right, mid + t / 2f, linePaint)
        // hai "chốt" nhỏ hai bên như đồng hồ lật thật
        val pin = r.width() * 0.035f
        c.drawCircle(r.left + pin, mid, pin * 0.9f, linePaint)
        c.drawCircle(r.right - pin, mid, pin * 0.9f, linePaint)
    }

    fun drawCard(c: Canvas, r: RectF, text: String) {
        drawHalf(c, r, text, true)
        drawHalf(c, r, text, false)
        drawSplitLine(c, r)
    }

    fun drawColon(c: Canvas, cx: Float, top: Float, cardH: Float, size: Float) {
        linePaint.color = style.digit
        linePaint.alpha = 190
        c.drawCircle(cx, top + cardH * 0.36f, size, linePaint)
        c.drawCircle(cx, top + cardH * 0.64f, size, linePaint)
        linePaint.alpha = 255
    }
}

/** Dựng ảnh đồng hồ lật cho widget. */
object FlipClockRenderer {

    fun renderWidget(
        wPx: Int,
        hPx: Int,
        hour: Int,
        minute: Int,
        is24h: Boolean,
        theme: Int
    ): Bitmap {
        var w = wPx.coerceAtLeast(120)
        var h = hPx.coerceAtLeast(60)
        // giữ bộ nhớ ảnh gọn (RemoteViews có giới hạn)
        val maxPixels = 520_000
        if (w.toLong() * h > maxPixels) {
            val k = Math.sqrt(maxPixels.toDouble() / (w.toDouble() * h)).toFloat()
            w = (w * k).toInt(); h = (h * k).toInt()
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val painter = FlipPainter(FlipPainter.style(theme))

        val hh = if (is24h) hour else (if (hour % 12 == 0) 12 else hour % 12)
        val digits = String.format("%02d%02d", hh, minute)

        val unitsW = 4f + 2f * 0.06f + 0.34f
        val cw = min(w * 0.97f / unitsW, h * 0.97f / FlipPainter.CARD_RATIO)
        val ch = cw * FlipPainter.CARD_RATIO
        val inner = cw * 0.06f
        val pairGap = cw * 0.34f
        val total = 4f * cw + 2f * inner + pairGap
        var x = (w - total) / 2f
        val top = (h - ch) / 2f

        for (i in 0 until 4) {
            val r = RectF(x, top, x + cw, top + ch)
            painter.drawCard(c, r, digits[i].toString())
            x += cw
            if (i == 0 || i == 2) x += inner
            if (i == 1) {
                painter.drawColon(c, x + pairGap / 2f, top, ch, cw * 0.045f)
                x += pairGap
            }
        }

        if (!is24h) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = painter.style.digit; alpha = 170
                textSize = ch * 0.09f; typeface = Typeface.DEFAULT_BOLD
            }
            val first = (w - total) / 2f
            c.drawText(if (hour < 12) "AM" else "PM", first + cw * 0.12f, top + ch - ch * 0.06f, p)
        }
        return bmp
    }
}
