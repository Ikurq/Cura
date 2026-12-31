package com.example.voicevox

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnLayout
import androidx.fragment.app.Fragment
import com.example.voicevox.databinding.FragmentWeekPageBinding
import com.example.voicevox.databinding.ItemWeekHeaderDayBinding
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class WeekPageFragment : Fragment() {

    companion object {
        private const val ARG_WEEK_START_MILLIS = "week_start_millis"
        private const val HOURS_IN_DAY = 24
        private const val HOUR_HEIGHT_DP = 48f
        private const val MIN_EVENT_BLOCK_HEIGHT_DP = 22f
        private const val MAX_ALL_DAY_CHIPS_PER_DAY = 3

        private val COLOR_SUNDAY = Color.parseColor("#F43F5E")
        private val COLOR_SATURDAY = Color.parseColor("#38BDF8")
        private val COLOR_TODAY_TEXT = Color.parseColor("#020617")
        private val COLOR_GRID_LINE = Color.parseColor("#1E293B")
        private val COLOR_TODAY_COLUMN_TINT = Color.parseColor("#1238BDF8")
        private val COLOR_NOW_INDICATOR = Color.parseColor("#F43F5E")
        private val COLOR_COMPLETED = Color.parseColor("#10B981")
        private val COLOR_TASK = Color.parseColor("#FBBF24")

        fun newInstance(weekStartMillis: Long): WeekPageFragment = WeekPageFragment().apply {
            arguments = Bundle().apply {
                putLong(ARG_WEEK_START_MILLIS, weekStartMillis)
            }
        }

        private fun applyDayNumberStyle(textView: TextView, day: WeekDay) {
            val ctx = textView.context
            if (day.isToday) {
                textView.setBackgroundResource(R.drawable.bg_today_badge)
                textView.setTextColor(COLOR_TODAY_TEXT)
            } else {
                textView.background = null
                val color = when (day.dayOfWeek) {
                    Calendar.SUNDAY -> COLOR_SUNDAY
                    Calendar.SATURDAY -> COLOR_SATURDAY
                    else -> ContextCompat.getColor(ctx, R.color.text_primary)
                }
                textView.setTextColor(color)
            }
        }

        private fun resolveEventAccentColor(ctx: Context, type: String): Int {
            return when (type) {
                "完了報告" -> COLOR_COMPLETED
                "タスク" -> COLOR_TASK
                else -> ContextCompat.getColor(ctx, R.color.cyber_cyan)
            }
        }
    }

    private var _binding: FragmentWeekPageBinding? = null
    private val binding get() = _binding!!

    private val dayList = mutableListOf<WeekDay>()
    private var hasAutoScrolled = false
    private var renderGeneration = 0

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentWeekPageBinding.inflate(inflater, container, false)
        refreshData()
        return binding.root
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    fun refreshData() {
        val currentBinding = _binding ?: return
        val ctx = context ?: return
        val weekStartMillis = arguments?.getLong(ARG_WEEK_START_MILLIS) ?: return

        val weekStartCal = Calendar.getInstance().apply { timeInMillis = weekStartMillis }
        dayList.clear()
        dayList.addAll(WeekCalendarHelper.generateWeekDays(weekStartCal))

        val parent = parentFragment as? TimetableFragment
        val allDayPerDay = ArrayList<List<TimetableFragment.ScheduleItem>>(WeekCalendarHelper.DAYS_IN_WEEK)
        val timedPerDay = ArrayList<List<TimetableFragment.ScheduleItem>>(WeekCalendarHelper.DAYS_IN_WEEK)

        dayList.forEach { day ->
            val targetCal = Calendar.getInstance().apply { timeInMillis = day.startOfDayMillis }
            val events = parent?.getRawEventsForDate(targetCal) ?: emptyList()
            allDayPerDay.add(events.filter { it.isAllDay })
            timedPerDay.add(events.filter { !it.isAllDay })
        }

        renderWeekHeader(currentBinding, ctx)
        renderAllDayRow(currentBinding, ctx, allDayPerDay)
        renderTimeAxis(currentBinding, ctx)
        renderTimeGrid(currentBinding, ctx, timedPerDay)
    }

    private fun renderWeekHeader(currentBinding: FragmentWeekPageBinding, ctx: Context) {
        val inflater = LayoutInflater.from(ctx)
        currentBinding.weekHeaderDaysLayout.removeAllViews()

        dayList.forEach { day ->
            val cellBinding = ItemWeekHeaderDayBinding.inflate(
                inflater,
                currentBinding.weekHeaderDaysLayout,
                false
            )
            cellBinding.textWeekHeaderDayName.text = WeekCalendarHelper.getDayOfWeekLabel(day.dayOfWeek)
            cellBinding.textWeekHeaderDayName.setTextColor(
                when (day.dayOfWeek) {
                    Calendar.SUNDAY -> COLOR_SUNDAY
                    Calendar.SATURDAY -> COLOR_SATURDAY
                    else -> ContextCompat.getColor(ctx, R.color.text_secondary)
                }
            )
            cellBinding.textWeekHeaderDayName.typeface = if (
                day.dayOfWeek == Calendar.SUNDAY || day.dayOfWeek == Calendar.SATURDAY || day.isToday
            ) {
                Typeface.DEFAULT_BOLD
            } else {
                Typeface.DEFAULT
            }

            cellBinding.textWeekHeaderDayNumber.text = "${day.dayOfMonth}"
            applyDayNumberStyle(cellBinding.textWeekHeaderDayNumber, day)

            cellBinding.root.setOnClickListener {
                (parentFragment as? TimetableFragment)?.onWeekDayClicked(day)
            }
            currentBinding.weekHeaderDaysLayout.addView(cellBinding.root)
        }
    }

    private fun renderAllDayRow(
        currentBinding: FragmentWeekPageBinding,
        ctx: Context,
        allDayPerDay: List<List<TimetableFragment.ScheduleItem>>
    ) {
        val hasAnyAllDay = allDayPerDay.any { it.isNotEmpty() }
        if (!hasAnyAllDay) {
            currentBinding.weekAllDayRow.visibility = View.GONE
            currentBinding.weekAllDayDivider.visibility = View.GONE
            currentBinding.weekAllDayColumnsLayout.removeAllViews()
            return
        }

        currentBinding.weekAllDayRow.visibility = View.VISIBLE
        currentBinding.weekAllDayDivider.visibility = View.VISIBLE
        currentBinding.weekAllDayColumnsLayout.removeAllViews()

        val textPrimary = ContextCompat.getColor(ctx, R.color.text_primary)
        val textTertiary = ContextCompat.getColor(ctx, R.color.text_tertiary)
        val chipMarginPx = dp(ctx, 1f)
        val chipPadH = dp(ctx, 3f)
        val chipPadV = dp(ctx, 2f)
        val chipRadiusPx = dp(ctx, 3f).toFloat()

        dayList.forEachIndexed { dayIndex, day ->
            val colLayout = LinearLayout(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                orientation = LinearLayout.VERTICAL
                setPadding(chipMarginPx, 0, chipMarginPx, 0)
                setOnClickListener {
                    (parentFragment as? TimetableFragment)?.onWeekDayClicked(day)
                }
            }

            val dayEvents = allDayPerDay[dayIndex]
            dayEvents.take(MAX_ALL_DAY_CHIPS_PER_DAY).forEach { event ->
                val accentColor = resolveEventAccentColor(ctx, event.type)
                val chipBg = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = chipRadiusPx
                    setColor(ColorUtils.setAlphaComponent(accentColor, 64))
                    setStroke(dp(ctx, 1f), ColorUtils.setAlphaComponent(accentColor, 180))
                }
                val chipView = TextView(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(ctx, 2f)
                    }
                    text = event.title
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                    setTextColor(textPrimary)
                    typeface = Typeface.DEFAULT_BOLD
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(chipPadH, chipPadV, chipPadH, chipPadV)
                    background = chipBg
                    setOnClickListener { handleEventClick(day, event) }
                    setOnLongClickListener {
                        handleEventLongClick(event)
                        true
                    }
                }
                colLayout.addView(chipView)
            }

            val overflow = dayEvents.size - MAX_ALL_DAY_CHIPS_PER_DAY
            if (overflow > 0) {
                val moreView = TextView(ctx).apply {
                    text = "+$overflow"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                    setTextColor(textTertiary)
                    gravity = Gravity.CENTER_HORIZONTAL
                }
                colLayout.addView(moreView)
            }

            currentBinding.weekAllDayColumnsLayout.addView(colLayout)
        }
    }

    private fun renderTimeAxis(currentBinding: FragmentWeekPageBinding, ctx: Context) {
        val hourHeightPx = dp(ctx, HOUR_HEIGHT_DP)
        val totalHeightPx = hourHeightPx * HOURS_IN_DAY
        val textColor = ContextCompat.getColor(ctx, R.color.text_tertiary)
        val axisView = currentBinding.weekTimeAxisColumn

        axisView.removeAllViews()
        axisView.layoutParams = axisView.layoutParams.apply { height = totalHeightPx }

        val labelOffsetPx = dp(ctx, 6f)
        val rightPaddingPx = dp(ctx, 4f)
        for (hour in 0 until HOURS_IN_DAY) {
            val label = TextView(ctx).apply {
                text = String.format(Locale.US, "%02d:00", hour)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                setTextColor(textColor)
                gravity = Gravity.END
                setPadding(0, 0, rightPaddingPx, 0)
            }
            val topMargin = if (hour == 0) dp(ctx, 2f) else hour * hourHeightPx - labelOffsetPx
            val lp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                this.topMargin = topMargin
            }
            axisView.addView(label, lp)
        }
    }

    private fun renderTimeGrid(
        currentBinding: FragmentWeekPageBinding,
        ctx: Context,
        timedPerDay: List<List<TimetableFragment.ScheduleItem>>
    ) {
        val hourHeightPx = dp(ctx, HOUR_HEIGHT_DP)
        val totalHeightPx = hourHeightPx * HOURS_IN_DAY
        val gridContainer = currentBinding.weekGridContainer

        gridContainer.removeAllViews()
        gridContainer.layoutParams = gridContainer.layoutParams.apply { height = totalHeightPx }

        // 背景の1時間ごとの水平グリッド線
        val lineThicknessPx = dp(ctx, 1f).coerceAtLeast(1)
        for (hour in 0..HOURS_IN_DAY) {
            val line = View(ctx).apply { setBackgroundColor(COLOR_GRID_LINE) }
            val topMargin = if (hour == HOURS_IN_DAY) {
                (totalHeightPx - lineThicknessPx).coerceAtLeast(0)
            } else {
                hour * hourHeightPx
            }
            val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, lineThicknessPx).apply {
                this.topMargin = topMargin
            }
            gridContainer.addView(line, lp)
        }

        // 7日分の縦カラムを横並びに配置
        val columnsRow = LinearLayout(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            orientation = LinearLayout.HORIZONTAL
        }

        val dayColumns = ArrayList<FrameLayout>(WeekCalendarHelper.DAYS_IN_WEEK)
        dayList.forEach { day ->
            val colFrame = FrameLayout(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                if (day.isToday) {
                    setBackgroundColor(COLOR_TODAY_COLUMN_TINT)
                }
                setOnClickListener {
                    (parentFragment as? TimetableFragment)?.onWeekDayClicked(day)
                }
            }
            // 日付カラム境界の縦線
            val verticalDivider = View(ctx).apply { setBackgroundColor(COLOR_GRID_LINE) }
            colFrame.addView(
                verticalDivider,
                FrameLayout.LayoutParams(lineThicknessPx, ViewGroup.LayoutParams.MATCH_PARENT)
            )
            dayColumns.add(colFrame)
            columnsRow.addView(colFrame)
        }
        gridContainer.addView(columnsRow)

        val allStartMinutes = mutableListOf<Int>()
        val positionedByDay = ArrayList<List<Pair<PositionedWeekEvent, TimetableFragment.ScheduleItem>>>(
            WeekCalendarHelper.DAYS_IN_WEEK
        )

        dayList.forEachIndexed { dayIndex, _ ->
            val events = timedPerDay[dayIndex]
            // タスク等は ScheduleItem.id が空文字になり得るため、インデックスを合成キーにして衝突を防ぐ
            val intervals = events.mapIndexed { idx, event ->
                val minutes = WeekCalendarHelper.calculateEventMinutes(
                    startTimeMillis = event.startTimeMillis,
                    endTimeMillis = event.endTimeMillis,
                    fallbackSortMinutes = event.sortTime
                )
                allStartMinutes.add(minutes.first)
                idx.toString() to minutes
            }
            val positioned = WeekCalendarHelper.resolveOverlapColumns(intervals)
            val mapped = positioned.mapNotNull { pos ->
                val idx = pos.eventId.toIntOrNull() ?: return@mapNotNull null
                val event = events.getOrNull(idx) ?: return@mapNotNull null
                pos to event
            }
            positionedByDay.add(mapped)
        }

        // カラム幅が確定したタイミングでイベントブロックと現在時刻ラインを描画
        val currentGen = ++renderGeneration
        gridContainer.doOnLayout { container ->
            if (!isAdded || _binding == null || currentGen != renderGeneration) return@doOnLayout
            val colWidth = container.width / WeekCalendarHelper.DAYS_IN_WEEK
            if (colWidth <= 0) return@doOnLayout

            val sdfTime = SimpleDateFormat("HH:mm", Locale.getDefault())
            val minBlockHeightPx = dp(ctx, MIN_EVENT_BLOCK_HEIGHT_DP)

            dayList.forEachIndexed { dayIndex, day ->
                val colFrame = dayColumns[dayIndex]
                positionedByDay[dayIndex].forEach { (pos, event) ->
                    val blockView = buildEventBlockView(
                        ctx = ctx,
                        day = day,
                        pos = pos,
                        event = event,
                        colWidth = colWidth,
                        hourHeightPx = hourHeightPx,
                        totalHeightPx = totalHeightPx,
                        minBlockHeightPx = minBlockHeightPx,
                        sdfTime = sdfTime
                    )
                    colFrame.addView(blockView)
                }

                if (day.isToday) {
                    addCurrentTimeIndicator(ctx, colFrame, hourHeightPx, totalHeightPx)
                }
            }
        }

        if (!hasAutoScrolled) {
            hasAutoScrolled = true
            val initialHour = WeekCalendarHelper.calculateInitialScrollHour(allStartMinutes)
            currentBinding.weekTimeScrollView.post {
                if (_binding != null) {
                    currentBinding.weekTimeScrollView.scrollTo(0, initialHour * hourHeightPx)
                }
            }
        }
    }

    private fun buildEventBlockView(
        ctx: Context,
        day: WeekDay,
        pos: PositionedWeekEvent,
        event: TimetableFragment.ScheduleItem,
        colWidth: Int,
        hourHeightPx: Int,
        totalHeightPx: Int,
        minBlockHeightPx: Int,
        sdfTime: SimpleDateFormat
    ): View {
        val gapPx = dp(ctx, 1f)
        val innerWidth = (colWidth - gapPx * 2).coerceAtLeast(dp(ctx, 12f))
        val slotWidth = innerWidth / pos.columnCount
        val blockWidth = (slotWidth - gapPx).coerceAtLeast(dp(ctx, 12f))
        val leftMargin = gapPx + slotWidth * pos.columnIndex

        val rawTop = (pos.startMinutes * hourHeightPx / 60f).roundToInt()
        val rawHeight = ((pos.endMinutes - pos.startMinutes) * hourHeightPx / 60f).roundToInt()
        val blockHeight = rawHeight.coerceAtLeast(minBlockHeightPx)
        val clampedTop = rawTop.coerceIn(0, (totalHeightPx - blockHeight).coerceAtLeast(0))

        val accentColor = resolveEventAccentColor(ctx, event.type)
        val textPrimary = ContextCompat.getColor(ctx, R.color.text_primary)

        val bgDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(ctx, 4f).toFloat()
            setColor(ColorUtils.setAlphaComponent(accentColor, 52))
            setStroke(dp(ctx, 1f), ColorUtils.setAlphaComponent(accentColor, 180))
        }

        val blockContainer = LinearLayout(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(blockWidth, blockHeight).apply {
                this.leftMargin = leftMargin
                this.topMargin = clampedTop
            }
            orientation = LinearLayout.HORIZONTAL
            background = bgDrawable
            clipToOutline = true
            setOnClickListener { handleEventClick(day, event) }
            setOnLongClickListener {
                handleEventLongClick(event)
                true
            }
        }

        // 左端のカテゴリカラーアクセントバー
        val accentBar = View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(ctx, 2.5f).coerceAtLeast(2), ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundColor(accentColor)
        }
        blockContainer.addView(accentBar)

        val contentLayout = LinearLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 3f), dp(ctx, 2f), dp(ctx, 2f), dp(ctx, 1f))
        }

        val showTimeLine = pos.columnCount == 1 && blockHeight >= dp(ctx, 34f)
        if (showTimeLine) {
            val timeLabel = if (event.startTimeMillis > 0L) {
                sdfTime.format(Date(event.startTimeMillis))
            } else {
                event.time
            }
            val timeView = TextView(ctx).apply {
                text = timeLabel
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f)
                setTextColor(accentColor)
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            contentLayout.addView(timeView)
        }

        val reservedHeightPx = if (showTimeLine) dp(ctx, 16f) else dp(ctx, 4f)
        val availableLines = ((blockHeight - reservedHeightPx) / dp(ctx, 13f)).coerceIn(1, 6)
        val titleView = TextView(ctx).apply {
            text = event.title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            setTextColor(textPrimary)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = availableLines
            ellipsize = TextUtils.TruncateAt.END
            setLineSpacing(0f, 0.95f)
        }
        contentLayout.addView(titleView)

        blockContainer.addView(contentLayout)
        return blockContainer
    }

    private fun addCurrentTimeIndicator(
        ctx: Context,
        colFrame: FrameLayout,
        hourHeightPx: Int,
        totalHeightPx: Int
    ) {
        val now = Calendar.getInstance()
        val nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val yPx = (nowMinutes * hourHeightPx / 60f).roundToInt().coerceIn(0, (totalHeightPx - dp(ctx, 2f)).coerceAtLeast(0))

        val lineHeightPx = dp(ctx, 2f).coerceAtLeast(2)
        val lineView = View(ctx).apply {
            setBackgroundColor(COLOR_NOW_INDICATOR)
        }
        colFrame.addView(
            lineView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, lineHeightPx).apply {
                topMargin = yPx
            }
        )

        val dotSizePx = dp(ctx, 6f)
        val dotDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(COLOR_NOW_INDICATOR)
        }
        val dotView = View(ctx).apply {
            background = dotDrawable
        }
        colFrame.addView(
            dotView,
            FrameLayout.LayoutParams(dotSizePx, dotSizePx).apply {
                topMargin = (yPx - (dotSizePx - lineHeightPx) / 2).coerceAtLeast(0)
            }
        )
    }

    private fun handleEventClick(day: WeekDay, event: TimetableFragment.ScheduleItem) {
        val parent = parentFragment as? TimetableFragment ?: return
        if (event.isAttendanceTracked) {
            parent.showAttendanceEditDialog(event)
        } else {
            parent.onWeekDayClicked(day)
        }
    }

    private fun handleEventLongClick(event: TimetableFragment.ScheduleItem) {
        val parent = parentFragment as? TimetableFragment ?: return
        if (event.isCustom) {
            parent.showDeleteConfirmDialog(event)
        } else if (event.type == "外部予定") {
            parent.showExternalTrackingDialog(event)
        }
    }

    private fun dp(ctx: Context, value: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            ctx.resources.displayMetrics
        ).roundToInt()
    }
}
