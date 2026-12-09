package com.foxwidget.app.util

import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Các phép tính lịch nâng cao: tiết khí, pha trăng, giờ hoàng đạo, ngày lễ sắp tới, đổi âm lịch sang dương lịch.
 * Tất cả tính offline, không cần mạng.
 */
object CalendarInsights {

    // ---------------------------------------------------------------- tiết khí (24 tiết, mỗi tiết 15° kinh độ mặt trời)

    private val TERMS = arrayOf(
        "Xuân phân", "Thanh minh", "Cốc vũ", "Lập hạ", "Tiểu mãn", "Mang chủng",
        "Hạ chí", "Tiểu thử", "Đại thử", "Lập thu", "Xử thử", "Bạch lộ",
        "Thu phân", "Hàn lộ", "Sương giáng", "Lập đông", "Tiểu tuyết", "Đại tuyết",
        "Đông chí", "Tiểu hàn", "Đại hàn", "Lập xuân", "Vũ thủy", "Kinh trập"
    )

    private fun jdn(d: Int, m: Int, y: Int): Int {
        val a = (14 - m) / 12
        val y2 = y + 4800 - a
        val m2 = m + 12 * a - 3
        return d + (153 * m2 + 2) / 5 + 365 * y2 + y2 / 4 - y2 / 100 + y2 / 400 - 32045
    }

