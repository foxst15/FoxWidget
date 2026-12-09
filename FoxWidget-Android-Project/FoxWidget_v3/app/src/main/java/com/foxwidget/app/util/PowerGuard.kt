package com.foxwidget.app.util

import android.content.Context
import android.os.PowerManager
import com.foxwidget.app.data.PrefsManager

/**
 * Quyết định mức "chi tiêu" pin của app: khi bật Tiết kiệm pin của hệ thống hoặc pin yếu (<= 15% và không sạc),
 * app kéo dài chu kỳ làm mới thời tiết và tắt các hiệu ứng phụ của Dynamic Island.
 */
object PowerGuard {

    fun isScreenOn(ctx: Context): Boolean {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isInteractive
    }

    /** true khi đang ở chế độ tiết kiệm (và người dùng không tắt "Tiết kiệm pin thông minh"). */
    fun isSaving(ctx: Context): Boolean {
        if (!PrefsManager(ctx).smartSaver) return false
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (pm.isPowerSaveMode) return true
        val b = DeviceTelemetryHelper.getBatteryStats(ctx)
        return b.levelPercent in 1..15 && !b.isCharging
    }

    /** Chu kỳ làm mới thời tiết thực tế (phút). */
    fun weatherIntervalMin(ctx: Context): Int {
        val base = PrefsManager(ctx).weatherRefreshMin.coerceIn(15, 240)
        return if (isSaving(ctx)) (base * 2).coerceAtMost(240) else base
    }
}
