package com.foxwidget.app.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.foxwidget.app.MainActivity
import com.foxwidget.app.R
import com.foxwidget.app.data.PrefsManager
import com.foxwidget.app.widget.WidgetCommon
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.max

/**
 * Thông báo nhắc ngày quan trọng (sinh nhật, giỗ, kỷ niệm, ngày lễ nghỉ) và cảnh báo thời tiết xấu.
 *
 *  - Nhắc ngày quan trọng: mỗi ngày một lần, từ giờ người dùng đặt (gom nhiều mục thành một thông báo).
 *  - Cảnh báo thời tiết: kiểm tra mỗi khi có dữ liệu thời tiết mới, mỗi loại tối đa 1 lần/ngày,
 *    không gửi trong khung giờ yên tĩnh 22h - 6h.
 *  - Được kích hoạt từ nhịp cập nhật của widget (mỗi phút khi dịch vụ chạy) và từ WorkManager (mỗi giờ) làm dự phòng.
 */
object ReminderNotifier {

    const val CH_REMINDER = "fox_reminders"
    const val CH_ALERT = "fox_weather_alerts"
    const val EXTRA_OPEN_TAB = "open_tab"

    private const val ID_REMINDER = 7101
    private const val ID_ALERT = 7102
    private const val WORK_NAME = "fox_reminder_check"

    // Mã tab trong MainActivity
    private const val TAB_CALENDAR = 1
    private const val TAB_WEATHER = 2

