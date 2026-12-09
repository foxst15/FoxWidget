package com.foxwidget.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min

/** Vẽ pha trăng. [phase]: 0 = trăng mới, 0.5 = trăng tròn, 1 = lại trăng mới. */
class MoonView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    var phase = 0.0
        set(value) {
            field = value
            invalidate()
        }

    private val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2A2F45") }
    private val lit = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F3EFD8") }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.parseColor("#55FFFFFF"); strokeWidth = 2f
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f - 3f
        canvas.drawCircle(cx, cy, r, dark)

        val k = cos(2.0 * PI * phase).toFloat()           // 1: mới, 0: bán nguyệt, -1: tròn
        val waxing = phase < 0.5
        val disc = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }
        val half = Path().apply {
            if (waxing) addRect(cx, cy - r, cx + r, cy + r, Path.Direction.CW)
            else addRect(cx - r, cy - r, cx, cy + r, Path.Direction.CW)
        }
        val halfDisc = Path(disc).apply { op(half, Path.Op.INTERSECT) }
        val w = abs(k) * r
        val ellipse = Path().apply { addOval(RectF(cx - w, cy - r, cx + w, cy + r), Path.Direction.CW) }
        val litPath = Path(halfDisc).apply {
            if (k > 0f) op(ellipse, Path.Op.DIFFERENCE) else op(ellipse, Path.Op.UNION)
        }
        canvas.drawPath(litPath, lit)
        canvas.drawCircle(cx, cy, r, rim)
    }
}
