package com.foxwidget.app.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.foxwidget.app.R
import com.google.android.material.button.MaterialButton

/** Bộ dựng giao diện bằng code cho các thẻ nội dung (cùng phong cách với phần còn lại của app). */
object UiKit {

    fun dp(ctx: Context, v: Float): Int = (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

    fun color(ctx: Context, res: Int): Int = ContextCompat.getColor(ctx, res)

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT) =
        LinearLayout.LayoutParams(w, h)

    /** Thẻ trắng bo góc, tự thêm vào [host]. */
    fun card(ctx: Context, host: ViewGroup, heading: String? = null): LinearLayout {
        val c = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_card_white)
            setPadding(dp(ctx, 16f), dp(ctx, 14f), dp(ctx, 16f), dp(ctx, 16f))
            layoutParams = lp().apply { topMargin = dp(ctx, 12f) }
        }
        if (heading != null) c.addView(label(ctx, heading))
        host.addView(c)
        return c
    }

    fun label(ctx: Context, text: String): TextView = TextView(ctx).apply {
        this.text = text
        textSize = 11.5f
        letterSpacing = 0.06f
        setTextColor(color(ctx, R.color.fox_text_sub))
        setTypeface(typeface, Typeface.BOLD)
    }

    fun text(
        ctx: Context, text: String, sizeSp: Float = 14f, colorRes: Int = R.color.fox_text,
        bold: Boolean = false, topDp: Float = 0f
    ): TextView = TextView(ctx).apply {
        this.text = text
        textSize = sizeSp
        setTextColor(color(ctx, colorRes))
        if (bold) setTypeface(typeface, Typeface.BOLD)
        layoutParams = lp().apply { topMargin = dp(ctx, topDp) }
    }

    fun row(ctx: Context, topDp: Float = 0f): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = lp().apply { topMargin = dp(ctx, topDp) }
    }

    /** Ô thông số: nhãn nhỏ + giá trị đậm, nền bo nhẹ. */
    fun tile(ctx: Context, label: String, value: String, sub: String? = null): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_row_plain)
            setPadding(dp(ctx, 12f), dp(ctx, 10f), dp(ctx, 12f), dp(ctx, 10f))
            addView(TextView(ctx).apply {
                text = label; textSize = 11.5f; setTextColor(color(ctx, R.color.fox_text_sub))
            })
            addView(TextView(ctx).apply {
                text = value; textSize = 16f; setTextColor(color(ctx, R.color.fox_text))
                setTypeface(typeface, Typeface.BOLD)
            })
            if (!sub.isNullOrEmpty()) addView(TextView(ctx).apply {
                text = sub; textSize = 11.5f; setTextColor(color(ctx, R.color.fox_primary))
            })
        }

    /** Hàng các ô đều nhau (2 hoặc 3 cột). */
    fun tileRow(ctx: Context, vararg tiles: View, topDp: Float = 8f): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = lp().apply { topMargin = dp(ctx, topDp) }
        tiles.forEachIndexed { i, t ->
            t.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                if (i > 0) marginStart = dp(ctx, 8f)
            }
            addView(t)
        }
    }

    /** Nút bo tròn hoàn toàn. [filled] = tím đặc, ngược lại = nền nhạt. */
    fun button(ctx: Context, text: String, filled: Boolean = false, heightDp: Float = 40f, onClick: () -> Unit): MaterialButton =
        MaterialButton(ctx).apply {
            this.text = text
            isAllCaps = false
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            cornerRadius = dp(ctx, 100f)
            insetTop = 0
            insetBottom = 0
            minHeight = 0
            minimumHeight = 0
            stateListAnimator = null
            backgroundTintList = ColorStateList.valueOf(color(ctx, if (filled) R.color.fox_primary else R.color.fox_tile))
            setTextColor(if (filled) Color.WHITE else color(ctx, R.color.fox_primary))
            layoutParams = lp(h = dp(ctx, heightDp)).apply { topMargin = dp(ctx, 8f) }
            setOnClickListener { onClick() }
        }

    /** Nút nhỏ (không full chiều ngang). */
    fun smallButton(ctx: Context, text: String, filled: Boolean = false, onClick: () -> Unit): MaterialButton =
        button(ctx, text, filled, 34f, onClick).apply {
            textSize = 12.5f
            setPadding(dp(ctx, 14f), 0, dp(ctx, 14f), 0)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(ctx, 34f))
        }

    fun chip(ctx: Context, text: String, bgColor: Int, fg: Int): TextView = TextView(ctx).apply {
        this.text = text
        textSize = 12f
        setTextColor(fg)
        setTypeface(typeface, Typeface.BOLD)
        setPadding(dp(ctx, 10f), dp(ctx, 5f), dp(ctx, 10f), dp(ctx, 5f))
        background = GradientDrawable().apply {
            cornerRadius = dp(ctx, 100f).toFloat()
            setColor(bgColor)
        }
    }

    fun spacer(ctx: Context, w: Int = 0, h: Int = 0) = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(dp(ctx, w.toFloat()), dp(ctx, h.toFloat()))
    }
}
