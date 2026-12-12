package com.foxwidget.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Cung đường đi của mặt trời trong ngày. [fraction]: 0 = bình minh, 1 = hoàng hôn (ngoài khoảng đó = ban đêm). */
class SunArcView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    var fraction = -1f
        set(value) {
            field = value
            invalidate()
        }

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 4f; color = Color.parseColor("#D9D3F5")
        pathEffect = DashPathEffect(floatArrayOf(10f, 10f), 0f)
    }
    private val done = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 6f; color = Color.parseColor("#F5A623"); strokeCap = Paint.Cap.ROUND
    }
    private val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFB020") }
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#44FFB020") }
    private val horizon = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 3f; color = Color.parseColor("#C9CDDA") }

    override fun onDraw(canvas: Canvas) {
        val pad = 24f
        val w = width - 2 * pad
        val r = minOf(w / 2f, height - 18f)
        val cx = width / 2f
        val baseY = height - 12f
        val oval = RectF(cx - r, baseY - r, cx + r, baseY + r)
        canvas.drawLine(pad, baseY, width - pad, baseY, horizon)
        canvas.drawArc(oval, 180f, 180f, false, track)
        if (fraction in 0f..1f) {
            canvas.drawArc(oval, 180f, 180f * fraction, false, done)
            val ang = PI * (1.0 - fraction)
            val sx = cx + (r * cos(ang)).toFloat()
            val sy = baseY - (r * sin(ang)).toFloat()
            canvas.drawCircle(sx, sy, 18f, halo)
            canvas.drawCircle(sx, sy, 10f, sun)
        }
    }
}
