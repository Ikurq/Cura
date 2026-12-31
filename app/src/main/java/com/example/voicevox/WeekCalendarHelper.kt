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

data class PositionedWeekEvent(
    val eventId: String,
    val startMinutes: Int,
    val endMinutes: Int,
    val columnIndex: Int,
    val columnCount: Int
)

object WeekCalendarHelper {

    const val DAYS_IN_WEEK = 7
    const val MINUTES_IN_DAY = 24 * 60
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

    /**
     * 開始・終了時刻（ミリ秒）またはソート用分数から、当日0時起点の (開始分, 終了分) を算出する。
     */
    fun calculateEventMinutes(
        startTimeMillis: Long,
        endTimeMillis: Long?,
        fallbackSortMinutes: Long = 0L,
        defaultDurationMinutes: Int = 60,
        minDurationMinutes: Int = 30,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Pair<Int, Int> {
        val startMinutes = if (startTimeMillis > 0L) {
            val cal = Calendar.getInstance(timeZone).apply { timeInMillis = startTimeMillis }
            cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        } else {
            fallbackSortMinutes.toInt().coerceIn(0, MINUTES_IN_DAY - 1)
        }

        val durationMinutes = if (startTimeMillis > 0L && endTimeMillis != null && endTimeMillis > startTimeMillis) {
            ((endTimeMillis - startTimeMillis) / 60_000L).toInt().coerceAtLeast(minDurationMinutes)
        } else {
            defaultDurationMinutes
        }

        val endMinutes = (startMinutes + durationMinutes).coerceAtMost(MINUTES_IN_DAY)
        return startMinutes to endMinutes
    }

    /**
     * 同一日内で時間が重なり合う予定を、Googleカレンダー方式で横分割レイアウトに割り当てる。
     */
    fun resolveOverlapColumns(
        intervals: List<Pair<String, Pair<Int, Int>>>
    ): List<PositionedWeekEvent> {
        if (intervals.isEmpty()) return emptyList()

        val sorted = intervals.sortedWith(
            compareBy<Pair<String, Pair<Int, Int>>> { it.second.first }
                .thenByDescending { it.second.second - it.second.first }
        )

        val result = mutableListOf<PositionedWeekEvent>()
        var cluster = mutableListOf<Pair<String, Pair<Int, Int>>>()
        var clusterMaxEnd = -1

        fun flushCluster(items: List<Pair<String, Pair<Int, Int>>>) {
            val columnEndTimes = mutableListOf<Int>()
            val assigned = mutableListOf<Pair<Pair<String, Pair<Int, Int>>, Int>>()

            for (item in items) {
                val start = item.second.first
                val end = item.second.second
                var placedCol = -1
                for (col in columnEndTimes.indices) {
                    if (columnEndTimes[col] <= start) {
                        placedCol = col
                        columnEndTimes[col] = end
                        break
                    }
                }
                if (placedCol == -1) {
                    placedCol = columnEndTimes.size
                    columnEndTimes.add(end)
                }
                assigned.add(item to placedCol)
            }

            val totalCols = columnEndTimes.size.coerceAtLeast(1)
            for ((item, col) in assigned) {
                result.add(
                    PositionedWeekEvent(
                        eventId = item.first,
                        startMinutes = item.second.first,
                        endMinutes = item.second.second,
                        columnIndex = col,
                        columnCount = totalCols
                    )
                )
            }
        }

        for (item in sorted) {
            val start = item.second.first
            val end = item.second.second
            if (cluster.isNotEmpty() && start >= clusterMaxEnd) {
                flushCluster(cluster)
                cluster = mutableListOf()
                clusterMaxEnd = -1
            }
            cluster.add(item)
            if (end > clusterMaxEnd) {
                clusterMaxEnd = end
            }
        }
        if (cluster.isNotEmpty()) {
            flushCluster(cluster)
        }

        return result
    }

    /**
     * 週間タイムグリッドの初期スクロール開始時刻（時）を算出する。
     */
    fun calculateInitialScrollHour(startMinutesList: List<Int>, defaultHour: Int = 8): Int {
        val earliest = startMinutesList.minOrNull() ?: return defaultHour
        return ((earliest / 60) - 1).coerceIn(0, 14)
    }
}
