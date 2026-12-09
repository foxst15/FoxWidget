package com.foxwidget.app.ui

import android.app.ActivityManager
import com.foxwidget.app.util.I18n
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Environment
import android.os.StatFs
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.foxwidget.app.R
import com.foxwidget.app.data.PrefsManager
import com.foxwidget.app.util.CalendarInsights
import com.foxwidget.app.util.DeviceTelemetryHelper
import com.foxwidget.app.util.VietLunarCalendar
import com.foxwidget.app.util.WeatherHelper
import com.foxwidget.app.widget.WidgetCommon
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Nội dung tab Thời tiết: hiện tại, theo giờ, nhiều ngày, chi tiết (UV, AQI, gió, ẩm...),
 * mặt trời & mặt trăng, gợi ý cho hôm nay và số liệu thiết bị.
 */
class WeatherTab(
    private val activity: AppCompatActivity,
    private val host: LinearLayout
) {
    private val ctx: Context = activity
    private val prefs = PrefsManager(ctx)

    fun refresh() {
        host.removeAllViews()
        val snap = WeatherHelper.load(ctx)
        if (snap == null) {
            val c = UiKit.card(ctx, host, I18n.tr("THỜI TIẾT CHI TIẾT"))
            c.addView(
                UiKit.text(
                    ctx,
                    I18n.tr("Chưa có dữ liệu chi tiết. Bấm \"Cập nhật dữ liệu ngay\" ở trên để tải thời tiết theo giờ, nhiều ngày, UV, AQI..."),
                    13.5f, R.color.fox_text_sub, false, 8f
                )
            )
        } else {
            hero(snap)
            hourly(snap)
            daily(snap)
            details(snap)
            sunMoon(snap)
            advice(snap)
        }
        device()
    }

    private fun unit() = if (prefs.tempUnit == PrefsManager.TEMP_F) "°F" else "°C"
    private fun t(c: Double) = "${WidgetCommon.tempNum(c, prefs.tempUnit)}°"

    // ---------------------------------------------------------------- hiện tại

    private fun hero(s: WeatherHelper.Snapshot) {
        val card = UiKit.card(ctx, host, I18n.tr("HIỆN TẠI"))
        val row = UiKit.row(ctx, 8f)
        row.addView(TextView(ctx).apply {
            text = WeatherHelper.emoji(s.code, s.isDay)
            textSize = 46f
        })
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = UiKit.dp(ctx, 14f)
            }
        }
        col.addView(TextView(ctx).apply {
            text = "${WidgetCommon.tempNum(s.tempC, prefs.tempUnit)}${unit()}"
            textSize = 36f
            setTextColor(UiKit.color(ctx, R.color.fox_text))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        col.addView(UiKit.text(ctx, WeatherHelper.describe(s.code, s.isDay), 14.5f, R.color.fox_primary, true))
        row.addView(col)
        card.addView(row)

        card.addView(
            UiKit.text(
                ctx,
                I18n.tf("Cảm giác {0} · Cao {1} · Thấp {2}", t(s.feelsC), t(s.hiC), t(s.loC)),
                13.5f, R.color.fox_text, false, 10f
            )
        )
        val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(s.updatedAt))
        card.addView(UiKit.text(ctx, I18n.tf("Cập nhật {0} · Nguồn: {1}", time, s.source), 11.5f, R.color.fox_text_sub, false, 4f))
    }

    // ---------------------------------------------------------------- theo giờ

    private fun hourly(s: WeatherHelper.Snapshot) {
        if (s.hourly.isEmpty()) return
        val card = UiKit.card(ctx, host, I18n.tr("THEO GIỜ"))
        val scroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = UiKit.lp().apply { topMargin = UiKit.dp(ctx, 8f) }
        }
        val strip = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        s.hourly.forEach { h ->
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setBackgroundResource(R.drawable.bg_row_plain)
                setPadding(UiKit.dp(ctx, 4f), UiKit.dp(ctx, 8f), UiKit.dp(ctx, 4f), UiKit.dp(ctx, 8f))
                layoutParams = LinearLayout.LayoutParams(UiKit.dp(ctx, 58f), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = UiKit.dp(ctx, 6f)
                }
            }
            col.addView(centered(h.label, 12f, R.color.fox_text_sub))
            col.addView(centered(WeatherHelper.emoji(h.code, true), 22f, R.color.fox_text))
            col.addView(centered(t(h.tempC), 15f, R.color.fox_text, true))
            col.addView(centered(if (h.rainProb >= 20) "💧${h.rainProb}%" else " ", 11f, R.color.fox_primary))
            strip.addView(col)
        }
        scroll.addView(strip)
        card.addView(scroll)
    }

    private fun centered(text: String, size: Float, colorRes: Int, bold: Boolean = false) = TextView(ctx).apply {
        this.text = text
        textSize = size
        gravity = Gravity.CENTER
        setTextColor(UiKit.color(ctx, colorRes))
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    // ---------------------------------------------------------------- nhiều ngày

    private fun daily(s: WeatherHelper.Snapshot) {
        if (s.daily.isEmpty()) return
        val card = UiKit.card(ctx, host, I18n.tr("DỰ BÁO CÁC NGÀY TỚI"))
        val minT = s.daily.minOf { it.loC }
        val maxT = s.daily.maxOf { it.hiC }
        val span = max(1.0, maxT - minT)

        s.daily.forEachIndexed { i, d ->
            val r = UiKit.row(ctx, 8f)
            r.addView(TextView(ctx).apply {
                text = if (i == 0) I18n.tr("Nay") else d.label
                textSize = 13f
                setTextColor(UiKit.color(ctx, R.color.fox_text))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(UiKit.dp(ctx, 40f), ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            r.addView(TextView(ctx).apply {
                text = WeatherHelper.emoji(d.code, true)
                textSize = 20f
                layoutParams = LinearLayout.LayoutParams(UiKit.dp(ctx, 32f), ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            r.addView(TextView(ctx).apply {
                text = if (d.rainProb >= 10) "${d.rainProb}%" else ""
                textSize = 11.5f
                setTextColor(UiKit.color(ctx, R.color.fox_primary))
                layoutParams = LinearLayout.LayoutParams(UiKit.dp(ctx, 36f), ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            r.addView(TextView(ctx).apply {
                text = t(d.loC)
                textSize = 13f
                gravity = Gravity.END
                setTextColor(UiKit.color(ctx, R.color.fox_text_sub))
                layoutParams = LinearLayout.LayoutParams(UiKit.dp(ctx, 38f), ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            val bar = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                background = GradientDrawable().apply {
                    cornerRadius = UiKit.dp(ctx, 4f).toFloat(); setColor(UiKit.color(ctx, R.color.fox_tile))
                }
                layoutParams = LinearLayout.LayoutParams(0, UiKit.dp(ctx, 8f), 1f).apply {
                    marginStart = UiKit.dp(ctx, 8f); marginEnd = UiKit.dp(ctx, 8f)
                }
            }
            val before = ((d.loC - minT) / span).toFloat()
            val fillW = max(0.08, (d.hiC - d.loC) / span).toFloat()
            val after = max(0f, 1f - before - fillW)
            bar.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(0, 1, before) })
            bar.addView(View(ctx).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(Color.parseColor("#5BB8FF"), Color.parseColor("#FFB04A"))
                ).apply { cornerRadius = UiKit.dp(ctx, 4f).toFloat() }
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, fillW)
            })
            bar.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(0, 1, after) })
            r.addView(bar)
            r.addView(TextView(ctx).apply {
                text = t(d.hiC)
                textSize = 13f
                setTextColor(UiKit.color(ctx, R.color.fox_text))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(UiKit.dp(ctx, 38f), ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            card.addView(r)
        }
    }

    // ---------------------------------------------------------------- chi tiết

    private fun details(s: WeatherHelper.Snapshot) {
        val card = UiKit.card(ctx, host, I18n.tr("CHI TIẾT"))
        fun dash(v: String) = v
        card.addView(
            UiKit.tileRow(
                ctx,
                UiKit.tile(ctx, I18n.tr("Cảm giác như"), t(s.feelsC)),
                UiKit.tile(ctx, I18n.tr("Độ ẩm"), if (s.humidity >= 0) "${s.humidity}%" else "—"),
                topDp = 10f
            )
        )
        card.addView(
            UiKit.tileRow(
                ctx,
                UiKit.tile(ctx, I18n.tr("Gió"), String.format(Locale.US, "%.0f km/h", s.windKmh)),
                UiKit.tile(ctx, I18n.tr("Khả năng mưa"), if (s.rainProb >= 0) "${s.rainProb}%" else "—")
            )
        )
        card.addView(
            UiKit.tileRow(
                ctx,
                UiKit.tile(
                    ctx, I18n.tr("Chỉ số UV"),
                    if (s.uv >= 0) String.format(Locale.US, "%.0f", s.uv) else "—",
                    if (s.uv >= 0) WeatherHelper.uvLabel(s.uv) else null
                ),
                UiKit.tile(
                    ctx, I18n.tr("Chất lượng không khí (AQI)"),
                    if (s.aqi >= 0) s.aqi.toString() else "—",
                    if (s.aqi >= 0) WeatherHelper.aqiLabel(s.aqi) else null
                )
            )
        )
        if (s.pm25 >= 0) {
            card.addView(
                UiKit.tileRow(
                    ctx,
                    UiKit.tile(ctx, I18n.tr("Bụi mịn PM2.5"), String.format(Locale.US, "%.0f µg/m³", s.pm25)),
                    UiKit.tile(ctx, I18n.tr("Cao / Thấp hôm nay"), "${t(s.hiC)} / ${t(s.loC)}")
                )
            )
        }
    }

    // ---------------------------------------------------------------- mặt trời & mặt trăng

    private fun minutesOf(hhmm: String): Int? {
        val p = hhmm.trim().split(":")
        if (p.size < 2) return null
        val h = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        return h * 60 + m
    }

    private fun sunMoon(s: WeatherHelper.Snapshot) {
        val card = UiKit.card(ctx, host, I18n.tr("MẶT TRỜI & MẶT TRĂNG"))
        val rise = minutesOf(s.sunrise)
        val set = minutesOf(s.sunset)
        if (rise != null && set != null && set > rise) {
            val now = Calendar.getInstance()
            val nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
            val arc = SunArcView(ctx).apply {
                fraction = if (nowMin in rise..set) (nowMin - rise).toFloat() / (set - rise) else -1f
                layoutParams = UiKit.lp(h = UiKit.dp(ctx, 120f)).apply { topMargin = UiKit.dp(ctx, 8f) }
            }
            card.addView(arc)
            val row = UiKit.row(ctx, 2f)
            row.addView(timeBlock(I18n.tr("Bình minh"), s.sunrise, Gravity.START))
            row.addView(timeBlock(I18n.tr("Độ dài ngày"), "${(set - rise) / 60}h ${(set - rise) % 60}m", Gravity.CENTER))
            row.addView(timeBlock(I18n.tr("Hoàng hôn"), s.sunset, Gravity.END))
            card.addView(row)
        }

        val moon = CalendarInsights.moon(Calendar.getInstance())
        val moonRow = UiKit.row(ctx, 14f)
        moonRow.addView(MoonView(ctx).apply {
            phase = moon.phase
            layoutParams = LinearLayout.LayoutParams(UiKit.dp(ctx, 56f), UiKit.dp(ctx, 56f))
        })
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = UiKit.dp(ctx, 12f)
            }
        }
        col.addView(UiKit.text(ctx, moon.name, 15f, R.color.fox_text, true))
        col.addView(
            UiKit.text(
                ctx,
                String.format(Locale.US, I18n.tr("Độ sáng %d%% · "), (moon.illumination * 100).toInt()) +
                    VietLunarCalendar.formatLunarDateFull(Calendar.getInstance()),
                12.5f, R.color.fox_text_sub, false, 2f
            )
        )
        moonRow.addView(col)
        card.addView(moonRow)
    }

    private fun timeBlock(label: String, value: String, g: Int): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        gravity = g
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        addView(TextView(ctx).apply {
            text = label; textSize = 11.5f; setTextColor(UiKit.color(ctx, R.color.fox_text_sub))
        })
        addView(TextView(ctx).apply {
            text = value; textSize = 15f; setTextColor(UiKit.color(ctx, R.color.fox_text))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
    }

    // ---------------------------------------------------------------- gợi ý

    private fun advice(s: WeatherHelper.Snapshot) {
        val tips = mutableListOf<String>()
        val rainCodes = setOf(51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82, 95, 96, 99)
        if (s.rainProb >= 60 || s.code in rainCodes) {
            tips += I18n.tr("Mang theo ô hoặc áo mưa") + if (s.rainProb >= 0) I18n.tf(" (khả năng mưa {0}%).", s.rainProb) else "."
        }
        if (s.uv >= 8) tips += I18n.tr("UV rất cao: tránh nắng 10h–16h, dùng kem chống nắng, đội mũ, đeo kính.")
        else if (s.uv >= 6) tips += I18n.tr("UV cao: nên dùng kem chống nắng và che chắn khi ra ngoài.")
        else if (s.uv >= 3) tips += I18n.tr("UV trung bình: dùng kem chống nắng nếu ở ngoài trời lâu.")
        if (s.aqi > 150) tips += I18n.tf("Không khí xấu (AQI {0}): hạn chế ra ngoài, đeo khẩu trang lọc bụi mịn.", s.aqi)
        else if (s.aqi > 100) tips += I18n.tf("Không khí kém (AQI {0}): nên đeo khẩu trang, hạn chế vận động mạnh ngoài trời.", s.aqi)
        if (s.tempC >= 35) tips += I18n.tr("Trời rất nóng: uống đủ nước, tránh hoạt động ngoài trời giữa trưa.")
        else if (s.tempC <= 18) tips += I18n.tr("Trời lạnh: nhớ mặc ấm khi ra ngoài.")
        if (s.windKmh >= 30) tips += I18n.tr("Gió mạnh: cẩn thận khi đi xe máy, cất đồ ngoài ban công.")
        if (s.humidity >= 85) tips += I18n.tr("Độ ẩm cao: quần áo khó khô, chú ý nấm mốc trong nhà.")
        if (tips.isEmpty()) tips += I18n.tr("Thời tiết dễ chịu, rất hợp cho các hoạt động ngoài trời.")

        val card = UiKit.card(ctx, host, I18n.tr("GỢI Ý CHO HÔM NAY"))
        tips.forEach { card.addView(UiKit.text(ctx, "•  $it", 13.5f, R.color.fox_text, false, 8f)) }
    }

    // ---------------------------------------------------------------- thiết bị

    private fun gb(bytes: Long) = String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)

    private fun device() {
        val card = UiKit.card(ctx, host, I18n.tr("SỐ LIỆU THIẾT BỊ"))
        val b = DeviceTelemetryHelper.getBatteryStats(ctx)
        card.addView(
            UiKit.tileRow(
                ctx,
                UiKit.tile(
                    ctx, "Pin", "${b.levelPercent}%",
                    if (b.isCharging) I18n.tr("Đang sạc") else I18n.tr("Đang dùng pin")
                ),
                UiKit.tile(ctx, I18n.tr("Nhiệt độ pin"), String.format(Locale.US, "%.1f°C", b.temperatureC)),
                topDp = 10f
            )
        )

        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val ramUsed = mi.totalMem - mi.availMem
        val ramPct = if (mi.totalMem > 0) (ramUsed * 100 / mi.totalMem).toInt() else 0

        val stat = StatFs(Environment.getDataDirectory().path)
        val total = stat.blockCountLong * stat.blockSizeLong
        val free = stat.availableBlocksLong * stat.blockSizeLong
        val usedPct = if (total > 0) ((total - free) * 100 / total).toInt() else 0

        card.addView(
            UiKit.tileRow(
                ctx,
                UiKit.tile(ctx, "RAM", "${gb(ramUsed)} / ${gb(mi.totalMem)}", I18n.tf("{0}% đang dùng", ramPct)),
                UiKit.tile(ctx, I18n.tr("Bộ nhớ trong"), "${gb(total - free)} / ${gb(total)}", I18n.tf("{0}% đã dùng", usedPct))
            )
        )
        card.addView(UiKit.tileRow(ctx, UiKit.tile(ctx, I18n.tr("Kết nối"), networkName()), UiKit.tile(ctx, I18n.tr("Thiết bị"), DeviceTelemetryHelper.getDeviceShortName(ctx))))
    }

    private fun networkName(): String {
        return try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            when {
                caps == null -> I18n.tr("Không có mạng")
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> I18n.tr("Dữ liệu di động")
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> I18n.tr("Đã kết nối")
            }
        } catch (_: Exception) {
            I18n.tr("Không rõ")
        }
    }
}
