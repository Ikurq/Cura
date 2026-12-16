package com.example.voicevox

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.voicevox.databinding.ItemWeekDayRowBinding
import com.example.voicevox.databinding.ItemWeekEventRowBinding
import com.example.voicevox.databinding.ItemWeekStripDayBinding
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class WeekPageFragment : Fragment() {

    companion object {
        private const val ARG_WEEK_START_MILLIS = "week_start_millis"

        fun newInstance(weekStartMillis: Long): WeekPageFragment = WeekPageFragment().apply {
            arguments = Bundle().apply {
                putLong(ARG_WEEK_START_MILLIS, weekStartMillis)
            }
        }

        private fun applyDayNumberStyle(textView: TextView, day: WeekDay) {
            val ctx = textView.context
            if (day.isToday) {
                textView.setBackgroundResource(R.drawable.bg_today_badge)
                textView.setTextColor(Color.parseColor("#020617"))
            } else {
                textView.background = null
                val color = when (day.dayOfWeek) {
                    Calendar.SUNDAY -> Color.parseColor("#F43F5E")
                    Calendar.SATURDAY -> Color.parseColor("#38BDF8")
                    else -> ContextCompat.getColor(ctx, R.color.text_primary)
                }
                textView.setTextColor(color)
            }
        }

        private fun resolveEventAccentColor(ctx: android.content.Context, type: String): Int {
            return when (type) {
                "完了報告" -> Color.parseColor("#10B981")
                "タスク" -> Color.parseColor("#FBBF24")
                else -> ContextCompat.getColor(ctx, R.color.cyber_cyan)
            }
        }
    }

    private lateinit var stripLayout: LinearLayout
    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: WeekDayAdapter
    private val dayList = mutableListOf<WeekDay>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_week_page, container, false)
        stripLayout = view.findViewById(R.id.weekStripLayout)
        recyclerView = view.findViewById(R.id.weekRecyclerView)
        setupRecyclerView()
        refreshData()
        return view
    }

    private fun setupRecyclerView() {
        adapter = WeekDayAdapter(
            days = dayList,
            getEvents = { targetCal ->
                (parentFragment as? TimetableFragment)?.getRawEventsForDate(targetCal) ?: emptyList()
            },
            onDayClick = { day ->
                (parentFragment as? TimetableFragment)?.onWeekDayClicked(day)
            },
            onEventClick = { day, event ->
                val parent = parentFragment as? TimetableFragment ?: return@WeekDayAdapter
                if (event.isAttendanceTracked) {
                    parent.showAttendanceEditDialog(event)
                } else {
                    parent.onWeekDayClicked(day)
                }
            },
            onEventLongClick = { event ->
                val parent = parentFragment as? TimetableFragment ?: return@WeekDayAdapter
                if (event.isCustom) {
                    parent.showDeleteConfirmDialog(event)
                } else if (event.type == "外部予定") {
                    parent.showExternalTrackingDialog(event)
                }
            }
        )
        recyclerView.layoutManager = LinearLayoutManager(requireContext())
        recyclerView.adapter = adapter
    }

    fun refreshData() {
        val weekStartMillis = arguments?.getLong(ARG_WEEK_START_MILLIS) ?: return
        val weekStartCal = Calendar.getInstance().apply { timeInMillis = weekStartMillis }
        dayList.clear()
        dayList.addAll(WeekCalendarHelper.generateWeekDays(weekStartCal))

        if (::stripLayout.isInitialized) {
            renderWeekStrip()
        }
        if (::adapter.isInitialized) {
            adapter.notifyDataSetChanged()
        }
    }

    private fun renderWeekStrip() {
        val ctx = context ?: return
        val parent = parentFragment as? TimetableFragment
        val inflater = LayoutInflater.from(ctx)
        stripLayout.removeAllViews()

        dayList.forEachIndexed { index, day ->
            val cellBinding = ItemWeekStripDayBinding.inflate(inflater, stripLayout, false)
            cellBinding.textStripDayNumber.text = "${day.dayOfMonth}"
            applyDayNumberStyle(cellBinding.textStripDayNumber, day)

            val targetCal = Calendar.getInstance().apply { timeInMillis = day.startOfDayMillis }
            val events = parent?.getRawEventsForDate(targetCal) ?: emptyList()
            if (events.isNotEmpty()) {
                cellBinding.viewStripEventDot.visibility = View.VISIBLE
                val dotColor = resolveEventAccentColor(ctx, events.first().type)
                cellBinding.viewStripEventDot.backgroundTintList = ColorStateList.valueOf(dotColor)
            } else {
                cellBinding.viewStripEventDot.visibility = View.INVISIBLE
            }

            cellBinding.root.setOnClickListener {
                recyclerView.smoothScrollToPosition(index)
            }
            stripLayout.addView(cellBinding.root)
        }
    }

    private class WeekDayAdapter(
        private val days: List<WeekDay>,
        private val getEvents: (Calendar) -> List<TimetableFragment.ScheduleItem>,
        private val onDayClick: (WeekDay) -> Unit,
        private val onEventClick: (WeekDay, TimetableFragment.ScheduleItem) -> Unit,
        private val onEventLongClick: (TimetableFragment.ScheduleItem) -> Unit
    ) : RecyclerView.Adapter<WeekDayAdapter.WeekDayViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): WeekDayViewHolder {
            val binding = ItemWeekDayRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return WeekDayViewHolder(binding)
        }

        override fun onBindViewHolder(holder: WeekDayViewHolder, position: Int) {
            holder.bind(days[position], getEvents, onDayClick, onEventClick, onEventLongClick)
        }

        override fun getItemCount(): Int = days.size

        class WeekDayViewHolder(val binding: ItemWeekDayRowBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind(
                day: WeekDay,
                getEvents: (Calendar) -> List<TimetableFragment.ScheduleItem>,
                onDayClick: (WeekDay) -> Unit,
                onEventClick: (WeekDay, TimetableFragment.ScheduleItem) -> Unit,
                onEventLongClick: (TimetableFragment.ScheduleItem) -> Unit
            ) {
                val ctx = binding.root.context
                binding.textWeekRowDayName.text = WeekCalendarHelper.getDayOfWeekLabel(day.dayOfWeek)
                binding.textWeekRowDateNumber.text = "${day.dayOfMonth}"
                applyDayNumberStyle(binding.textWeekRowDateNumber, day)

                val dayNameColor = when (day.dayOfWeek) {
                    Calendar.SUNDAY -> Color.parseColor("#F43F5E")
                    Calendar.SATURDAY -> Color.parseColor("#38BDF8")
                    else -> ContextCompat.getColor(ctx, R.color.text_secondary)
                }
                binding.textWeekRowDayName.setTextColor(dayNameColor)

                binding.cardWeekDayRow.strokeColor = ContextCompat.getColor(
                    ctx,
                    if (day.isToday) R.color.cyber_cyan else R.color.outline
                )

                binding.weekDayDateColumn.setOnClickListener { onDayClick(day) }

                val targetCal = Calendar.getInstance().apply { timeInMillis = day.startOfDayMillis }
                val events = getEvents(targetCal)

                val container = binding.layoutWeekRowEvents
                container.removeAllViews()

                if (events.isEmpty()) {
                    val emptyView = TextView(ctx).apply {
                        text = "予定なし"
                        textSize = 12f
                        setTextColor(ContextCompat.getColor(ctx, R.color.text_tertiary))
                        setPadding(0, 6, 0, 6)
                    }
                    container.addView(emptyView)
                    container.setOnClickListener { onDayClick(day) }
                } else {
                    container.setOnClickListener(null)
                    val inflater = LayoutInflater.from(ctx)
                    val sdfTime = SimpleDateFormat("HH:mm", Locale.getDefault())

                    events.forEach { event ->
                        val rowBinding = ItemWeekEventRowBinding.inflate(inflater, container, false)
                        val accentColor = resolveEventAccentColor(ctx, event.type)
                        rowBinding.viewWeekEventAccent.setBackgroundColor(accentColor)

                        rowBinding.textWeekEventTime.text = if (event.isAllDay) {
                            "終日"
                        } else if (event.startTimeMillis > 0L) {
                            sdfTime.format(Date(event.startTimeMillis))
                        } else {
                            event.time
                        }
                        rowBinding.textWeekEventTime.setTextColor(accentColor)
                        rowBinding.textWeekEventTitle.text = event.title

                        val subInfoParts = mutableListOf<String>()
                        if (!event.isAllDay && event.endTimeMillis != null && event.endTimeMillis > event.startTimeMillis) {
                            subInfoParts.add(ScheduleEventHelper.formatEndTimeLabel(event.endTimeMillis))
                        }
                        if (event.location.isNotEmpty()) {
                            subInfoParts.add("@ ${event.location}")
                        }
                        if (subInfoParts.isNotEmpty()) {
                            rowBinding.textWeekEventLocation.text = subInfoParts.joinToString(" ")
                            rowBinding.textWeekEventLocation.visibility = View.VISIBLE
                        } else {
                            rowBinding.textWeekEventLocation.visibility = View.GONE
                        }

                        rowBinding.root.setOnClickListener { onEventClick(day, event) }
                        rowBinding.root.setOnLongClickListener {
                            onEventLongClick(event)
                            true
                        }
                        container.addView(rowBinding.root)
                    }
                }
            }
        }
    }
}
