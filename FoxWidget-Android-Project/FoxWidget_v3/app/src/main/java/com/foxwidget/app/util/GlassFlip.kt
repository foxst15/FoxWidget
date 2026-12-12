package com.foxwidget.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import com.foxwidget.app.data.PrefsManager
import com.foxwidget.app.widget.WidgetCommon
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Đồng hồ lật phong cách "kính lỏng": khung kính, hai thẻ lớn (giờ | phút) có đường chia giữa,
 * và hàng thông tin bên dưới (ngày + âm lịch + tên máy | pin + nhiệt độ | thời tiết + địa danh).
 * Dùng chung cho widget (ảnh tĩnh) và màn hình đồng hồ lật toàn màn hình (có hoạt ảnh lật).
 */

/** Dữ liệu cho hàng thông tin. */
class FlipInfo(
    val dateLine: String,
    val lunarLine: String,
    val device: String,
    val batteryPct: Int,
    val charging: Boolean,
    val tempText: String,
    val weatherEmoji: String,
    val weatherTemp: String,
    val weatherLine: String,
    val location: String,
    val showLunar: Boolean,
    val showDevice: Boolean,
    val showBattery: Boolean,
    val showWeather: Boolean
)

object FlipInfoBuilder {

    private fun weekdayShort(cal: Calendar): String {
        if (I18n.isEnglish) return SimpleDateFormat("EEE", Locale.ENGLISH).format(cal.time)
        val d = cal.get(Calendar.DAY_OF_WEEK)
        return if (d == Calendar.SUNDAY) "CN" else "Thứ $d"
    }

    fun build(ctx: Context): FlipInfo {
        val p = PrefsManager(ctx)
        val now = Calendar.getInstance()
        val lunar = VietLunarCalendar.convertSolar2Lunar(
            now.get(Calendar.DAY_OF_MONTH), now.get(Calendar.MONTH) + 1, now.get(Calendar.YEAR)
        )
        val dateLine = String.format(
            Locale.US, "%s • %02d/%02d", weekdayShort(now), now.get(Calendar.DAY_OF_MONTH), now.get(Calendar.MONTH) + 1
        )
        val b = DeviceTelemetryHelper.getBatteryStats(ctx)

        val snap = WeatherHelper.load(ctx)
        val emoji: String
        val temp: String
        val line: String
        if (snap != null) {
            emoji = WeatherHelper.emoji(snap.code, snap.isDay)
            temp = "${WidgetCommon.tempNum(snap.tempC, p.tempUnit)}°"
            val rain = if (snap.rainProb >= 0) " • ${snap.rainProb}%" else ""
            line = WeatherHelper.describe(snap.code, snap.isDay) + rain
        } else {
            emoji = "☁️"
            temp = "${p.cachedTempC}°"
            line = I18n.tr(p.cachedWeatherDesc)
        }
        return FlipInfo(
            dateLine = dateLine,
            lunarLine = I18n.tf("Âm lịch: {0}/{1}", lunar.day, lunar.month),
            device = DeviceTelemetryHelper.getDeviceShortName(ctx),
            batteryPct = b.levelPercent,
            charging = b.isCharging,
            tempText = String.format(Locale.US, "%.1f°C", b.temperatureC),
            weatherEmoji = emoji,
            weatherTemp = temp,
            weatherLine = line,
            location = p.cachedLocationName,
            showLunar = p.showLunarDate,
            showDevice = p.showDeviceName,
            showBattery = p.showBatteryInfo,
            showWeather = p.showWeather
        )
    }
}

/** Bố cục hai thẻ + hàng thông tin trong một khung chữ nhật. */
class FlipLayout(val cards: List<RectF>, val info: RectF?)

