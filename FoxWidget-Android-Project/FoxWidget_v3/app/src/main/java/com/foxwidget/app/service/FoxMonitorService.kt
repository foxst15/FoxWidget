package com.foxwidget.app.service

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.foxwidget.app.MainActivity
import com.foxwidget.app.R
import com.foxwidget.app.util.DeviceTelemetryHelper
import com.foxwidget.app.util.I18n
import com.foxwidget.app.util.IslandOverlayManager
import com.foxwidget.app.util.PowerGuard
import com.foxwidget.app.util.ReminderNotifier
import com.foxwidget.app.util.WeatherHelper
import com.foxwidget.app.widget.FoxWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Dịch vụ nền giữ widget / Dynamic Island / nhắc nhở hoạt động. Thiết kế tiết kiệm pin:
 *
 *  - KHÔNG còn báo thức mỗi phút (trước đây đánh thức máy 1440 lần/ngày, kể cả khi tắt màn hình).
 *  - Nhịp phút (TIME_TICK) chỉ được đăng ký khi MÀN HÌNH SÁNG; tắt màn hình là dịch vụ hoàn toàn "ngủ".
 *  - Không nghe sự kiện pin liên tục (BATTERY_CHANGED); chỉ nghe cắm/rút sạc, pin yếu... và đọc pin mỗi phút khi màn hình sáng.
 *  - Thời tiết được làm mới theo nhu cầu: khi bật màn hình mà dữ liệu đã cũ, và định kỳ bằng WorkManager (cần mạng),
 *    không còn hai vòng lặp tải trùng nhau.
 *  - Thông báo trạng thái chỉ được cập nhật khi nội dung thật sự đổi.
 */
class FoxMonitorService : Service() {

    companion object {
        const val CHANNEL_ID = "fox_widget_realtime_channel"
        const val NOTIF_ID = 1001

        fun start(context: Context) {
            try {
                val intent = Intent(context, FoxMonitorService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {
            }
            cancelLegacyMinuteAlarm(context)
            schedulePeriodicWeatherWorker(context)
            ReminderNotifier.schedule(context)
        }

        /** Hủy báo thức mỗi phút còn sót từ các bản trước (rất tốn pin). */
        private fun cancelLegacyMinuteAlarm(context: Context) {
            try {
                val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val pi = PendingIntent.getBroadcast(
                    context,
                    2002,
                    Intent(context, FoxWidgetProvider::class.java).apply { action = FoxWidgetProvider.ACTION_MINUTE_TICK },
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
                )
                if (pi != null) {
                    am.cancel(pi)
                    pi.cancel()
                }
            } catch (_: Exception) {
            }
        }

        /** Làm mới thời tiết định kỳ: chỉ chạy khi có mạng; chu kỳ theo cài đặt (x2 khi đang tiết kiệm pin). */
        fun schedulePeriodicWeatherWorker(context: Context) {
            val minutes = PowerGuard.weatherIntervalMin(context).coerceAtLeast(15).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<WeatherSyncWorker>(minutes, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "fox_widget_weather_sync",
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }
    }

    private val serviceJob = Job()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)

    private var screenOn = true
    private var tickRegistered = false
    private var lastNotifKey = ""

    /** Nhịp phút: chỉ đăng ký khi màn hình sáng. */
    private val tickReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refreshNow()
        }
    }

    /** Các sự kiện hiếm gặp (không gây thức dậy liên tục). */
    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> setScreen(false)
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> setScreen(true)
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED,
                Intent.ACTION_BATTERY_LOW,
                Intent.ACTION_BATTERY_OKAY -> {
                    // Đổi mức tiết kiệm -> đổi chu kỳ làm mới thời tiết
                    schedulePeriodicWeatherWorker(applicationContext)
                    if (screenOn) refreshNow()
                }
                else -> if (screenOn) refreshNow() // đổi ngày / giờ / múi giờ, cắm / rút sạc
            }
        }
    }

    private fun registerCompat(receiver: BroadcastReceiver, filter: IntentFilter) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
    }

    private fun registerTick() {
        if (tickRegistered) return
        registerCompat(tickReceiver, IntentFilter(Intent.ACTION_TIME_TICK))
        tickRegistered = true
    }

    private fun unregisterTick() {
        if (!tickRegistered) return
        try {
            unregisterReceiver(tickReceiver)
        } catch (_: Exception) {
        }
        tickRegistered = false
    }

    private fun setScreen(on: Boolean) {
        screenOn = on
        if (on) {
            registerTick()
            IslandOverlayManager.setScreenOn(true)
            refreshNow()
            refreshWeatherIfNeeded()
        } else {
            unregisterTick()
            IslandOverlayManager.setScreenOn(false)
        }
    }

    /** Tải thời tiết mới chỉ khi dữ liệu đã cũ hơn chu kỳ (an toàn khi gọi nhiều lần). */
    private fun refreshWeatherIfNeeded() {
        serviceScope.launch {
            if (WeatherHelper.refreshIfStale(applicationContext)) {
                FoxWidgetProvider.updateAllWidgets(applicationContext)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        lastNotifKey = statusKey()
        startForeground(NOTIF_ID, buildStatusNotification())

        screenOn = PowerGuard.isScreenOn(this)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(Intent.ACTION_BATTERY_OKAY)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        registerCompat(stateReceiver, filter)
        if (screenOn) {
            registerTick()
            refreshWeatherIfNeeded()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        refreshNow()
        return START_STICKY
    }

    private fun refreshNow() {
        updateNotificationIfChanged()
        FoxWidgetProvider.updateAllWidgets(applicationContext)
    }

    /** Khóa nội dung thông báo: % pin, nhiệt độ làm tròn 0,5°C và ngôn ngữ. Không đổi thì không đăng lại thông báo. */
    private fun statusKey(): String {
        val s = DeviceTelemetryHelper.getBatteryStats(this)
        return "${s.levelPercent}|${Math.round(s.temperatureC * 2f)}|${I18n.lang}"
    }

    private fun updateNotificationIfChanged() {
        val key = statusKey()
        if (key == lastNotifKey) return
        lastNotifKey = key
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildStatusNotification())
    }

    private fun buildStatusNotification(): Notification {
        val stats = DeviceTelemetryHelper.getBatteryStats(this)
        val tempFormatted = String.format(Locale.US, "%.1f°C", stats.temperatureC)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_fox)
            .setContentTitle("FoxWidget Liquid Glass · Pin ${stats.levelPercent}% · $tempFormatted")
            .setContentText(I18n.tr("Kính lỏng quang học, Lịch Việt & Đồng hồ realtime đang hoạt động"))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "FoxWidget Realtime Monitor",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = I18n.tr("Hiển thị % pin, nhiệt độ pin và giữ widget cập nhật đúng giờ")
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterTick()
        try {
            unregisterReceiver(stateReceiver)
        } catch (_: Exception) {
        }
        IslandOverlayManager.remove()
        serviceJob.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    class WeatherSyncWorker(
        appContext: Context,
        workerParams: WorkerParameters
    ) : CoroutineWorker(appContext, workerParams) {
        override suspend fun doWork(): Result {
            // Chỉ tải mạng khi dữ liệu thật sự đã cũ; vẫn làm tươi widget (đề phòng dịch vụ nền bị hệ thống dọn)
            WeatherHelper.refreshIfStale(applicationContext)
            FoxWidgetProvider.updateAllWidgets(applicationContext)
            return Result.success()
        }
    }
}
