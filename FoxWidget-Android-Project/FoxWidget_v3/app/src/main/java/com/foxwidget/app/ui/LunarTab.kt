package com.foxwidget.app.ui

import android.app.DatePickerDialog
import com.foxwidget.app.util.I18n
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.foxwidget.app.R
import com.foxwidget.app.data.PrefsManager
import com.foxwidget.app.util.CalendarEventsHelper
import com.foxwidget.app.util.CalendarInsights
import com.foxwidget.app.util.MyDays
import com.foxwidget.app.util.VietHolidays
import com.foxwidget.app.util.VietLunarCalendar
import java.util.Calendar
import java.util.Locale

/**
 * Nội dung tab Lịch: chi tiết ngày (Can Chi, tiết khí, pha trăng, giờ hoàng đạo), lịch tháng bấm được,
 * ngày lễ sắp tới + đếm ngược Tết, "Ngày quan trọng của tôi", sự kiện từ Lịch của máy, đổi ngày âm - dương.
 */
class LunarTab(
    private val activity: AppCompatActivity,
    private val host: LinearLayout,
    private val requestCalendarPermission: () -> Unit
) {
    private val ctx: Context = activity
    private val prefs = PrefsManager(ctx)

    private var viewYear = 0
    private var viewMonth = 0
    private var selected: Calendar = Calendar.getInstance()

    private var detailCard: LinearLayout? = null
    private var monthCard: LinearLayout? = null
    private var upcomingCard: LinearLayout? = null
    private var myDaysCard: LinearLayout? = null
    private var eventsCard: LinearLayout? = null
    private var converterResult: TextView? = null

    init {
        val now = Calendar.getInstance()
        viewYear = now.get(Calendar.YEAR)
        viewMonth = now.get(Calendar.MONTH) + 1
    }

    fun refresh() {
        host.removeAllViews()
        detailCard = UiKit.card(ctx, host)
        monthCard = UiKit.card(ctx, host)
        upcomingCard = UiKit.card(ctx, host)
        myDaysCard = UiKit.card(ctx, host)
        eventsCard = UiKit.card(ctx, host)
        val conv = UiKit.card(ctx, host)
        fillDetail()
        fillMonth()
        fillUpcoming()
        fillMyDays()
        fillEvents()
        fillConverter(conv)
    }

    /** Chỉ làm mới những phần phụ thuộc quyền Lịch (sau khi người dùng cấp quyền). */
    fun refreshEvents() = fillEvents()

    private fun sameDay(a: Calendar, b: Calendar) =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

    private fun lunarOf(c: Calendar) = VietLunarCalendar.convertSolar2Lunar(
        c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR)
    )

    // ================================================================ chi tiết ngày

    private fun fillDetail() {
        val card = detailCard ?: return
        card.removeAllViews()
        val sel = selected
        val today = Calendar.getInstance()
        val isToday = sameDay(sel, today)
        val l = lunarOf(sel)

        card.addView(UiKit.label(ctx, if (isToday) I18n.tr("HÔM NAY") else I18n.tr("CHI TIẾT NGÀY")))
        card.addView(
            UiKit.text(
                ctx,
                VietLunarCalendar.formatSolarDateFull(sel) + I18n.tf(" năm {0}", sel.get(Calendar.YEAR)),
                18f, R.color.fox_text, true, 6f
            )
        )
        card.addView(UiKit.text(ctx, VietLunarCalendar.formatLunarDateFull(sel), 14f, R.color.fox_primary, true, 2f))

        // Can Chi
        card.addView(
            UiKit.tileRow(
                ctx,
                UiKit.tile(ctx, I18n.tr("Ngày"), VietLunarCalendar.getDayCanChi(sel)),
                UiKit.tile(ctx, I18n.tr("Tháng"), VietHolidays.monthCanChi(l.year, l.month)),
                UiKit.tile(ctx, I18n.tr("Năm"), VietLunarCalendar.getYearCanChi(l.year)),
                topDp = 12f
            )
        )

        // Ngày lễ
        val holidays = VietHolidays.holidaysOn(sel)
        if (holidays.isNotEmpty()) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = UiKit.lp().apply { topMargin = UiKit.dp(ctx, 10f) }
            }
            holidays.take(3).forEach { h ->
                val bg = if (h.isDayOff) Color.parseColor("#FFE5E0") else UiKit.color(ctx, R.color.fox_tile)
                val fg = if (h.isDayOff) Color.parseColor("#C2412D") else UiKit.color(ctx, R.color.fox_primary)
                row.addView(UiKit.chip(ctx, I18nName(h.name), bg, fg).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = UiKit.dp(ctx, 6f) }
                })
            }
            card.addView(row)
        }

        // Tiết khí
        val next = CalendarInsights.nextTerm(sel)
        card.addView(
            UiKit.tileRow(
                ctx,
                UiKit.tile(ctx, I18n.tr("Tiết khí hiện tại"), CalendarInsights.currentTerm(sel)),
                UiKit.tile(ctx, I18n.tr("Tiết khí kế tiếp"), next.name, I18n.tf("còn {0} ngày", next.daysLeft)),
                topDp = 10f
            )
        )

        // Mặt trăng
        val moon = CalendarInsights.moon(sel)
        val moonRow = UiKit.row(ctx, 12f)
        moonRow.addView(MoonView(ctx).apply {
            phase = moon.phase
            layoutParams = LinearLayout.LayoutParams(UiKit.dp(ctx, 56f), UiKit.dp(ctx, 56f))
        })
        val moonText = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = UiKit.dp(ctx, 12f)
            }
            addView(UiKit.text(ctx, moon.name, 15f, R.color.fox_text, true))
            addView(
                UiKit.text(
                    ctx,
                    String.format(Locale.US, I18n.tr("Độ sáng %d%% · tuổi trăng %.1f ngày"), (moon.illumination * 100).toInt(), moon.ageDays),
                    12.5f, R.color.fox_text_sub, false, 2f
                )
            )
        }
        moonRow.addView(moonText)
        card.addView(moonRow)

        // Giờ hoàng đạo
        card.addView(UiKit.text(ctx, I18n.tr("Giờ hoàng đạo"), 13f, R.color.fox_text, true, 14f))
        val hours = CalendarInsights.goodHours(sel)
        hours.chunked(3).forEach { chunk ->
            val r = UiKit.row(ctx, 6f)
            chunk.forEach { h ->
                r.addView(UiKit.chip(ctx, "${h.chi} ${h.range}", Color.parseColor("#E7F7EE"), Color.parseColor("#12804F")).apply {
                    textSize = 11f
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = UiKit.dp(ctx, 5f)
                    }
                    gravity = Gravity.CENTER
                })
            }
            card.addView(r)
        }

        if (!isToday) {
            card.addView(UiKit.button(ctx, I18n.tr("Về hôm nay"), true) {
                selected = Calendar.getInstance()
                viewYear = selected.get(Calendar.YEAR)
                viewMonth = selected.get(Calendar.MONTH) + 1
                fillDetail(); fillMonth()
            })
        }
    }

    private fun I18nName(vi: String) = com.foxwidget.app.util.I18n.tr(vi)

    // ================================================================ lịch tháng

    private fun fillMonth() {
        val card = monthCard ?: return
        card.removeAllViews()
        card.addView(UiKit.label(ctx, I18n.tr("LỊCH THÁNG")))

        val head = UiKit.row(ctx, 8f)
        head.addView(UiKit.smallButton(ctx, "‹") { shiftMonth(-1) })
        head.addView(TextView(ctx).apply {
            text = I18n.tf("Tháng {0} · {1}", viewMonth, viewYear)
            if (com.foxwidget.app.util.I18n.isEnglish) {
                text = "${VietLunarCalendar.EN_MONTHS[viewMonth - 1]} · $viewYear"
            }
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(UiKit.color(ctx, R.color.fox_text))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        head.addView(UiKit.smallButton(ctx, "›") { shiftMonth(1) })
        card.addView(head)

        val mondayFirst = prefs.calendarWeekStartMonday
        val labels = if (mondayFirst) listOf("T2", "T3", "T4", "T5", "T6", "T7", "CN")
        else listOf("CN", "T2", "T3", "T4", "T5", "T6", "T7")
        val hdr = UiKit.row(ctx, 10f)
        labels.forEach { t ->
            hdr.addView(TextView(ctx).apply {
                text = com.foxwidget.app.util.I18n.tr(t)
                textSize = 11.5f
                gravity = Gravity.CENTER
                setTextColor(if (t == "CN") Color.parseColor("#D64545") else UiKit.color(ctx, R.color.fox_text_sub))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
        }
        card.addView(hdr)

        val first = Calendar.getInstance().apply { clear(); set(viewYear, viewMonth - 1, 1, 12, 0, 0) }
        val dow = first.get(Calendar.DAY_OF_WEEK)
        val offset = if (mondayFirst) (dow + 5) % 7 else dow - 1
        val days = first.getActualMaximum(Calendar.DAY_OF_MONTH)
        val rows = (offset + days + 6) / 7
        val today = Calendar.getInstance()

        for (r in 0 until rows) {
            val line = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = UiKit.lp(h = UiKit.dp(ctx, 50f)).apply { topMargin = UiKit.dp(ctx, 2f) }
            }
            for (c in 0 until 7) {
                val day = r * 7 + c - offset + 1
                val cell = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                        marginStart = UiKit.dp(ctx, 1f); marginEnd = UiKit.dp(ctx, 1f)
                    }
                }
                if (day in 1..days) {
                    val date = Calendar.getInstance().apply { clear(); set(viewYear, viewMonth - 1, day, 12, 0, 0) }
                    val isToday = sameDay(date, today)
                    val isSel = sameDay(date, selected)
                    val l = lunarOf(date)
                    val hol = VietHolidays.holidaysOn(date)
                    val isSunday = date.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY

                    cell.background = GradientDrawable().apply {
                        cornerRadius = UiKit.dp(ctx, 14f).toFloat()
                        when {
                            isToday -> setColor(UiKit.color(ctx, R.color.fox_primary))
                            isSel -> {
                                setColor(UiKit.color(ctx, R.color.fox_tile))
                                setStroke(UiKit.dp(ctx, 1.5f), UiKit.color(ctx, R.color.fox_primary))
                            }
                            else -> setColor(Color.TRANSPARENT)
                        }
                    }
                    cell.addView(TextView(ctx).apply {
                        text = day.toString()
                        textSize = 15f
                        gravity = Gravity.CENTER
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                        setTextColor(
                            when {
                                isToday -> Color.WHITE
                                isSunday -> Color.parseColor("#D64545")
                                else -> UiKit.color(ctx, R.color.fox_text)
                            }
                        )
                    })
                    cell.addView(TextView(ctx).apply {
                        text = if (l.day == 1) "1/${l.month}" else l.day.toString()
                        textSize = 9.5f
                        gravity = Gravity.CENTER
                        setTextColor(
                            when {
                                isToday -> Color.parseColor("#E4DAFF")
                                hol.isNotEmpty() -> UiKit.color(ctx, R.color.fox_warn)
                                else -> UiKit.color(ctx, R.color.fox_text_sub)
                            }
                        )
                        if (hol.isNotEmpty()) setTypeface(typeface, android.graphics.Typeface.BOLD)
                    })
                    cell.setOnClickListener {
                        selected = date
                        fillDetail(); fillMonth()
                    }
                }
                line.addView(cell)
            }
            card.addView(line)
        }

        val actions = UiKit.row(ctx, 8f)
        actions.addView(UiKit.smallButton(ctx, I18n.tr("Hôm nay"), true) {
            selected = Calendar.getInstance()
            viewYear = selected.get(Calendar.YEAR)
            viewMonth = selected.get(Calendar.MONTH) + 1
            fillDetail(); fillMonth()
        })
        card.addView(actions)
    }

    private fun shiftMonth(delta: Int) {
        viewMonth += delta
        if (viewMonth < 1) { viewMonth = 12; viewYear-- }
        if (viewMonth > 12) { viewMonth = 1; viewYear++ }
        fillMonth()
    }

    // ================================================================ ngày lễ sắp tới + đếm ngược Tết

    private fun fillUpcoming() {
        val card = upcomingCard ?: return
        card.removeAllViews()
        card.addView(UiKit.label(ctx, I18n.tr("NGÀY LỄ SẮP TỚI")))
        val now = Calendar.getInstance()

        CalendarInsights.daysUntilHoliday(now, I18n.tr("Tết Nguyên Đán"))?.let { (days, date) ->
            val box = UiKit.row(ctx, 10f).apply {
                setBackgroundResource(R.drawable.bg_hero_card)
                setPadding(UiKit.dp(ctx, 16f), UiKit.dp(ctx, 14f), UiKit.dp(ctx, 16f), UiKit.dp(ctx, 14f))
            }
            box.addView(TextView(ctx).apply {
                text = days.toString()
                textSize = 38f
                setTextColor(Color.WHITE)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = UiKit.dp(ctx, 14f)
                }
            }
            col.addView(TextView(ctx).apply {
                text = if (days == 0) I18n.tr("Hôm nay là Tết Nguyên Đán!") else I18n.tr("ngày nữa đến Tết Nguyên Đán")
                textSize = 14f
                setTextColor(Color.WHITE)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            col.addView(TextView(ctx).apply {
                text = fmtDate(date)
                textSize = 12f
                setTextColor(Color.parseColor("#E4DAFF"))
            })
            box.addView(col)
            card.addView(box)
        }

        val list = CalendarInsights.upcomingHolidays(now, 7)
        list.forEach { u ->
            val r = UiKit.row(ctx, 10f)
            r.addView(TextView(ctx).apply {
                text = fmtShort(u.date)
                textSize = 13f
                setTextColor(UiKit.color(ctx, R.color.fox_primary))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(UiKit.dp(ctx, 62f), ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            val mid = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            mid.addView(UiKit.text(ctx, I18nName(u.name), 14f, R.color.fox_text, true))
            mid.addView(UiKit.text(ctx, VietLunarCalendar.getVietnameseDayOfWeek(u.date) + if (u.dayOff) I18n.tr(" · Nghỉ lễ") else "", 11.5f, R.color.fox_text_sub))
            r.addView(mid)
            r.addView(TextView(ctx).apply {
                text = when (u.daysLeft) {
                    0 -> I18n.tr("Hôm nay")
                    1 -> I18n.tr("Ngày mai")
                    else -> I18n.tf("{0} ngày", u.daysLeft)
                }
                textSize = 12.5f
                setTextColor(UiKit.color(ctx, R.color.fox_text_sub))
            })
            card.addView(r)
        }
    }

    private fun fmtShort(c: Calendar) =
        String.format(Locale.US, "%02d/%02d", c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1)

    private fun fmtDate(c: Calendar) = VietLunarCalendar.formatSolarDateFull(c) + I18n.tf(" năm {0}", c.get(Calendar.YEAR))

    // ================================================================ ngày quan trọng của tôi

    private fun fillMyDays() {
        val card = myDaysCard ?: return
        card.removeAllViews()
        card.addView(UiKit.label(ctx, I18n.tr("NGÀY QUAN TRỌNG CỦA TÔI")))
        val now = Calendar.getInstance()
        val items = MyDays.load(ctx).mapNotNull { e ->
            MyDays.nextOccurrence(e, now)?.let { Triple(e, it, CalendarInsights.daysBetween(now, it)) }
        }.sortedBy { it.third }

        if (items.isEmpty()) {
            card.addView(
                UiKit.text(
                    ctx,
                    I18n.tr("Thêm sinh nhật, ngày giỗ, kỷ niệm... theo dương lịch hoặc âm lịch. App sẽ đếm ngược số ngày còn lại cho bạn."),
                    13f, R.color.fox_text_sub, false, 8f
                )
            )
        }
        items.forEach { (e, date, left) ->
            val r = UiKit.row(ctx, 10f).apply {
                setBackgroundResource(R.drawable.bg_row_plain)
                setPadding(UiKit.dp(ctx, 12f), UiKit.dp(ctx, 10f), UiKit.dp(ctx, 12f), UiKit.dp(ctx, 10f))
            }
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(UiKit.text(ctx, e.name, 14.5f, R.color.fox_text, true))
            val kind = if (e.lunar) I18n.tf("Âm lịch {0}/{1}", e.day, e.month) else I18n.tf("Dương lịch {0}/{1}", e.day, e.month)
            col.addView(UiKit.text(ctx, "$kind · ${fmtShort(date)}/${date.get(Calendar.YEAR)}", 12f, R.color.fox_text_sub, false, 1f))
            r.addView(col)
            r.addView(TextView(ctx).apply {
                text = if (left == 0) I18n.tr("Hôm nay!") else I18n.tf("còn {0} ngày", left)
                textSize = 13f
                setTextColor(if (left <= 7) UiKit.color(ctx, R.color.fox_warn) else UiKit.color(ctx, R.color.fox_primary))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, 0, UiKit.dp(ctx, 10f), 0)
            })
            r.addView(UiKit.smallButton(ctx, I18n.tr("Xóa")) { confirmDelete(e) })
            card.addView(r)
        }
        card.addView(UiKit.button(ctx, I18n.tr("Thêm ngày quan trọng"), true) { showAddDialog() })
    }

    private fun confirmDelete(e: MyDays.Entry) {
        AlertDialog.Builder(ctx)
            .setTitle(I18n.tf("Xóa \"{0}\"?", e.name))
            .setPositiveButton(I18n.tr("Xóa")) { _, _ -> MyDays.remove(ctx, e.id); fillMyDays() }
            .setNegativeButton(I18n.tr("Hủy"), null)
            .show()
    }

    private fun numberPicker(min: Int, max: Int, value: Int) = NumberPicker(ctx).apply {
        minValue = min; maxValue = max; this.value = value
        wrapSelectorWheel = true
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }

    private fun showAddDialog() {
        val today = Calendar.getInstance()
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(ctx, 20f), UiKit.dp(ctx, 8f), UiKit.dp(ctx, 20f), 0)
        }
        val name = EditText(ctx).apply { hint = I18n.tr("Tên sự kiện (ví dụ: Giỗ ông nội, Sinh nhật mẹ)"); setSingleLine() }
        box.addView(name)
        val group = RadioGroup(ctx).apply { orientation = RadioGroup.HORIZONTAL }
        val rSolar = RadioButton(ctx).apply { id = View.generateViewId(); text = I18n.tr("Dương lịch") }
        val rLunar = RadioButton(ctx).apply { id = View.generateViewId(); text = I18n.tr("Âm lịch") }
        group.addView(rSolar); group.addView(rLunar)
        rSolar.isChecked = true
        box.addView(group)
        val pickers = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val day = numberPicker(1, 31, today.get(Calendar.DAY_OF_MONTH))
        val month = numberPicker(1, 12, today.get(Calendar.MONTH) + 1)
        pickers.addView(day); pickers.addView(month)
        box.addView(TextView(ctx).apply { text = I18n.tr("Ngày · Tháng"); textSize = 12f })
        box.addView(pickers)

        AlertDialog.Builder(ctx)
            .setTitle(I18n.tr("Thêm ngày quan trọng"))
            .setView(box)
            .setPositiveButton(I18n.tr("Lưu")) { _, _ ->
                val n = name.text.toString().trim()
                if (n.isEmpty()) return@setPositiveButton
                MyDays.add(ctx, n, rLunar.isChecked, day.value, month.value)
                fillMyDays()
            }
            .setNegativeButton(I18n.tr("Hủy"), null)
            .show()
    }

    // ================================================================ sự kiện từ Lịch của máy

    private fun fillEvents() {
        val card = eventsCard ?: return
        card.removeAllViews()
        card.addView(UiKit.label(ctx, I18n.tr("SỰ KIỆN TỪ LỊCH CỦA MÁY")))
        if (!CalendarEventsHelper.hasPermission(ctx)) {
            card.addView(
                UiKit.text(
                    ctx,
                    I18n.tr("Cấp quyền đọc Lịch để xem các sự kiện, cuộc họp sắp tới của bạn ngay tại đây."),
                    13f, R.color.fox_text_sub, false, 8f
                )
            )
            card.addView(UiKit.button(ctx, I18n.tr("Cấp quyền Lịch"), true) { requestCalendarPermission() })
            return
        }
        val events = CalendarEventsHelper.upcoming(ctx, 7, 6)
        if (events.isEmpty()) {
            card.addView(UiKit.text(ctx, I18n.tr("Không có sự kiện nào trong 7 ngày tới."), 13f, R.color.fox_text_sub, false, 8f))
            return
        }
        events.forEach { e ->
            card.addView(UiKit.text(ctx, CalendarEventsHelper.format(e), 14f, R.color.fox_text, false, 8f))
        }
    }

    // ================================================================ đổi ngày âm - dương

    private fun fillConverter(card: LinearLayout) {
        card.addView(UiKit.label(ctx, I18n.tr("ĐỔI NGÀY ÂM ↔ DƯƠNG")))
        val result = UiKit.text(ctx, I18n.tr("Chọn một kiểu đổi bên dưới."), 13.5f, R.color.fox_text_sub, false, 8f)
        converterResult = result
        card.addView(result)

        card.addView(UiKit.button(ctx, I18n.tr("Dương lịch → Âm lịch")) {
            val now = Calendar.getInstance()
            DatePickerDialog(ctx, { _, y, m, d ->
                val l = VietLunarCalendar.convertSolar2Lunar(d, m + 1, y)
                val leap = if (l.isLeap) I18n.tr(" (nhuận)") else ""
                result.text = I18n.tf("Dương lịch {0}/{1}/{2} = Âm lịch {3}/{4}{5} năm {6} ({7})", d, m + 1, y, l.day, l.month, leap, VietLunarCalendar.getYearCanChi(l.year), l.year)
                result.setTextColor(UiKit.color(ctx, R.color.fox_text))
            }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)).show()
        })

        card.addView(UiKit.button(ctx, I18n.tr("Âm lịch → Dương lịch")) {
            val l = lunarOf(Calendar.getInstance())
            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(UiKit.dp(ctx, 20f), UiKit.dp(ctx, 8f), UiKit.dp(ctx, 20f), 0)
            }
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            val day = numberPicker(1, 30, l.day)
            val month = numberPicker(1, 12, l.month)
            val year = numberPicker(1900, 2100, l.year)
            row.addView(day); row.addView(month); row.addView(year)
            box.addView(TextView(ctx).apply { text = I18n.tr("Ngày · Tháng · Năm (âm lịch)"); textSize = 12f })
            box.addView(row)
            val leap = CheckBox(ctx).apply { text = I18n.tr("Tháng nhuận") }
            box.addView(leap)
            AlertDialog.Builder(ctx)
                .setTitle(I18n.tr("Đổi âm lịch sang dương lịch"))
                .setView(box)
                .setPositiveButton(I18n.tr("Đổi")) { _, _ ->
                    val s = CalendarInsights.solarFromLunar(day.value, month.value, year.value, leap.isChecked)
                    if (s == null) {
                        result.text = I18n.tr("Không có ngày âm lịch này (tháng thiếu không có ngày 30, hoặc năm đó không nhuận tháng này).")
                    } else {
                        result.text = I18n.tf("Âm lịch {0}/{1}/{2} = {3}", day.value, month.value, year.value, fmtDate(s))
                    }
                    result.setTextColor(UiKit.color(ctx, R.color.fox_text))
                }
                .setNegativeButton(I18n.tr("Hủy"), null)
                .show()
        })
    }
}