object FlipLayoutCalc {
    /**
     * [bounds]: vùng được phép vẽ. [stacked]: xếp hai thẻ chồng lên nhau (màn hình dọc).
     * [wantInfo]: có chừa chỗ cho hàng thông tin không.
     */
    fun calc(bounds: RectF, density: Float, stacked: Boolean, wantInfo: Boolean): FlipLayout {
        val pad = 10f * density
        val gap = 8f * density
        val inner = RectF(bounds.left + pad, bounds.top + pad, bounds.right - pad, bounds.bottom - pad)
        val hDp = inner.height() / density
        val showInfo = wantInfo && hDp >= 92f

        var infoRect: RectF? = null
        var cardsBottom = inner.bottom
        if (showInfo) {
            val infoH = min(inner.height() * (if (stacked) 0.22f else 0.34f), 74f * density)
            infoRect = RectF(inner.left + 2f * density, inner.bottom - infoH, inner.right - 2f * density, inner.bottom)
            cardsBottom = inner.bottom - infoH - gap
        }
        val area = RectF(inner.left, inner.top, inner.right, cardsBottom)
        val cards = if (stacked) {
            val h = (area.height() - gap) / 2f
            listOf(
                RectF(area.left, area.top, area.right, area.top + h),
                RectF(area.left, area.top + h + gap, area.right, area.bottom)
            )
        } else {
            val w = (area.width() - gap) / 2f
            listOf(
                RectF(area.left, area.top, area.left + w, area.bottom),
                RectF(area.left + w + gap, area.top, area.right, area.bottom)
            )
        }
        return FlipLayout(cards, infoRect)
    }
}

/** Bộ vẽ thẻ lật kính + hàng thông tin. [theme]: 0 tối, 1 sáng, 2 tím (chỉ áp dụng cho thẻ). */
class GlassFlipPainter(var theme: Int, var panelLight: Boolean) {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val digit = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val shape = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tmp = Path()

    private fun onLightPanel() = panelLight && theme == 0

    private fun topColor() = when {
        theme == 1 -> Color.argb(205, 255, 255, 255)
        theme == 2 -> Color.argb(150, 165, 125, 255)
        onLightPanel() -> Color.argb(46, 60, 40, 120)
        else -> Color.argb(54, 205, 175, 255)
    }

    private fun bottomColor() = when {
        theme == 1 -> Color.argb(175, 236, 238, 248)
        theme == 2 -> Color.argb(135, 112, 72, 238)
        onLightPanel() -> Color.argb(62, 60, 40, 120)
        else -> Color.argb(42, 150, 110, 250)
    }

    private fun digitColor() = when {
        theme == 1 || onLightPanel() -> Color.parseColor("#2A2058")
        theme == 2 -> Color.WHITE
        else -> Color.parseColor("#F9D7EE")
    }

    private fun borderColor() = when {
        theme == 1 -> Color.argb(140, 255, 255, 255)
        onLightPanel() -> Color.argb(70, 60, 40, 120)
        else -> Color.argb(62, 255, 255, 255)
    }

    private fun creaseColor() =
        if (theme == 1 || onLightPanel()) Color.argb(95, 60, 40, 120) else Color.argb(120, 247, 198, 231)

    // ------------------------------------------------------------------ thẻ

