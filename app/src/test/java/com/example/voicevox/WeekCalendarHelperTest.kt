package com.example.voicevox

import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class WeekCalendarHelperTest {

    private fun createCal(year: Int, month: Int, day: Int, hour: Int = 12, minute: Int = 0): Calendar {
        return Calendar.getInstance().apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    @Test
    fun getWeekStartCalendar_returnsSundayMidnight() {
        // 2026-12-16 is Wednesday -> week starts on Sunday 2026-12-13
        val wednesday = createCal(2026, Calendar.DECEMBER, 16, 15, 45)
        val start = WeekCalendarHelper.getWeekStartCalendar(wednesday)

        assertEquals(2026, start.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, start.get(Calendar.MONTH))
        assertEquals(13, start.get(Calendar.DAY_OF_MONTH))
        assertEquals(Calendar.SUNDAY, start.get(Calendar.DAY_OF_WEEK))
        assertEquals(0, start.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, start.get(Calendar.MINUTE))
        assertEquals(0, start.get(Calendar.SECOND))
        assertEquals(0, start.get(Calendar.MILLISECOND))

        // Sunday itself stays on same day
        val sunday = createCal(2026, Calendar.DECEMBER, 13, 23, 59)
        val sundayStart = WeekCalendarHelper.getWeekStartCalendar(sunday)
        assertEquals(13, sundayStart.get(Calendar.DAY_OF_MONTH))

        // Saturday goes back 6 days to Sunday
        val saturday = createCal(2026, Calendar.DECEMBER, 19, 8, 0)
        val saturdayStart = WeekCalendarHelper.getWeekStartCalendar(saturday)
        assertEquals(13, saturdayStart.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun generateWeekDays_alwaysReturns7DaysSundayToSaturdayWithTodayHighlight() {
        val today = createCal(2026, Calendar.DECEMBER, 16, 12, 0)
        val days = WeekCalendarHelper.generateWeekDays(today, today)

        assertEquals(7, days.size)
        assertEquals(Calendar.SUNDAY, days[0].dayOfWeek)
        assertEquals(13, days[0].dayOfMonth)
        assertFalse(days[0].isToday)

        assertEquals(Calendar.WEDNESDAY, days[3].dayOfWeek)
        assertEquals(16, days[3].dayOfMonth)
        assertTrue(days[3].isToday)

        assertEquals(Calendar.SATURDAY, days[6].dayOfWeek)
        assertEquals(19, days[6].dayOfMonth)
        assertFalse(days[6].isToday)
    }

    @Test
    fun generateWeekDays_handlesMonthAndYearBoundaries() {
        // 2026-12-30 (Wednesday) -> week is 2026-12-27 (Sun) .. 2027-01-02 (Sat)
        val target = createCal(2026, Calendar.DECEMBER, 30)
        val days = WeekCalendarHelper.generateWeekDays(target, target)

        assertEquals(7, days.size)
        assertEquals(2026, days[0].year)
        assertEquals(Calendar.DECEMBER, days[0].month)
        assertEquals(27, days[0].dayOfMonth)

        assertEquals(2026, days[4].year)
        assertEquals(Calendar.DECEMBER, days[4].month)
        assertEquals(31, days[4].dayOfMonth)

        assertEquals(2027, days[5].year)
        assertEquals(Calendar.JANUARY, days[5].month)
        assertEquals(1, days[5].dayOfMonth)

        assertEquals(2027, days[6].year)
        assertEquals(Calendar.JANUARY, days[6].month)
        assertEquals(2, days[6].dayOfMonth)
    }

    @Test
    fun positionCalculations_areReversibleAcrossWeeksAndYears() {
        val center = 10000
        val baseCal = createCal(2026, Calendar.DECEMBER, 16) // Sun Dec 13 .. Sat Dec 19

        // Same week (Sun through Sat) maps to center
        assertEquals(center, WeekCalendarHelper.getPositionForDate(createCal(2026, Calendar.DECEMBER, 13), center, baseCal))
        assertEquals(center, WeekCalendarHelper.getPositionForDate(createCal(2026, Calendar.DECEMBER, 16), center, baseCal))
        assertEquals(center, WeekCalendarHelper.getPositionForDate(createCal(2026, Calendar.DECEMBER, 19), center, baseCal))

        // Next week (Dec 20 .. Dec 26) -> center + 1
        assertEquals(center + 1, WeekCalendarHelper.getPositionForDate(createCal(2026, Calendar.DECEMBER, 20), center, baseCal))
        // Previous week (Dec 6 .. Dec 12) -> center - 1
        assertEquals(center - 1, WeekCalendarHelper.getPositionForDate(createCal(2026, Calendar.DECEMBER, 12), center, baseCal))
        // Across year boundary (2027-01-03 Sun, 3 weeks after Dec 13) -> center + 3
        assertEquals(center + 3, WeekCalendarHelper.getPositionForDate(createCal(2027, Calendar.JANUARY, 5), center, baseCal))

        // Reverse check
        val weekPlus1 = WeekCalendarHelper.getWeekStartForPosition(center + 1, center, baseCal)
        assertEquals(2026, weekPlus1.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, weekPlus1.get(Calendar.MONTH))
        assertEquals(20, weekPlus1.get(Calendar.DAY_OF_MONTH))

        val weekMinus2 = WeekCalendarHelper.getWeekStartForPosition(center - 2, center, baseCal)
        assertEquals(2026, weekMinus2.get(Calendar.YEAR))
        assertEquals(Calendar.NOVEMBER, weekMinus2.get(Calendar.MONTH))
        assertEquals(29, weekMinus2.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun formatWeekRangeTitle_formatsSameMonthCrossMonthAndCrossYear() {
        val sameMonthDays = WeekCalendarHelper.generateWeekDays(createCal(2026, Calendar.DECEMBER, 16))
        assertEquals("2026年 12/13〜19", WeekCalendarHelper.formatWeekRangeTitle(sameMonthDays))

        val crossMonthDays = WeekCalendarHelper.generateWeekDays(createCal(2026, Calendar.DECEMBER, 2))
        assertEquals("2026年 11/29〜12/5", WeekCalendarHelper.formatWeekRangeTitle(crossMonthDays))

        val crossYearDays = WeekCalendarHelper.generateWeekDays(createCal(2026, Calendar.DECEMBER, 30))
        assertEquals("2026/12/27〜2027/1/2", WeekCalendarHelper.formatWeekRangeTitle(crossYearDays))
    }

    @Test
    fun calculateEventMinutes_computesStartEndAndClampsMidnight() {
        val start = createCal(2026, Calendar.DECEMBER, 28, 18, 15).timeInMillis
        val end = createCal(2026, Calendar.DECEMBER, 28, 23, 15).timeInMillis
        val (s1, e1) = WeekCalendarHelper.calculateEventMinutes(start, end)
        assertEquals(18 * 60 + 15, s1)
        assertEquals(23 * 60 + 15, e1)

        // 終了時刻未指定の場合はデフォルト60分
        val (s2, e2) = WeekCalendarHelper.calculateEventMinutes(start, null)
        assertEquals(18 * 60 + 15, s2)
        assertEquals(19 * 60 + 15, e2)

        // 日跨ぎイベントは当日24:00 (1440分) にクランプ
        val lateStart = createCal(2026, Calendar.DECEMBER, 28, 23, 0).timeInMillis
        val nextDayEnd = createCal(2026, Calendar.DECEMBER, 29, 2, 0).timeInMillis
        val (s3, e3) = WeekCalendarHelper.calculateEventMinutes(lateStart, nextDayEnd)
        assertEquals(23 * 60, s3)
        assertEquals(24 * 60, e3)

        // タスク等 startTimeMillis == 0L の場合は fallbackSortMinutes を開始時刻として利用
        val (s4, e4) = WeekCalendarHelper.calculateEventMinutes(
            startTimeMillis = 0L,
            endTimeMillis = null,
            fallbackSortMinutes = 14L * 60L
        )
        assertEquals(14 * 60, s4)
        assertEquals(15 * 60, e4)
    }

    @Test
    fun resolveOverlapColumns_assignsColumnsForOverlappingEvents() {
        val intervals = listOf(
            "e1" to (9 * 60 to 11 * 60),   // 09:00-11:00
            "e2" to (10 * 60 to 12 * 60),  // 10:00-12:00 (overlaps e1)
            "e3" to (11 * 60 to 12 * 60),  // 11:00-12:00 (fits under e1, overlaps e2)
            "e4" to (15 * 60 to 17 * 60)   // 15:00-17:00 (isolated)
        )

        val layout = WeekCalendarHelper.resolveOverlapColumns(intervals).associateBy { it.eventId }

        assertEquals(0, layout["e1"]!!.columnIndex)
        assertEquals(2, layout["e1"]!!.columnCount)

        assertEquals(1, layout["e2"]!!.columnIndex)
        assertEquals(2, layout["e2"]!!.columnCount)

        assertEquals(0, layout["e3"]!!.columnIndex)
        assertEquals(2, layout["e3"]!!.columnCount)

        assertEquals(0, layout["e4"]!!.columnIndex)
        assertEquals(1, layout["e4"]!!.columnCount)
    }

    @Test
    fun calculateInitialScrollHour_centersAroundEarliestEventOrDefault() {
        assertEquals(8, WeekCalendarHelper.calculateInitialScrollHour(emptyList()))
        assertEquals(8, WeekCalendarHelper.calculateInitialScrollHour(listOf(9 * 60, 14 * 60)))
        assertEquals(13, WeekCalendarHelper.calculateInitialScrollHour(listOf(14 * 60, 18 * 60 + 15)))
        assertEquals(0, WeekCalendarHelper.calculateInitialScrollHour(listOf(30)))
        assertEquals(14, WeekCalendarHelper.calculateInitialScrollHour(listOf(20 * 60)))
    }
}
