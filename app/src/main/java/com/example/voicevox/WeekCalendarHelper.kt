package com.example.voicevox

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.roundToInt

data class WeekDay(
    val year: Int,
    val month: Int, // 0-based: 0 = January, 11 = December
    val dayOfMonth: Int,
    val isToday: Boolean,
    val dayOfWeek: Int, // Calendar.SUNDAY(1) .. Calendar.SATURDAY(7)
    val startOfDayMillis: Long
)

object WeekCalendarHelper {

    const val DAYS_IN_WEEK = 7
    private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L

    /**
     * 指定された日付が属する週の日曜日 00:00:00.000 を返す。
     */
    fun getWeekStartCalendar(date: Calendar): Calendar {
        return (date.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            val daysFromSunday = get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
            add(Calendar.DAY_OF_MONTH, -daysFromSunday)
        }
    }

    /**
     * 指定日を含む週の7日間（日曜〜土曜）を生成する。
     */
    fun generateWeekDays(targetDate: Calendar, today: Calendar = Calendar.getInstance()): List<WeekDay> {
        val cursor = getWeekStartCalendar(targetDate)
        val todayYear = today.get(Calendar.YEAR)
        val todayMonth = today.get(Calendar.MONTH)
        val todayDay = today.get(Calendar.DAY_OF_MONTH)

        val days = ArrayList<WeekDay>(DAYS_IN_WEEK)
        for (i in 0 until DAYS_IN_WEEK) {
            val cellYear = cursor.get(Calendar.YEAR)
            val cellMonth = cursor.get(Calendar.MONTH)
            val cellDay = cursor.get(Calendar.DAY_OF_MONTH)
            val isToday = (cellYear == todayYear && cellMonth == todayMonth && cellDay == todayDay)

            days.add(
                WeekDay(
                    year = cellYear,
                    month = cellMonth,
                    dayOfMonth = cellDay,
                    isToday = isToday,
                    dayOfWeek = cursor.get(Calendar.DAY_OF_WEEK),
                    startOfDayMillis = cursor.timeInMillis
                )
            )
            cursor.add(Calendar.DAY_OF_MONTH, 1)
        }
        return days
    }

    /**
     * ViewPager2 のポジションに対応する週の開始日（日曜日）を算出する。
     */
    fun getWeekStartForPosition(
        position: Int,
        centerPosition: Int,
        baseCal: Calendar = Calendar.getInstance()
    ): Calendar {
        val offsetWeeks = position - centerPosition
        return getWeekStartCalendar(baseCal).apply {
            add(Calendar.WEEK_OF_YEAR, offsetWeeks)
        }
    }

    /**
     * 対象日付に対応する ViewPager2 のポジションを算出する。
     */
    fun getPositionForDate(
        date: Calendar,
        centerPosition: Int,
        baseCal: Calendar = Calendar.getInstance()
    ): Int {
        val baseStart = getWeekStartCalendar(baseCal)
        val targetStart = getWeekStartCalendar(date)
        val baseNoonUtc = toUtcNoonMillis(baseStart)
        val targetNoonUtc = toUtcNoonMillis(targetStart)
        val diffDays = ((targetNoonUtc - baseNoonUtc).toDouble() / MILLIS_PER_DAY).roundToInt()
        return centerPosition + (diffDays / DAYS_IN_WEEK)
    }

    private fun toUtcNoonMillis(cal: Calendar): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH), 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /**
     * 週間表示のヘッダータイトルを整形する。
     * 例: "2026年 12/13〜19", "2026年 11/29〜12/5", "2026/12/27〜2027/1/2"
     */
    fun formatWeekRangeTitle(weekDays: List<WeekDay>): String {
        if (weekDays.isEmpty()) return ""
        val first = weekDays.first()
        val last = weekDays.last()
        val firstMonth = first.month + 1
        val lastMonth = last.month + 1

        return when {
            first.year != last.year -> {
                "${first.year}/$firstMonth/${first.dayOfMonth}〜${last.year}/$lastMonth/${last.dayOfMonth}"
            }
            first.month != last.month -> {
                "${first.year}年 $firstMonth/${first.dayOfMonth}〜$lastMonth/${last.dayOfMonth}"
            }
            else -> {
                "${first.year}年 $firstMonth/${first.dayOfMonth}〜${last.dayOfMonth}"
            }
        }
    }

    fun getDayOfWeekLabel(dayOfWeek: Int): String {
        return when (dayOfWeek) {
            Calendar.SUNDAY -> "日"
            Calendar.MONDAY -> "月"
            Calendar.TUESDAY -> "火"
            Calendar.WEDNESDAY -> "水"
            Calendar.THURSDAY -> "木"
            Calendar.FRIDAY -> "金"
            Calendar.SATURDAY -> "土"
            else -> ""
        }
    }
}