    fun drawHalf(c: Canvas, r: RectF, text: String, top: Boolean, shade: Float = 0f, tag: String? = null) {
        val mid = r.centerY()
        val gap = max(0.8f, r.height() * 0.008f)
        val clipTop = if (top) r.top else mid + gap
        val clipBottom = if (top) mid - gap else r.bottom
        val radius = min(r.width(), r.height()) * 0.16f

        c.save()
        c.clipRect(r.left, clipTop, r.right, clipBottom)

        fill.shader = null
        fill.color = if (top) topColor() else bottomColor()
        c.drawRoundRect(r, radius, radius, fill)

        if (top) {
            glossPaint.shader = LinearGradient(0f, r.top, 0f, mid, Color.argb(34, 255, 255, 255), 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawRoundRect(r, radius, radius, glossPaint)
        }

        // chữ số: vừa chiều cao thẻ, tự thu nhỏ nếu quá rộng
        digit.color = digitColor()
        digit.textSize = r.height() * 0.88f
        val maxW = r.width() * 0.82f
        val w = digit.measureText(text)
        if (w > maxW) digit.textSize = digit.textSize * maxW / w
        val fm = digit.fontMetrics
        c.drawText(text, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2f, digit)

        if (tag != null && top) {
            label.color = digitColor()
            label.alpha = 170
            label.textSize = r.height() * 0.11f
            c.drawText(tag, r.left + r.width() * 0.06f, r.top + r.height() * 0.17f, label)
            label.alpha = 255
        }

        // bóng đổ nhẹ quanh nếp gấp
        val band = r.height() * 0.07f
        if (top) {
            shadePaint.shader = LinearGradient(0f, mid - band, 0f, mid, 0x00000000, Color.argb(46, 0, 0, 0), Shader.TileMode.CLAMP)
            c.drawRect(r.left, mid - band, r.right, mid, shadePaint)
        } else {
            shadePaint.shader = LinearGradient(0f, mid, 0f, mid + band * 1.6f, Color.argb(60, 0, 0, 0), 0x00000000, Shader.TileMode.CLAMP)
            c.drawRect(r.left, mid, r.right, mid + band * 1.6f, shadePaint)
        }
        if (shade > 0f) {
            shadePaint.shader = null
            shadePaint.color = Color.argb((shade.coerceIn(0f, 1f) * 150).toInt(), 0, 0, 0)
            c.drawRect(r.left, clipTop, r.right, clipBottom, shadePaint)
        }
        c.restore()
    }

    fun drawBorderAndCrease(c: Canvas, r: RectF) {
        val radius = min(r.width(), r.height()) * 0.16f
        stroke.strokeWidth = max(1f, r.height() * 0.012f)
        stroke.color = borderColor()
        c.drawRoundRect(r, radius, radius, stroke)

        val mid = r.centerY()
        val t = max(1f, r.height() * 0.010f)
        shape.style = Paint.Style.FILL
        shape.color = creaseColor()
        c.drawRect(r.left + 1f, mid - t / 2f, r.right - 1f, mid + t / 2f, shape)
        shape.color = Color.argb(42, 0, 0, 0)
        c.drawRect(r.left + 1f, mid + t / 2f, r.right - 1f, mid + t * 1.5f, shape)
    }

    fun drawCard(c: Canvas, r: RectF, text: String, tag: String? = null) {
        drawHalf(c, r, text, true, tag = tag)
        drawHalf(c, r, text, false)
        drawBorderAndCrease(c, r)
    }

    // ------------------------------------------------------------------ hàng thông tin

    private fun ellipsized(text: String, paint: TextPaint, maxW: Float): String =
        TextUtils.ellipsize(text, paint, max(1f, maxW), TextUtils.TruncateAt.END).toString()

    private fun text(
        c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean, align: Paint.Align, maxW: Float
    ) {
        label.textSize = size
        label.color = color
        label.typeface = Typeface.create("sans-serif-medium", if (bold) Typeface.BOLD else Typeface.NORMAL)
        label.textAlign = align
        c.drawText(ellipsized(s, label, maxW), x, y, label)
        label.textAlign = Paint.Align.LEFT
    }

    fun drawInfo(c: Canvas, r: RectF, info: FlipInfo, density: Float) {
        val h = r.height()
        val w = r.width()
        val hDp = h / density
        val primary = if (panelLight) Color.parseColor("#1E1A33") else Color.WHITE
        val secondary = if (panelLight) Color.parseColor("#5B5675") else Color.parseColor("#E4D9F7")
        val green = Color.parseColor("#4CD964")

        val showChip = info.showBattery && w / density >= 200f
        val showRight = info.showWeather && w / density >= 235f

        // ---------- cột trái: ngày · âm lịch · tên máy
        val items = mutableListOf<Int>() // 0 ngày, 1 âm lịch, 2 tên máy
        items += 0
        if (info.showLunar) items += 1
        if (info.showDevice) items += 2
        val n = min(items.size, if (hDp >= 40f) 3 else if (hDp >= 30f) 2 else 1)
        val leftMax = w * (if (showRight) 0.34f else if (showChip) 0.46f else 0.9f)
        val ls = min(h / max(n, 1) * 0.62f, h * 0.25f)
        for (i in 0 until n) {
            val baseline = r.top + h / n * (i + 0.5f) + ls * 0.36f
            when (items[i]) {
                0 -> text(c, info.dateLine, r.left, baseline, ls, primary, true, Paint.Align.LEFT, leftMax)
                1 -> text(c, info.lunarLine, r.left, baseline, ls, primary, false, Paint.Align.LEFT, leftMax)
                else -> {
                    val iw = ls * 0.62f
                    drawPhone(c, r.left, baseline - ls * 0.36f, iw, ls, green)
                    text(c, info.device, r.left + iw + ls * 0.4f, baseline, ls, primary, false, Paint.Align.LEFT, leftMax - iw - ls * 0.4f)
                }
            }
        }

        // ---------- khối giữa: pin + nhiệt độ
        if (showChip) {
            val chipW = min(w * 0.30f, h * 2.5f)
            val chipH = h * 0.88f
            val chip = RectF(r.centerX() - chipW / 2f, r.centerY() - chipH / 2f, r.centerX() + chipW / 2f, r.centerY() + chipH / 2f)
            val rad = chipH * 0.30f
            shape.style = Paint.Style.FILL
            shape.color = if (panelLight) Color.argb(55, 255, 255, 255) else Color.argb(70, 12, 6, 46)
            c.drawRoundRect(chip, rad, rad, shape)
            stroke.strokeWidth = max(1f, chipH * 0.018f)
            stroke.color = if (panelLight) Color.argb(90, 80, 60, 150) else Color.argb(72, 255, 255, 255)
            c.drawRoundRect(chip, rad, rad, stroke)

            val ts = min(chipH * 0.27f, chipW * 0.17f)
            val x0 = chip.left + chipW * 0.13f
            val iconW = ts * 1.75f
            val y1 = chip.top + chipH * 0.31f
            val y2 = chip.top + chipH * 0.72f
            val textMax = chip.right - x0 - iconW - ts * 0.6f
            drawBattery(c, x0, y1, iconW, ts * 0.9f, info.batteryPct, info.charging, primary)
            text(c, "${info.batteryPct}%", x0 + iconW + ts * 0.45f, y1 + ts * 0.36f, ts, primary, false, Paint.Align.LEFT, textMax)
            drawThermo(c, x0 + iconW / 2f, y2, ts)
            text(c, info.tempText, x0 + iconW + ts * 0.45f, y2 + ts * 0.36f, ts, primary, false, Paint.Align.LEFT, textMax)
        }

        // ---------- cột phải: thời tiết + địa danh
        if (showRight) {
            val rightMax = w * 0.34f
            val xr = r.right
            val big = min(h * 0.40f, rightMax * 0.34f)
            val tempBase = r.top + h * 0.40f
            text(c, info.weatherTemp, xr, tempBase, big, primary, true, Paint.Align.RIGHT, rightMax * 0.5f)
            val tw = label.measureText(info.weatherTemp)
            label.textAlign = Paint.Align.RIGHT
            label.textSize = big * 0.92f
            label.color = primary
            c.drawText(info.weatherEmoji, xr - tw - big * 0.25f, tempBase - big * 0.02f, label)
            label.textAlign = Paint.Align.LEFT

            val s2 = min(h * 0.19f, ls * 0.95f)
            text(c, info.weatherLine, xr, r.top + h * 0.68f, s2, secondary, false, Paint.Align.RIGHT, rightMax)
            if (hDp >= 40f) {
                val pinW = s2 * 0.7f
                val base = r.top + h * 0.95f
                text(c, info.location, xr - pinW - s2 * 0.4f, base, s2, secondary, false, Paint.Align.RIGHT, rightMax - pinW - s2 * 0.4f)
                drawPin(c, xr - pinW / 2f, base - s2 * 0.35f, s2 * 0.85f, green)
            }
        }
    }

    // ------------------------------------------------------------------ biểu tượng

    private fun drawBattery(c: Canvas, x: Float, cy: Float, w: Float, h: Float, pct: Int, charging: Boolean, outline: Int) {
        val body = RectF(x, cy - h / 2f, x + w, cy + h / 2f)
        val rad = h * 0.28f
        shape.style = Paint.Style.STROKE
        shape.strokeWidth = h * 0.10f
        shape.color = Color.argb(210, Color.red(outline), Color.green(outline), Color.blue(outline))
        c.drawRoundRect(body, rad, rad, shape)
        shape.style = Paint.Style.FILL
        c.drawRoundRect(RectF(body.right + h * 0.05f, cy - h * 0.16f, body.right + h * 0.15f, cy + h * 0.16f), h * 0.05f, h * 0.05f, shape)
        val inset = h * 0.17f
        val fillW = max(h * 0.12f, (body.width() - 2f * inset) * pct.coerceIn(0, 100) / 100f)
        shape.color = when {
            pct <= 15 -> Color.parseColor("#FF5A5F")
            pct <= 30 -> Color.parseColor("#FFB340")
            else -> Color.parseColor("#4CD964")
        }
        c.drawRoundRect(
            RectF(body.left + inset, body.top + inset, body.left + inset + fillW, body.bottom - inset),
            rad * 0.45f, rad * 0.45f, shape
        )
        if (charging) {
            val cx = body.centerX()
            tmp.reset()
            tmp.moveTo(cx + h * 0.05f, cy - h * 0.34f)
            tmp.lineTo(cx - h * 0.16f, cy + h * 0.04f)
            tmp.lineTo(cx - h * 0.01f, cy + h * 0.04f)
            tmp.lineTo(cx - h * 0.06f, cy + h * 0.34f)
            tmp.lineTo(cx + h * 0.16f, cy - h * 0.06f)
            tmp.lineTo(cx + h * 0.01f, cy - h * 0.06f)
            tmp.close()
            shape.color = Color.WHITE
            c.drawPath(tmp, shape)
        }
    }

    private fun drawThermo(c: Canvas, cx: Float, cy: Float, s: Float) {
        shape.style = Paint.Style.FILL
        shape.color = Color.parseColor("#FF9F43")
        val tw = s * 0.26f
        c.drawRoundRect(RectF(cx - tw / 2f, cy - s * 0.45f, cx + tw / 2f, cy + s * 0.18f), tw / 2f, tw / 2f, shape)
        c.drawCircle(cx, cy + s * 0.30f, s * 0.24f, shape)
    }

    private fun drawPhone(c: Canvas, x: Float, cy: Float, w: Float, h: Float, color: Int) {
        val body = RectF(x, cy - h * 0.46f, x + w, cy + h * 0.46f)
        shape.style = Paint.Style.STROKE
        shape.strokeWidth = max(1f, w * 0.16f)
        shape.color = color
        c.drawRoundRect(body, w * 0.28f, w * 0.28f, shape)
        shape.style = Paint.Style.FILL
        c.drawCircle(body.centerX(), body.bottom - w * 0.28f, w * 0.07f, shape)
    }

    private fun drawPin(c: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        shape.style = Paint.Style.FILL
        shape.color = color
        val r = s * 0.38f
        tmp.reset()
        tmp.addCircle(cx, cy - r * 0.35f, r, Path.Direction.CW)
        tmp.moveTo(cx - r * 0.86f, cy - r * 0.05f)
        tmp.lineTo(cx, cy + s * 0.55f)
        tmp.lineTo(cx + r * 0.86f, cy - r * 0.05f)
        tmp.close()
        c.drawPath(tmp, shape)
        shape.color = Color.argb(200, 0, 0, 0)
        c.drawCircle(cx, cy - r * 0.35f, r * 0.38f, shape)
    }
}

/** Dựng ảnh widget đồng hồ lật kính. */
object GlassFlipWidget {