    /** Julian Day lúc 12:00 giờ Việt Nam (UTC+7) của ngày đã cho. */
    private fun jdNoonVn(cal: Calendar): Double =
        jdn(cal.get(Calendar.DAY_OF_MONTH), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.YEAR)) - 7.0 / 24.0

    private fun sunLongitudeDeg(jd: Double): Double {
        val t = (jd - 2451545.0) / 36525.0
        val l0 = 280.46646 + 36000.76983 * t + 0.0003032 * t * t
        val m = Math.toRadians(357.52911 + 35999.05029 * t - 0.0001537 * t * t)
        val c = (1.914602 - 0.004817 * t - 0.000014 * t * t) * sin(m) +
            (0.019993 - 0.000101 * t) * sin(2 * m) + 0.000289 * sin(3 * m)
        val omega = Math.toRadians(125.04 - 1934.136 * t)
        var lambda = l0 + c - 0.00569 - 0.00478 * sin(omega)
        lambda %= 360.0
        if (lambda < 0) lambda += 360.0
        return lambda
    }

    private fun termIndex(cal: Calendar): Int = (floor(sunLongitudeDeg(jdNoonVn(cal)) / 15.0).toInt()) % 24

    fun currentTerm(cal: Calendar): String = I18n.tr(TERMS[termIndex(cal)])

    class NextTerm(val name: String, val date: Calendar, val daysLeft: Int)

    /** Tiết khí kế tiếp và số ngày còn lại. */
    fun nextTerm(cal: Calendar): NextTerm {
        val cur = termIndex(cal)
        val c = cal.clone() as Calendar
        for (i in 1..25) {
            c.add(Calendar.DAY_OF_MONTH, 1)
            val idx = termIndex(c)
            if (idx != cur) return NextTerm(I18n.tr(TERMS[idx]), c.clone() as Calendar, i)
        }
        return NextTerm(I18n.tr(TERMS[(cur + 1) % 24]), c, 15)
    }

    // ---------------------------------------------------------------- pha trăng

    class Moon(val phase: Double, val illumination: Double, val name: String, val ageDays: Double)

    fun moon(cal: Calendar): Moon {
        val synodic = 29.530588853
        val jd = jdNoonVn(cal)
        var age = (jd - 2451550.1) % synodic
        if (age < 0) age += synodic
        val phase = age / synodic
        val illum = (1.0 - cos(2.0 * PI * phase)) / 2.0
        val name = when {
            age < 1.0 || age >= 28.5 -> "Trăng mới"
            age < 6.4 -> "Trăng lưỡi liềm non"
            age < 8.4 -> "Bán nguyệt đầu tháng"
            age < 13.8 -> "Trăng gần tròn (đang đầy)"
            age < 15.8 -> "Trăng tròn"
            age < 20.8 -> "Trăng gần tròn (đang khuyết)"
            age < 22.8 -> "Bán nguyệt cuối tháng"
            else -> "Trăng lưỡi liềm tàn"
        }
        return Moon(phase, illum, I18n.tr(name), age)
    }

    // ---------------------------------------------------------------- giờ hoàng đạo

    private val CHI = arrayOf("Tý", "Sửu", "Dần", "Mão", "Thìn", "Tỵ", "Ngọ", "Mùi", "Thân", "Dậu", "Tuất", "Hợi")
    private val HOUR_RANGE = arrayOf(
        "23:00–01:00", "01:00–03:00", "03:00–05:00", "05:00–07:00", "07:00–09:00", "09:00–11:00",
        "11:00–13:00", "13:00–15:00", "15:00–17:00", "17:00–19:00", "19:00–21:00", "21:00–23:00"
    )
    private val GOOD = arrayOf(
        intArrayOf(0, 1, 3, 6, 8, 9),     // ngày Tý / Ngọ
        intArrayOf(2, 3, 5, 8, 10, 11),   // ngày Sửu / Mùi
        intArrayOf(0, 1, 4, 5, 7, 10),    // ngày Dần / Thân
        intArrayOf(0, 2, 3, 6, 7, 9),     // ngày Mão / Dậu
        intArrayOf(2, 4, 5, 8, 9, 11),    // ngày Thìn / Tuất
        intArrayOf(1, 4, 6, 7, 10, 11)    // ngày Tỵ / Hợi
    )

    class GoodHour(val chi: String, val range: String)

    fun goodHours(cal: Calendar): List<GoodHour> {
        val dayChi = VietLunarCalendar.getDayCanChi(cal).substringAfterLast(' ')
        val idx = CHI.indexOf(dayChi).let { if (it < 0) 0 else it }
        return GOOD[idx % 6].map { GoodHour(CHI[it], HOUR_RANGE[it]) }
    }

    // ---------------------------------------------------------------- ngày lễ sắp tới

    class Upcoming(val name: String, val date: Calendar, val daysLeft: Int, val dayOff: Boolean)

    fun upcomingHolidays(from: Calendar, limit: Int = 8, horizonDays: Int = 400): List<Upcoming> {
        val out = mutableListOf<Upcoming>()
        val c = from.clone() as Calendar
        for (i in 0..horizonDays) {
            for (h in VietHolidays.holidaysOn(c)) {
                if (h.isDayOff || (h.name != "Rằm" && h.name != "Mùng 1 âm lịch")) {
                    out += Upcoming(h.name, c.clone() as Calendar, i, h.isDayOff)
                }
            }
            if (out.size >= limit) break
            c.add(Calendar.DAY_OF_MONTH, 1)
        }
        return out
    }

    /** Số ngày còn lại đến lần xuất hiện kế tiếp của một ngày lễ theo tên (ví dụ "Tết Nguyên Đán"). */
    fun daysUntilHoliday(from: Calendar, name: String, horizonDays: Int = 400): Pair<Int, Calendar>? {
        val c = from.clone() as Calendar
        for (i in 0..horizonDays) {
            if (VietHolidays.holidaysOn(c).any { it.name == name }) return Pair(i, c.clone() as Calendar)
            c.add(Calendar.DAY_OF_MONTH, 1)
        }
        return null
    }

    // ---------------------------------------------------------------- đổi ngày

    /** Âm lịch -> dương lịch (null nếu ngày âm lịch đó không tồn tại, ví dụ tháng thiếu không có ngày 30). */
    fun solarFromLunar(day: Int, month: Int, lunarYear: Int, leap: Boolean): Calendar? {
        val c = Calendar.getInstance().apply {
            clear(); set(lunarYear, Calendar.JANUARY, 1, 12, 0, 0)
        }
        for (i in 0..420) {
            val l = VietLunarCalendar.convertSolar2Lunar(
                c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR)
            )
            if (l.year == lunarYear && l.month == month && l.day == day && l.isLeap == leap) return c.clone() as Calendar
            c.add(Calendar.DAY_OF_MONTH, 1)
        }
        return null
    }

    fun daysBetween(from: Calendar, to: Calendar): Int {
        fun n(c: Calendar) = jdn(c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR))
        return n(to) - n(from)
    }
}