    // ---------------------------------------------------------------- kênh & quyền

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val reminder = NotificationChannel(CH_REMINDER, I18n.tr("Nhắc ngày quan trọng"), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = I18n.tr("Nhắc sinh nhật, ngày giỗ, kỷ niệm và ngày lễ sắp tới")
        }
        val alert = NotificationChannel(CH_ALERT, I18n.tr("Cảnh báo thời tiết"), NotificationManager.IMPORTANCE_HIGH).apply {
            description = I18n.tr("Cảnh báo mưa lớn, nắng nóng, UV cao, không khí xấu, gió mạnh, trời rét")
        }
        nm.createNotificationChannel(reminder)
        nm.createNotificationChannel(alert)
    }

    fun canNotify(ctx: Context): Boolean = NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    private fun openIntent(ctx: Context, tab: Int, requestCode: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_TAB, tab)
        }
        return PendingIntent.getActivity(ctx, requestCode, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun dayKey(c: Calendar) = c.get(Calendar.YEAR) * 10000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH)

    // ---------------------------------------------------------------- lập lịch dự phòng

    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.HOURS).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    // ---------------------------------------------------------------- nhắc ngày quan trọng

    /** Gọi nhẹ nhàng mỗi phút: chỉ làm việc nặng khi đã tới giờ nhắc và hôm nay chưa nhắc. */
    fun tick(ctx: Context) {
        val p = PrefsManager(ctx)
        if (!p.remindersEnabled) return
        val now = Calendar.getInstance()
        val today = dayKey(now)
        if (p.lastReminderDay == today) return
        val nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        if (nowMin < p.reminderHour * 60 + p.reminderMinute) return
        p.lastReminderDay = today // đánh dấu trước để không gửi trùng khi nhiều luồng cùng gọi
        val app = ctx.applicationContext
        thread(name = "fox-reminder") { checkReminders(app, force = false) }
    }

    fun reminderLines(ctx: Context): List<String> {
        val p = PrefsManager(ctx)
        val now = Calendar.getInstance()
        val leads = p.reminderLeads
        val lines = mutableListOf<String>()

        for (e in MyDays.load(ctx)) {
            val next = MyDays.nextOccurrence(e, now) ?: continue
            val left = CalendarInsights.daysBetween(now, next)
            if (left !in leads) continue
            val date = String.format("%02d/%02d", next.get(Calendar.DAY_OF_MONTH), next.get(Calendar.MONTH) + 1)
            lines += when (left) {
                0 -> I18n.tf("Hôm nay: {0}", e.name)
                1 -> I18n.tf("Ngày mai: {0} ({1})", e.name, date)
                else -> I18n.tf("{0} ngày nữa: {1} ({2})", left, e.name, date)
            }
        }

        if (p.reminderHolidays) {
            for (d in leads.sorted()) {
                val c = now.clone() as Calendar
                c.add(Calendar.DAY_OF_MONTH, d)
                VietHolidays.holidaysOn(c).filter { it.isDayOff }.forEach { h ->
                    val name = I18n.tr(h.name)
                    lines += when (d) {
                        0 -> I18n.tf("Hôm nay nghỉ lễ: {0}", name)
                        1 -> I18n.tf("Ngày mai nghỉ lễ: {0}", name)
                        else -> I18n.tf("{0} ngày nữa nghỉ lễ: {1}", d, name)
                    }
                }
            }
        }
        return lines
    }

    /** Trả về số mục đã nhắc. [force] = true dùng cho nút "Gửi thử" (bỏ qua mọi điều kiện). */
    fun checkReminders(ctx: Context, force: Boolean): Int {
        val p = PrefsManager(ctx)
        if (!force && !p.remindersEnabled) return 0
        var lines = reminderLines(ctx)
        if (force && lines.isEmpty()) {
            lines = listOf(I18n.tr("Hôm nay: Sinh nhật mẹ (ví dụ)"), I18n.tr("Ngày mai: Giỗ ông nội (ví dụ)"))
        }
        if (lines.isEmpty()) return 0
        postReminder(ctx, lines)
        return lines.size
    }

    private fun postReminder(ctx: Context, lines: List<String>) {
        if (!canNotify(ctx)) return
        ensureChannels(ctx)
        val title = I18n.tr(I18n.tr("Ngày quan trọng sắp tới"))
        val b = NotificationCompat.Builder(ctx, CH_REMINDER)
            .setSmallIcon(R.drawable.ic_notification_fox)
            .setContentTitle(title)
            .setContentText(lines.first())
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openIntent(ctx, TAB_CALENDAR, 1))
        if (lines.size > 1) {
            val style = NotificationCompat.InboxStyle().setBigContentTitle(title)
            lines.take(6).forEach { style.addLine(it) }
            style.setSummaryText(I18n.tf(I18n.tr("{0} mục"), lines.size))
            b.setStyle(style)
        } else {
            b.setStyle(NotificationCompat.BigTextStyle().bigText(lines.first()))
        }
        try {
            NotificationManagerCompat.from(ctx).notify(ID_REMINDER, b.build())
        } catch (_: SecurityException) {
        }
    }

    // ---------------------------------------------------------------- cảnh báo thời tiết

    class WeatherAlert(val key: String, val title: String, val text: String)

    private val STORM = setOf(95, 96, 99)
    private val HEAVY_RAIN = setOf(65, 67, 82)

    private fun temp(c: Double, p: PrefsManager) = "${WidgetCommon.tempNum(c, p.tempUnit)}°${if (p.tempUnit == PrefsManager.TEMP_F) "F" else "C"}"

    fun evaluate(s: WeatherHelper.Snapshot, p: PrefsManager, hour: Int, ignoreToggles: Boolean = false): List<WeatherAlert> {
        val out = mutableListOf<WeatherAlert>()

        if (ignoreToggles || p.alertRain) {
            val soon = s.hourly.take(6).firstOrNull { it.rainProb >= 70 || it.code in STORM || it.code in HEAVY_RAIN }
            when {
                s.code in STORM || soon?.code in STORM ->
                    out += WeatherAlert("storm", I18n.tr("Cảnh báo giông"), I18n.tf("Có dông tại {0}. Tránh chỗ trống trải, cất đồ điện khi cần.", p.cachedLocationName))
                s.code in HEAVY_RAIN || soon != null ->
                    out += WeatherAlert(
                        "rain", I18n.tr("Sắp có mưa lớn"),
                        if (soon != null) I18n.tf("Dự báo mưa lớn khoảng {0} ({1}%). Mang theo áo mưa, cẩn thận khi di chuyển.", soon.label, soon.rainProb)
                        else I18n.tf("Đang mưa lớn tại {0}. Hạn chế di chuyển nếu không cần thiết.", p.cachedLocationName)
                    )
            }
        }
        if ((ignoreToggles || p.alertHeat) && max(s.hiC, s.tempC) >= 37.0) {
            out += WeatherAlert("heat", I18n.tr("Nắng nóng gay gắt"), I18n.tf("Nhiệt độ có thể lên tới {0}. Uống đủ nước, tránh nắng 11h–15h.", temp(max(s.hiC, s.tempC), p)))
        }
        if ((ignoreToggles || p.alertUv) && s.uv >= 8.0 && hour in 8..16) {
            out += WeatherAlert("uv", I18n.tr("Chỉ số UV rất cao"), I18n.tf("UV đang ở mức {0}. Dùng kem chống nắng, đội mũ và đeo kính khi ra ngoài.", s.uv.toInt()))
        }
        if ((ignoreToggles || p.alertAir) && s.aqi >= 150) {
            out += WeatherAlert("air", I18n.tr("Không khí xấu"), I18n.tf("AQI {0} ({1}). Nên đeo khẩu trang lọc bụi mịn và hạn chế vận động ngoài trời.", s.aqi, WeatherHelper.aqiLabel(s.aqi)))
        }
        if ((ignoreToggles || p.alertWind) && s.windKmh >= 40.0) {
            out += WeatherAlert("wind", I18n.tr("Gió mạnh"), I18n.tf("Gió {0} km/h. Cẩn thận khi đi xe máy và cất đồ ngoài ban công.", s.windKmh.toInt()))
        }
        if ((ignoreToggles || p.alertCold) && s.tempC <= 12.0) {
            out += WeatherAlert("cold", I18n.tr("Trời rét"), I18n.tf("Nhiệt độ chỉ khoảng {0}. Nhớ mặc ấm, giữ ấm cho trẻ nhỏ và người lớn tuổi.", temp(s.tempC, p)))
        }
        return out
    }

    /** Gọi ngay sau khi lưu dữ liệu thời tiết mới. */
    fun onWeatherUpdated(ctx: Context, snap: WeatherHelper.Snapshot) {
        val p = PrefsManager(ctx)
        if (!p.alertsEnabled) return
        val now = Calendar.getInstance()
        val hour = now.get(Calendar.HOUR_OF_DAY)
        if (hour < 6 || hour >= 22) return // giờ yên tĩnh
        val today = dayKey(now)
        val fresh = evaluate(snap, p, hour).filter { p.alertLastDay(it.key) != today }
        if (fresh.isEmpty()) return
        fresh.forEach { p.setAlertLastDay(it.key, today) }
        postAlerts(ctx, fresh)
    }

    private fun postAlerts(ctx: Context, alerts: List<WeatherAlert>) {
        if (!canNotify(ctx)) return
        ensureChannels(ctx)
        val p = PrefsManager(ctx)
        val first = alerts.first()
        val b = NotificationCompat.Builder(ctx, CH_ALERT)
            .setSmallIcon(R.drawable.ic_notification_fox)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setSubText(p.cachedLocationName)
            .setContentIntent(openIntent(ctx, TAB_WEATHER, 2))
        if (alerts.size == 1) {
            b.setContentTitle(I18n.tr(first.title))
                .setContentText(I18n.tr(first.text))
                .setStyle(NotificationCompat.BigTextStyle().bigText(I18n.tr(first.text)))
        } else {
            val title = I18n.tf(I18n.tr("Cảnh báo thời tiết ({0})"), alerts.size)
            val style = NotificationCompat.InboxStyle().setBigContentTitle(title)
            alerts.forEach { style.addLine(I18n.tr(it.title) + ": " + I18n.tr(it.text)) }
            b.setContentTitle(title)
                .setContentText(alerts.joinToString(" · ") { I18n.tr(it.title) })
                .setStyle(style)
        }
        try {
            NotificationManagerCompat.from(ctx).notify(ID_ALERT, b.build())
        } catch (_: SecurityException) {
        }
    }

    // ---------------------------------------------------------------- gửi thử

    fun sendTestReminder(ctx: Context): Int = checkReminders(ctx, force = true)

    /** Gửi thử một cảnh báo thật nếu đang có dữ liệu; nếu không thì một cảnh báo mẫu. */
    fun sendTestAlert(ctx: Context) {
        val p = PrefsManager(ctx)
        val snap = WeatherHelper.load(ctx)
        val real = if (snap != null) evaluate(snap, p, 12, ignoreToggles = false) else emptyList()
        postAlerts(
            ctx,
            real.ifEmpty {
                listOf(WeatherAlert("test", I18n.tr("Cảnh báo thử nghiệm"), I18n.tr("Đây là thông báo mẫu. Khi có thời tiết xấu thật, FoxWidget sẽ báo cho bạn như thế này.")))
            }
        )
    }
}

class ReminderWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        ReminderNotifier.tick(applicationContext)
        return Result.success()
    }
}