    fun render(ctx: Context, widthDp: Int, heightDp: Int): Bitmap {
        val prefs = PrefsManager(ctx)
        val density = ctx.resources.displayMetrics.density
        var k = 1f
        var wPx = (widthDp * density).toInt().coerceAtLeast(160)
        var hPx = (heightDp * density).toInt().coerceAtLeast(80)
        val maxPixels = 800_000L
        if (wPx.toLong() * hPx > maxPixels) {
            k = Math.sqrt(maxPixels.toDouble() / (wPx.toDouble() * hPx)).toFloat()
            wPx = (wPx * k).toInt()
            hPx = (hPx * k).toInt()
        }
        val bmp = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        // nền kính lỏng đồng bộ với các widget khác (đã được lưu đệm)
        val bg = LiquidGlassRenderer.renderWidgetSurface(ctx, prefs, widthDp, heightDp)
        c.drawBitmap(bg, null, Rect(0, 0, wPx, hPx), Paint(Paint.FILTER_BITMAP_FLAG))

        val now = Calendar.getInstance()
        val h24 = now.get(Calendar.HOUR_OF_DAY)
        val hh = if (prefs.clock24h) h24 else (if (h24 % 12 == 0) 12 else h24 % 12)
        val hourText = String.format(Locale.US, "%02d", hh)
        val minText = String.format(Locale.US, "%02d", now.get(Calendar.MINUTE))

        val painter = GlassFlipPainter(prefs.flipTheme, prefs.widgetStyle == PrefsManager.STYLE_LIGHT)
        val dens = density * k
        val layout = FlipLayoutCalc.calc(RectF(0f, 0f, wPx.toFloat(), hPx.toFloat()), dens, stacked = false, wantInfo = true)
        val tag = if (prefs.clock24h) null else (if (h24 < 12) "AM" else "PM")
        painter.drawCard(c, layout.cards[0], hourText, tag)
        painter.drawCard(c, layout.cards[1], minText)
        layout.info?.let { painter.drawInfo(c, it, FlipInfoBuilder.build(ctx), dens) }
        return bmp
    }
}
