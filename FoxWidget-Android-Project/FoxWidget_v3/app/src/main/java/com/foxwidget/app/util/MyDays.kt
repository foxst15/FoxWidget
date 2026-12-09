package com.foxwidget.app.util

import android.content.Context
import com.foxwidget.app.data.PrefsManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** "Ngày quan trọng của tôi": sinh nhật, giỗ, kỷ niệm... lặp lại hằng năm theo dương lịch hoặc âm lịch. */
object MyDays {

    class Entry(val id: Long, val name: String, val lunar: Boolean, val day: Int, val month: Int)

    fun load(context: Context): MutableList<Entry> {
        val raw = PrefsManager(context).myDaysJson
        val out = mutableListOf<Entry>()
        if (raw.isBlank()) return out
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out += Entry(o.optLong("id"), o.optString("n"), o.optBoolean("l"), o.optInt("d"), o.optInt("m"))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun save(context: Context, list: List<Entry>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("n", it.name).put("l", it.lunar).put("d", it.day).put("m", it.month))
        }
        PrefsManager(context).myDaysJson = arr.toString()
    }

    fun add(context: Context, name: String, lunar: Boolean, day: Int, month: Int) {
        val list = load(context)
        list += Entry(System.currentTimeMillis(), name, lunar, day, month)
        save(context, list)
    }

    fun remove(context: Context, id: Long) {
        save(context, load(context).filter { it.id != id })
    }

    /** Ngày (dương lịch) kế tiếp của sự kiện, tính từ [from]. */
    fun nextOccurrence(e: Entry, from: Calendar): Calendar? {
        if (!e.lunar) {
            for (add in 0..8) {
                val year = from.get(Calendar.YEAR) + add
                val c = Calendar.getInstance().apply {
                    clear(); isLenient = false
                }
                try {
                    c.set(year, e.month - 1, e.day, 12, 0, 0)
                    val ok = c.get(Calendar.DAY_OF_MONTH) == e.day // ném lỗi nếu ngày không hợp lệ (29/2 năm thường)
                    if (ok && CalendarInsights.daysBetween(from, c) >= 0) return c
                } catch (_: Exception) {
                }
            }
            return null
        }
        val c = from.clone() as Calendar
        for (i in 0..800) {
            val l = VietLunarCalendar.convertSolar2Lunar(
                c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR)
            )
            if (!l.isLeap && l.day == e.day && l.month == e.month) return c.clone() as Calendar
            c.add(Calendar.DAY_OF_MONTH, 1)
        }
        return null
    }
}
