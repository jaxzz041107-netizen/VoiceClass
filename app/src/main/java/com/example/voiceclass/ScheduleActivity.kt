package com.example.voiceclass

import android.app.TimePickerDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.voiceclass.data.FirestoreManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class ScheduleActivity : BaseActivity() {

    private val viewModel: ScheduleViewModel by viewModels()

    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase

    // Header views
    private lateinit var tvScheduleSubtitle: TextView
    private lateinit var btnAddScheduleFab: View
    private lateinit var btnScheduleTabDay: TextView
    private lateinit var btnScheduleTabWeek: TextView

    // Shared calendar
    private lateinit var calendarSchedule: VoiceClassCalendarView

    // Lightweight weekday column header for Week Grid alignment
    private lateinit var layoutWeekColumnsHeader: View
    private lateinit var hsvWeekColumnsHeader: HorizontalScrollView
    private lateinit var llWeekColumnLabels: LinearLayout

    // State layouts
    private lateinit var layoutScheduleLoading: View
    private lateinit var layoutScheduleError: View
    private lateinit var layoutScheduleEmptyState: View
    private lateinit var btnScheduleRetry: View
    private lateinit var btnAddScheduleEmpty: View

    // Day view container
    private lateinit var layoutDayViewContainer: View
    private lateinit var tvScheduleDayHeading: TextView
    private lateinit var llDayScheduleList: LinearLayout
    private lateinit var layoutDayEmptyState: View
    private lateinit var btnAddScheduleDayEmpty: View

    // Week view container
    private lateinit var svWeekGrid: ScrollView
    private lateinit var llTimeGutter: LinearLayout
    private lateinit var hsvWeekGrid: HorizontalScrollView
    private lateinit var flGridMatrixWrapper: FrameLayout

    private var hasScrolledToTime: Boolean = false
    private var isSyncingColumnsHeader = false
    private var isSyncingGrid = false

    private data class CourseColorTheme(
        val bgHex: String,
        val textHex: String
    )

    companion object {
        private const val TAG = "VoiceClassDB"
        private const val DB_URL = "https://voiceclass-29816-default-rtdb.asia-southeast1.firebasedatabase.app"
        private const val KEY_VIEW_MODE = "KEY_SCHEDULE_VIEW_MODE"
        private const val KEY_SELECTED_DATE = "KEY_SCHEDULE_SELECTED_DATE"
        private const val KEY_WEEK_MONDAY = "KEY_SCHEDULE_WEEK_MONDAY"
        private const val KEY_CALENDAR_EXPANDED = "KEY_SCHEDULE_CALENDAR_EXPANDED"
    }

    private data class ScheduleLayoutItem(
        val schedule: Schedule,
        val startMin: Int,
        val endMin: Int,
        var colIndex: Int = 0,
        var totalCols: Int = 1
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_schedule)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)

        initViews()
        setupListeners()
        setupCalendar()

        val bottomNav = findViewById<VoiceClassBottomNavView>(R.id.bottomNavigation)
        setupBottomNavigation(bottomNav, R.id.nav_schedule, "Schedule")

        if (savedInstanceState != null) {
            savedInstanceState.getString(KEY_VIEW_MODE)?.let { modeName ->
                try {
                    viewModel.selectViewMode(ScheduleViewMode.valueOf(modeName))
                } catch (_: Exception) {
                }
            }
            CalendarDayKey.deserialize(savedInstanceState.getString(KEY_SELECTED_DATE))?.let { day ->
                viewModel.selectDate(day)
                calendarSchedule.setSelectedDate(day, scrollToDate = true)
            }
            CalendarDayKey.deserialize(savedInstanceState.getString(KEY_WEEK_MONDAY))?.let { mon ->
                viewModel.setDisplayedWeekMonday(mon)
            }
            if (savedInstanceState.containsKey(KEY_CALENDAR_EXPANDED)) {
                viewModel.setCalendarExpanded(savedInstanceState.getBoolean(KEY_CALENDAR_EXPANDED))
            }
        }

        observeViewModel()
        loadUserSchedules()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_VIEW_MODE, viewModel.activeViewMode.value.name)
        outState.putString(KEY_SELECTED_DATE, viewModel.selectedDate.value.serialize())
        outState.putString(KEY_WEEK_MONDAY, viewModel.displayedWeekMonday.value.serialize())
        outState.putBoolean(KEY_CALENDAR_EXPANDED, viewModel.isCalendarExpanded.value)
    }

    private fun initViews() {
        tvScheduleSubtitle = findViewById(R.id.tvScheduleSubtitle)
        btnAddScheduleFab = findViewById(R.id.btnAddScheduleFab)
        btnScheduleTabDay = findViewById(R.id.btnScheduleTabDay)
        btnScheduleTabWeek = findViewById(R.id.btnScheduleTabWeek)

        calendarSchedule = findViewById(R.id.calendarSchedule)
        layoutWeekColumnsHeader = findViewById(R.id.layoutWeekColumnsHeader)
        hsvWeekColumnsHeader = findViewById(R.id.hsvWeekColumnsHeader)
        llWeekColumnLabels = findViewById(R.id.llWeekColumnLabels)

        layoutScheduleLoading = findViewById(R.id.layoutScheduleLoading)
        layoutScheduleError = findViewById(R.id.layoutScheduleError)
        layoutScheduleEmptyState = findViewById(R.id.layoutScheduleEmptyState)
        btnScheduleRetry = findViewById(R.id.btnScheduleRetry)
        btnAddScheduleEmpty = findViewById(R.id.btnAddScheduleEmpty)

        layoutDayViewContainer = findViewById(R.id.layoutDayViewContainer)
        tvScheduleDayHeading = findViewById(R.id.tvScheduleDayHeading)
        llDayScheduleList = findViewById(R.id.llDayScheduleList)
        layoutDayEmptyState = findViewById(R.id.layoutDayEmptyState)
        btnAddScheduleDayEmpty = findViewById(R.id.btnAddScheduleDayEmpty)

        svWeekGrid = findViewById(R.id.svWeekGrid)
        llTimeGutter = findViewById(R.id.llTimeGutter)
        hsvWeekGrid = findViewById(R.id.hsvWeekGrid)
        flGridMatrixWrapper = findViewById(R.id.flGridMatrixWrapper)
    }

    // Official UiTM Brand Color Palette Mapping
    private fun getCourseColors(courseCode: String): CourseColorTheme {
        val upper = courseCode.uppercase(Locale.ROOT).trim()
        return when {
            upper.contains("CSP650") || upper.contains("ICT652") -> CourseColorTheme("#ECE8F2", "#4A2C77") // UiTM Purple
            upper.contains("ICT653") || upper.contains("ICT608") -> CourseColorTheme("#E0F2FE", "#005691") // UiTM Corporate Blue
            upper.contains("ENT600") -> CourseColorTheme("#FFF7E5", "#C68A00")                             // UiTM Gold
            upper.contains("CTU554") -> CourseColorTheme("#FCE8EC", "#800020")                             // UiTM Crimson
            upper.contains("CSC508") || upper.contains("ICT502") -> CourseColorTheme("#E8EEF5", "#1B2A4A") // UiTM Navy
            else -> {
                val hash = Math.abs(upper.hashCode())
                when (hash % 5) {
                    0 -> CourseColorTheme("#ECE8F2", "#4A2C77") // UiTM Purple
                    1 -> CourseColorTheme("#E0F2FE", "#005691") // UiTM Blue
                    2 -> CourseColorTheme("#FFF7E5", "#C68A00") // UiTM Gold
                    3 -> CourseColorTheme("#FCE8EC", "#800020") // UiTM Crimson
                    else -> CourseColorTheme("#E8EEF5", "#1B2A4A") // UiTM Navy
                }
            }
        }
    }

    private fun setupListeners() {
        btnAddScheduleFab.setOnClickListener { showAddScheduleDialog() }
        btnAddScheduleEmpty.setOnClickListener { showAddScheduleDialog() }
        btnAddScheduleDayEmpty.setOnClickListener { showAddScheduleDialog() }
        btnScheduleRetry.setOnClickListener { loadUserSchedules() }

        btnScheduleTabDay.setOnClickListener { viewModel.selectViewMode(ScheduleViewMode.DAY) }
        btnScheduleTabWeek.setOnClickListener { viewModel.selectViewMode(ScheduleViewMode.WEEK) }

        // Synchronize horizontal scrolling between column labels and timetable grid
        hsvWeekGrid.setOnScrollChangeListener { _, scrollX, _, _, _ ->
            if (!isSyncingColumnsHeader) {
                isSyncingGrid = true
                hsvWeekColumnsHeader.scrollTo(scrollX, 0)
                isSyncingGrid = false
            }
        }
        hsvWeekColumnsHeader.setOnScrollChangeListener { _, scrollX, _, _, _ ->
            if (!isSyncingGrid) {
                isSyncingColumnsHeader = true
                hsvWeekGrid.scrollTo(scrollX, 0)
                isSyncingColumnsHeader = false
            }
        }
    }

    private fun setupCalendar() {
        calendarSchedule.setAccessibilityItemLabels("class", "classes")
        calendarSchedule.setExpanded(viewModel.isCalendarExpanded.value, notifyListener = false)

        calendarSchedule.onDateSelectedListener = { dayKey ->
            viewModel.selectDate(dayKey)
            viewModel.selectViewMode(ScheduleViewMode.DAY)
            refreshCalendarDots()
        }
        calendarSchedule.onVisibleMonthChangedListener = { yearMonth ->
            viewModel.setVisibleMonth(yearMonth)
            refreshCalendarDots()
        }
        calendarSchedule.onWeekChangedListener = { weekDays ->
            weekDays.firstOrNull()?.let { viewModel.setDisplayedWeekMonday(it) }
            refreshCalendarDots()
        }
        calendarSchedule.onExpandedChangedListener = { expanded ->
            viewModel.setCalendarExpanded(expanded)
            refreshCalendarDots()
        }
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.activeViewMode.collect { mode ->
                        updateSwitcherUi(mode)
                        renderScheduleContent()
                    }
                }
                launch {
                    viewModel.selectedDate.collect { dayKey ->
                        calendarSchedule.setSelectedDate(dayKey, scrollToDate = false)
                        renderScheduleContent()
                    }
                }
                launch {
                    viewModel.displayedWeekMonday.collect {
                        if (viewModel.activeViewMode.value == ScheduleViewMode.WEEK) {
                            renderScheduleContent()
                        }
                    }
                }
                launch {
                    viewModel.isCalendarExpanded.collect { expanded ->
                        calendarSchedule.setExpanded(expanded, notifyListener = false)
                    }
                }
                launch {
                    viewModel.schedules.collect { schedules ->
                        tvScheduleSubtitle.text = if (schedules.isEmpty()) {
                            "No active schedules"
                        } else {
                            "${schedules.size} active schedules"
                        }
                        refreshCalendarDots()
                        renderScheduleContent()
                    }
                }
                launch {
                    viewModel.isLoading.collect {
                        renderScheduleContent()
                    }
                }
                launch {
                    viewModel.errorMessage.collect {
                        renderScheduleContent()
                    }
                }
            }
        }
    }

    private fun refreshCalendarDots() {
        val dots = CalendarEngine.computeScheduleDots(
            schedules = viewModel.schedules.value,
            visibleDates = calendarSchedule.getVisibleDateWindow()
        )
        calendarSchedule.setDatesWithItems(dots)
    }

    private fun updateSwitcherUi(mode: ScheduleViewMode) {
        val primaryColor = ContextCompat.getColor(this, R.color.color_primary)
        val secondaryColor = ContextCompat.getColor(this, R.color.color_text_secondary)

        if (mode == ScheduleViewMode.DAY) {
            btnScheduleTabDay.setBackgroundResource(R.drawable.bg_segment_selected)
            btnScheduleTabDay.setTextColor(primaryColor)
            btnScheduleTabDay.setTypeface(null, Typeface.BOLD)

            btnScheduleTabWeek.setBackgroundResource(R.drawable.bg_segment_unselected)
            btnScheduleTabWeek.setTextColor(secondaryColor)
            btnScheduleTabWeek.setTypeface(null, Typeface.NORMAL)
        } else {
            btnScheduleTabWeek.setBackgroundResource(R.drawable.bg_segment_selected)
            btnScheduleTabWeek.setTextColor(primaryColor)
            btnScheduleTabWeek.setTypeface(null, Typeface.BOLD)

            btnScheduleTabDay.setBackgroundResource(R.drawable.bg_segment_unselected)
            btnScheduleTabDay.setTextColor(secondaryColor)
            btnScheduleTabDay.setTypeface(null, Typeface.NORMAL)
        }
    }

    private fun getVisibleDaysCount(schedules: List<Schedule>): Int {
        val hasSaturday = schedules.any { it.dayOfWeek.equals("Saturday", ignoreCase = true) }
        val hasSunday = schedules.any { it.dayOfWeek.equals("Sunday", ignoreCase = true) }
        return when {
            hasSunday -> 7
            hasSaturday -> 6
            else -> 5
        }
    }

    private fun loadUserSchedules() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            viewModel.updateSchedules(emptyList())
            return
        }

        viewModel.setLoading(true)

        database.getReference("users").child(uid).child("schedules")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val scheduleList = mutableListOf<Schedule>()
                    for (child in snapshot.children) {
                        val schedule = child.getValue(Schedule::class.java)
                        if (schedule != null) {
                            scheduleList.add(schedule)
                        }
                    }
                    viewModel.updateSchedules(scheduleList)
                }

                override fun onCancelled(error: DatabaseError) {
                    Log.e(TAG, "Database error reading schedules: ${error.message}", error.toException())
                    viewModel.setError(error.message)
                }
            })
    }

    private fun renderScheduleContent() {
        val isLoading = viewModel.isLoading.value
        val errorMessage = viewModel.errorMessage.value
        val schedules = viewModel.schedules.value
        val activeMode = viewModel.activeViewMode.value

        calendarSchedule.visibility = if (activeMode == ScheduleViewMode.WEEK) View.GONE else View.VISIBLE

        if (isLoading && schedules.isEmpty()) {
            layoutScheduleLoading.visibility = View.VISIBLE
            layoutScheduleError.visibility = View.GONE
            layoutScheduleEmptyState.visibility = View.GONE
            layoutDayViewContainer.visibility = View.GONE
            svWeekGrid.visibility = View.GONE
            layoutWeekColumnsHeader.visibility = View.GONE
            return
        }

        if (errorMessage != null && schedules.isEmpty()) {
            layoutScheduleLoading.visibility = View.GONE
            layoutScheduleError.visibility = View.VISIBLE
            layoutScheduleEmptyState.visibility = View.GONE
            layoutDayViewContainer.visibility = View.GONE
            svWeekGrid.visibility = View.GONE
            layoutWeekColumnsHeader.visibility = View.GONE
            return
        }

        layoutScheduleLoading.visibility = View.GONE
        layoutScheduleError.visibility = View.GONE

        if (schedules.isEmpty()) {
            layoutScheduleEmptyState.visibility = View.VISIBLE
            layoutDayViewContainer.visibility = View.GONE
            svWeekGrid.visibility = View.GONE
            layoutWeekColumnsHeader.visibility = View.GONE
            return
        }

        layoutScheduleEmptyState.visibility = View.GONE

        if (activeMode == ScheduleViewMode.WEEK) {
            val numDays = getVisibleDaysCount(schedules)
            val screenWidth = resources.displayMetrics.widthPixels
            val gutterWidth = dpToPx(44)
            val availableWidth = screenWidth - gutterWidth
            val colWidth = if (numDays <= 5) {
                availableWidth / numDays
            } else {
                maxOf(dpToPx(72), availableWidth / numDays)
            }

            layoutWeekColumnsHeader.visibility = View.VISIBLE
            svWeekGrid.visibility = View.VISIBLE
            layoutDayViewContainer.visibility = View.GONE

            renderWeekColumnLabels(numDays, colWidth)
            renderWeeklyTimetableGrid(schedules, numDays, colWidth)
        } else {
            layoutWeekColumnsHeader.visibility = View.GONE
            svWeekGrid.visibility = View.GONE
            layoutDayViewContainer.visibility = View.VISIBLE
            renderDailyTimetableList(schedules)
        }
    }

    private fun renderWeekColumnLabels(numDays: Int, colWidth: Int) {
        llWeekColumnLabels.removeAllViews()
        val weekMonday = viewModel.displayedWeekMonday.value
        val today = CalendarEngine.today()
        val dayNameFormat = SimpleDateFormat("EEE", Locale.US)
        val dayNumberFormat = SimpleDateFormat("d", Locale.US)
        val primaryColor = ContextCompat.getColor(this, R.color.color_primary)
        val secondaryColor = ContextCompat.getColor(this, R.color.color_text_secondary)

        for (i in 0 until numDays) {
            val dayKey = CalendarEngine.addDays(weekMonday, i)
            val isToday = (dayKey == today)
            val cal = dayKey.toCalendar()
            val dayName = dayNameFormat.format(cal.time).uppercase(Locale.US)
            val dayNum = dayNumberFormat.format(cal.time)

            val colContainer = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(colWidth, LinearLayout.LayoutParams.WRAP_CONTENT)
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dpToPx(2), dpToPx(6), dpToPx(2), dpToPx(6))
                if (isToday) {
                    setBackgroundResource(R.drawable.bg_chip_selected)
                }
            }

            val tvName = TextView(this).apply {
                text = dayName
                textSize = 12f
                setTextColor(if (isToday) primaryColor else secondaryColor)
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
            }

            val tvNum = TextView(this).apply {
                text = dayNum
                textSize = 13f
                setTextColor(if (isToday) primaryColor else ContextCompat.getColor(this@ScheduleActivity, R.color.color_text_primary))
                setTypeface(null, if (isToday) Typeface.BOLD else Typeface.NORMAL)
                gravity = Gravity.CENTER
                setPadding(0, dpToPx(2), 0, 0)
            }

            colContainer.addView(tvName)
            colContainer.addView(tvNum)

            colContainer.isClickable = true
            colContainer.isFocusable = true
            colContainer.contentDescription = if (isToday) "Today, ${dayKey.dayOfWeekName()} schedule" else "Open ${dayKey.dayOfWeekName()} schedule"
            colContainer.setOnClickListener {
                viewModel.selectDate(dayKey)
                viewModel.selectViewMode(ScheduleViewMode.DAY)
            }

            llWeekColumnLabels.addView(colContainer)
        }
    }

    private fun renderWeeklyTimetableGrid(schedules: List<Schedule>, numDays: Int, colWidth: Int) {
        val slotHeightPx = dpToPx(72)
        val dayFullFormat = SimpleDateFormat("EEEE", Locale.getDefault())
        val weekMonday = viewModel.displayedWeekMonday.value

        // Timeline starts at 08:00 AM (8:00 AM to 6:00 PM = 10 hours)
        val startHour = 8
        val endHour = 18
        val totalHours = endHour - startHour

        val totalGridHeightPx = totalHours * slotHeightPx
        val totalGridWidthPx = numDays * colWidth

        val borderColor = ContextCompat.getColor(this, R.color.color_card_border)
        val tertiaryTextColor = ContextCompat.getColor(this, R.color.color_text_tertiary)

        val hours = listOf("08:00", "09:00", "10:00", "11:00", "12:00", "13:00", "14:00", "15:00", "16:00", "17:00", "18:00")

        // 1. Populate Left Time Gutter (8:00 AM down to 6:00 PM)
        llTimeGutter.removeAllViews()
        for (hour in startHour..endHour) {
            val isLast = (hour == endHour)
            val tvHour = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    if (isLast) LinearLayout.LayoutParams.WRAP_CONTENT else slotHeightPx
                )
                text = formatHour(hour)
                setTextColor(tertiaryTextColor)
                textSize = 11.5f
                gravity = Gravity.TOP or Gravity.END
                setPadding(0, 0, dpToPx(6), 0)
            }
            llTimeGutter.addView(tvHour)
        }

        // 2. Prepare Timetable Matrix
        flGridMatrixWrapper.removeAllViews()
        flGridMatrixWrapper.layoutParams = FrameLayout.LayoutParams(totalGridWidthPx, totalGridHeightPx + dpToPx(1))

        // 2a. Background Horizontal Hour Lines with low opacity (#E2E2E8)
        val horizontalLinesContainer = LinearLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(totalGridWidthPx, totalGridHeightPx + dpToPx(1))
            orientation = LinearLayout.VERTICAL
        }

        for (hourIdx in 0..totalHours) {
            val isLast = (hourIdx == totalHours)
            val hourLayout = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    if (isLast) dpToPx(1) else slotHeightPx
                )
                orientation = LinearLayout.VERTICAL
            }

            val lineView = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dpToPx(1)
                )
                setBackgroundColor(borderColor)
            }

            hourLayout.addView(lineView)
            horizontalLinesContainer.addView(hourLayout)
        }

        flGridMatrixWrapper.addView(horizontalLinesContainer)

        // 2b. Vertical Column Dividers (Faint low-opacity line)
        val verticalDividersContainer = LinearLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(totalGridWidthPx, totalGridHeightPx)
            orientation = LinearLayout.HORIZONTAL
        }

        val dividerColor = ColorUtils.setAlphaComponent(borderColor, 128)
        for (i in 0 until numDays) {
            if (i > 0) {
                val vLine = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dpToPx(1), LinearLayout.LayoutParams.MATCH_PARENT)
                    setBackgroundColor(dividerColor)
                }
                verticalDividersContainer.addView(vLine)
            }
            val spacer = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    if (i == 0) colWidth else colWidth - dpToPx(1),
                    LinearLayout.LayoutParams.MATCH_PARENT
                )
            }
            verticalDividersContainer.addView(spacer)
        }
        flGridMatrixWrapper.addView(verticalDividersContainer)

        // 2c. Day Column Blocks Container (Starting at 08:00 AM = 480 minutes)
        val baseStartMin = startHour * 60

        for (dayIdx in 0 until numDays) {
            val dayKey = CalendarEngine.addDays(weekMonday, dayIdx)
            val dayName = dayFullFormat.format(dayKey.toCalendar().time)
            val daySchedules = schedules.filter { it.dayOfWeek.equals(dayName, ignoreCase = true) }

            val colFrameLayout = FrameLayout(this).apply {
                layoutParams = FrameLayout.LayoutParams(colWidth, totalGridHeightPx).apply {
                    leftMargin = dayIdx * colWidth
                }
            }

            val layoutItems = computeScheduleLayoutItems(daySchedules, baseStartMin)

            for (item in layoutItems) {
                val startMin = item.startMin
                val endMin = item.endMin
                val durationMin = (endMin - startMin).coerceAtLeast(40)

                val topOffsetPx = ((startMin - baseStartMin) * (slotHeightPx.toDouble() / 60.0)).toInt()
                val blockHeightPx = maxOf(
                    dpToPx(40),
                    ((durationMin * (slotHeightPx.toDouble() / 60.0))).toInt()
                )

                val colWidthAvailable = colWidth - dpToPx(4)
                val itemWidth = colWidthAvailable / item.totalCols
                val itemLeft = dpToPx(2) + (item.colIndex * itemWidth)

                val blockView = LayoutInflater.from(this).inflate(
                    R.layout.item_timetable_grid_block,
                    colFrameLayout,
                    false
                )

                blockView.layoutParams = FrameLayout.LayoutParams(itemWidth, blockHeightPx).apply {
                    leftMargin = itemLeft
                    topMargin = topOffsetPx
                }

                val stripeView = blockView.findViewById<View>(R.id.viewLeftStripe)
                val tvCode = blockView.findViewById<TextView>(R.id.tvGridCourseCode)
                val tvVenue = blockView.findViewById<TextView>(R.id.tvGridVenue)
                val tvGroup = blockView.findViewById<TextView>(R.id.tvGridTimeRange)

                val courseCodeDisplay = item.schedule.courseCode.ifBlank { item.schedule.title }
                tvCode.text = courseCodeDisplay

                val venueText = if (item.schedule.location.isNotBlank()) item.schedule.location else "Online"
                tvVenue.text = venueText

                if (blockHeightPx >= dpToPx(56) && item.schedule.groupSection.isNotBlank()) {
                    tvGroup.text = item.schedule.groupSection
                    tvGroup.visibility = View.VISIBLE
                } else {
                    tvGroup.visibility = View.GONE
                }

                // Official UiTM Brand Color Mapping
                val theme = getCourseColors(courseCodeDisplay)
                blockView.backgroundTintList = ColorStateList.valueOf(Color.parseColor(theme.bgHex))
                stripeView.setBackgroundColor(Color.parseColor(theme.textHex))
                tvCode.setTextColor(Color.parseColor(theme.textHex))

                blockView.contentDescription = "$courseCodeDisplay, $dayName ${item.schedule.startTime} to ${item.schedule.endTime}, $venueText"
                blockView.setOnClickListener { showScheduleDetailDialog(item.schedule) }

                colFrameLayout.addView(blockView)
            }

            flGridMatrixWrapper.addView(colFrameLayout)
        }

        // Scroll so first class is near the top (once per load)
        if (!hasScrolledToTime) {
            hasScrolledToTime = true
            val earliestClassMin = if (schedules.isNotEmpty()) {
                schedules.minOf { parseTimeInMinutes(it.startTime) }
            } else {
                8 * 60
            }

            val targetY = ((earliestClassMin - baseStartMin) * (slotHeightPx.toDouble() / 60.0)).toInt() - dpToPx(32)
            svWeekGrid.post {
                svWeekGrid.smoothScrollTo(0, targetY.coerceAtLeast(0))
            }
        }
    }

    private fun computeScheduleLayoutItems(
        daySchedules: List<Schedule>,
        baseStartMin: Int
    ): List<ScheduleLayoutItem> {
        if (daySchedules.isEmpty()) return emptyList()

        val items = daySchedules.map { s ->
            val sMin = parseTimeInMinutes(s.startTime).coerceAtLeast(baseStartMin)
            val rawEndMin = parseTimeInMinutes(s.endTime)
            val eMin = if (rawEndMin > sMin) rawEndMin else sMin + 60
            ScheduleLayoutItem(schedule = s, startMin = sMin, endMin = eMin)
        }.sortedWith(compareBy({ it.startMin }, { -(it.endMin - it.startMin) }))

        val clusters = mutableListOf<MutableList<ScheduleLayoutItem>>()
        var currentCluster = mutableListOf<ScheduleLayoutItem>()
        var clusterEndMin = 0

        for (item in items) {
            if (currentCluster.isEmpty()) {
                currentCluster.add(item)
                clusterEndMin = item.endMin
            } else {
                if (item.startMin < clusterEndMin) {
                    currentCluster.add(item)
                    clusterEndMin = maxOf(clusterEndMin, item.endMin)
                } else {
                    clusters.add(currentCluster)
                    currentCluster = mutableListOf(item)
                    clusterEndMin = item.endMin
                }
            }
        }
        if (currentCluster.isNotEmpty()) {
            clusters.add(currentCluster)
        }

        for (cluster in clusters) {
            val colEndTimes = mutableListOf<Int>()
            for (item in cluster) {
                var assignedCol = -1
                for (colIdx in colEndTimes.indices) {
                    if (colEndTimes[colIdx] <= item.startMin) {
                        assignedCol = colIdx
                        colEndTimes[colIdx] = item.endMin
                        break
                    }
                }
                if (assignedCol == -1) {
                    assignedCol = colEndTimes.size
                    colEndTimes.add(item.endMin)
                }
                item.colIndex = assignedCol
            }
            val totalCols = colEndTimes.size
            for (item in cluster) {
                item.totalCols = totalCols
            }
        }

        return items
    }

    private fun renderDailyTimetableList(schedules: List<Schedule>) {
        llDayScheduleList.removeAllViews()

        val selectedDay = viewModel.selectedDate.value
        val dayName = selectedDay.dayOfWeekName()
        val daySchedules = schedules.filter { it.dayOfWeek.equals(dayName, ignoreCase = true) }
            .sortedBy { parseTimeInMinutes(it.startTime) }

        val dateLabel = SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(selectedDay.toCalendar().time)
        val countLabel = when (daySchedules.size) {
            0 -> "No classes"
            1 -> "1 class"
            else -> "${daySchedules.size} classes"
        }
        tvScheduleDayHeading.text = "$dateLabel · $countLabel"

        if (daySchedules.isEmpty()) {
            layoutDayEmptyState.visibility = View.VISIBLE
            return
        }

        layoutDayEmptyState.visibility = View.GONE

        for (schedule in daySchedules) {
            val cardView = LayoutInflater.from(this).inflate(
                R.layout.item_schedule_card,
                llDayScheduleList,
                false
            )

            val stripeView = cardView.findViewById<View>(R.id.viewLeftStripe)
            val tvStart = cardView.findViewById<TextView>(R.id.tvScheduleStartTime)
            val tvEnd = cardView.findViewById<TextView>(R.id.tvScheduleEndTime)
            val tvCode = cardView.findViewById<TextView>(R.id.tvScheduleCourseCode)
            val tvRoom = cardView.findViewById<TextView>(R.id.tvScheduleRoom)
            val tvGroup = cardView.findViewById<TextView>(R.id.tvScheduleGroupSection)
            val btnOptions = cardView.findViewById<TextView>(R.id.btnScheduleOptions)

            tvStart.text = schedule.startTime
            tvEnd.text = schedule.endTime

            val courseCodeDisplay = schedule.courseCode.ifBlank { schedule.title }
            tvCode.text = courseCodeDisplay

            // Apply Official UiTM Brand Color Mapping
            val theme = getCourseColors(courseCodeDisplay)
            stripeView.setBackgroundColor(Color.parseColor(theme.textHex))
            tvCode.setTextColor(Color.parseColor(theme.textHex))

            val venue = if (schedule.location.isNotBlank()) schedule.location else "Online"
            tvRoom.text = "Room: $venue"

            val groupText = if (schedule.groupSection.isNotBlank()) schedule.groupSection else "CDCS2406A"
            tvGroup.text = "Group / section: $groupText"

            cardView.contentDescription = "$courseCodeDisplay, $dayName ${schedule.startTime} to ${schedule.endTime}, $venue"

            cardView.setOnClickListener { showScheduleDetailDialog(schedule) }
            btnOptions.setOnClickListener { showScheduleDetailDialog(schedule) }

            llDayScheduleList.addView(cardView)
        }
    }

    private fun formatHour(hour: Int): String {
        val h12 = if (hour % 12 == 0) 12 else hour % 12
        val amPm = if (hour < 12) "AM" else "PM"
        return String.format(Locale.US, "%02d:00", hour)
    }

    private fun parseTimeInMinutes(timeStr: String): Int {
        if (timeStr.isBlank()) return 8 * 60
        return try {
            val date = SimpleDateFormat("h:mm a", Locale.US).parse(timeStr.trim())
            if (date != null) {
                val cal = Calendar.getInstance().apply { time = date }
                cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            } else 8 * 60
        } catch (e: Exception) {
            try {
                val date24 = SimpleDateFormat("H:mm", Locale.US).parse(timeStr.trim())
                if (date24 != null) {
                    val cal = Calendar.getInstance().apply { time = date24 }
                    cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                } else 8 * 60
            } catch (e2: Exception) {
                8 * 60
            }
        }
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }

    private fun showAddScheduleDialog() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            Toast.makeText(this, "User not authenticated. Please sign in.", Toast.LENGTH_SHORT).show()
            return
        }

        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_schedule, null)
        val etTitle = dialogView.findViewById<EditText>(R.id.etScheduleTitle)
        val spCourse = dialogView.findViewById<Spinner>(R.id.spScheduleCourse)
        val spDayOfWeek = dialogView.findViewById<Spinner>(R.id.spDayOfWeek)
        val btnStartTime = dialogView.findViewById<TextView>(R.id.btnScheduleStartTime)
        val btnEndTime = dialogView.findViewById<TextView>(R.id.btnScheduleEndTime)
        val etLocation = dialogView.findViewById<EditText>(R.id.etScheduleLocation)
        val etGroup = dialogView.findViewById<EditText>(R.id.etScheduleGroup)
        val etDesc = dialogView.findViewById<EditText>(R.id.etScheduleDesc)
        val btnCancel = dialogView.findViewById<Button>(R.id.btnScheduleCancel)
        val btnSave = dialogView.findViewById<Button>(R.id.btnScheduleSave)

        val days = arrayOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
        val dayAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, days)
        dayAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spDayOfWeek.adapter = dayAdapter

        val curDayName = viewModel.selectedDate.value.dayOfWeekName()
        val defDayIdx = days.indexOfFirst { it.equals(curDayName, ignoreCase = true) }
        if (defDayIdx >= 0) {
            spDayOfWeek.setSelection(defDayIdx)
        }

        var startHour = 10
        var startMinute = 0
        var endHour = 12
        var endMinute = 0

        btnStartTime.setOnClickListener {
            TimePickerDialog(this, { _, h, m ->
                startHour = h
                startMinute = m
                val amPm = if (h >= 12) "PM" else "AM"
                val h12 = if (h % 12 == 0) 12 else h % 12
                btnStartTime.text = String.format(Locale.getDefault(), "%02d:%02d %s", h12, m, amPm)
            }, startHour, startMinute, false).show()
        }

        btnEndTime.setOnClickListener {
            TimePickerDialog(this, { _, h, m ->
                endHour = h
                endMinute = m
                val amPm = if (h >= 12) "PM" else "AM"
                val h12 = if (h % 12 == 0) 12 else h % 12
                btnEndTime.text = String.format(Locale.getDefault(), "%02d:%02d %s", h12, m, amPm)
            }, endHour, endMinute, false).show()
        }

        val courseList = mutableListOf<Course>()
        courseList.add(Course("", "None", "No course associated"))
        val courseNames = mutableListOf("None (No course)")
        val spinnerAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, courseNames)
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spCourse.adapter = spinnerAdapter

        var selectedCourseId = ""
        var selectedCourseCode = ""

        database.getReference("users").child(uid).child("courses")
            .addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    for (child in snapshot.children) {
                        val c = child.getValue(Course::class.java)
                        if (c != null) {
                            courseList.add(c)
                            courseNames.add("${c.courseCode} - ${c.courseName}")
                        }
                    }
                    spinnerAdapter.notifyDataSetChanged()
                }

                override fun onCancelled(error: DatabaseError) {}
            })

        spCourse.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position >= 0 && position < courseList.size) {
                    selectedCourseId = courseList[position].courseId
                    selectedCourseCode = courseList[position].courseCode
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val dialog = BottomSheetDialog(this, R.style.VoiceBottomSheetDialogTheme)
        dialog.setContentView(dialogView)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true
        btnCancel.setOnClickListener { dialog.dismiss() }

        btnSave.setOnClickListener {
            val courseCodeInput = etTitle.text.toString().trim()
            val roomVenue = etLocation.text.toString().trim()
            val groupSec = etGroup.text.toString().trim()
            val description = etDesc.text.toString().trim()
            val dayOfWeek = days[spDayOfWeek.selectedItemPosition]

            if (courseCodeInput.isBlank()) {
                etTitle.error = "Course code or title is required"
                etTitle.requestFocus()
                return@setOnClickListener
            }

            btnSave.isEnabled = false

            val ref = database.getReference("users").child(uid).child("schedules")
            val scheduleId = ref.push().key ?: return@setOnClickListener

            val schedule = Schedule(
                scheduleId = scheduleId,
                title = courseCodeInput,
                courseId = selectedCourseId,
                courseCode = if (selectedCourseCode != "None" && selectedCourseCode.isNotBlank()) selectedCourseCode else courseCodeInput,
                scheduleType = "Class Timetable",
                dayOfWeek = dayOfWeek,
                startTime = btnStartTime.text.toString(),
                endTime = btnEndTime.text.toString(),
                location = if (roomVenue.isNotBlank()) roomVenue else "Online",
                groupSection = if (groupSec.isNotBlank()) groupSec else "CDCS2406A",
                description = description
            )

            ref.child(scheduleId).setValue(schedule)
            FirestoreManager.saveSchedule(uid, schedule) { _, _ -> }

            Log.d(TAG, "Schedule $courseCodeInput saved under users/$uid/schedules/$scheduleId and Cloud Firestore")
            Toast.makeText(this, "Class schedule added successfully!", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun showScheduleDetailDialog(schedule: Schedule) {
        val dialog = BottomSheetDialog(this, R.style.VoiceBottomSheetDialogTheme)
        val sheetView = LayoutInflater.from(this).inflate(R.layout.dialog_schedule_detail, null)

        val tvCode = sheetView.findViewById<TextView>(R.id.tvDetailScheduleCode)
        val tvTitle = sheetView.findViewById<TextView>(R.id.tvDetailScheduleTitle)
        val tvType = sheetView.findViewById<TextView>(R.id.tvDetailScheduleType)
        val tvDayTime = sheetView.findViewById<TextView>(R.id.tvDetailScheduleDayTime)
        val tvLocation = sheetView.findViewById<TextView>(R.id.tvDetailScheduleLocation)
        val llGroup = sheetView.findViewById<View>(R.id.llDetailScheduleGroup)
        val tvGroup = sheetView.findViewById<TextView>(R.id.tvDetailScheduleGroup)
        val llNotes = sheetView.findViewById<View>(R.id.llDetailScheduleNotes)
        val tvNotes = sheetView.findViewById<TextView>(R.id.tvDetailScheduleNotes)
        val btnDelete = sheetView.findViewById<Button>(R.id.btnDetailScheduleDelete)
        val btnEdit = sheetView.findViewById<Button>(R.id.btnDetailScheduleEdit)

        val primaryCode = schedule.courseCode.ifBlank { schedule.title }
        tvCode.text = primaryCode
        if (schedule.title.isNotBlank() && !schedule.title.equals(primaryCode, ignoreCase = true)) {
            tvTitle.text = schedule.title
            tvTitle.visibility = View.VISIBLE
        } else {
            tvTitle.visibility = View.GONE
        }

        tvType.text = schedule.scheduleType.ifBlank { "Class" }
        tvDayTime.text = "${schedule.dayOfWeek} · ${schedule.startTime} – ${schedule.endTime}"
        tvLocation.text = schedule.location.ifBlank { "Online" }

        if (schedule.groupSection.isNotBlank()) {
            tvGroup.text = schedule.groupSection
            llGroup.visibility = View.VISIBLE
        } else {
            llGroup.visibility = View.GONE
        }

        if (schedule.description.isNotBlank()) {
            tvNotes.text = schedule.description
            llNotes.visibility = View.VISIBLE
        } else {
            llNotes.visibility = View.GONE
        }

        btnDelete.setOnClickListener {
            dialog.dismiss()
            confirmDeleteSchedule(schedule)
        }
        btnEdit.setOnClickListener {
            dialog.dismiss()
            showEditScheduleDialog(schedule)
        }

        dialog.setContentView(sheetView)
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.show()
    }

    private fun showEditScheduleDialog(schedule: Schedule) {
        val uid = auth.currentUser?.uid ?: return
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_schedule, null)

        val tvHeader = dialogView.findViewById<TextView>(R.id.tvDialogScheduleHeader)
        val etTitle = dialogView.findViewById<EditText>(R.id.etScheduleTitle)
        val spCourse = dialogView.findViewById<Spinner>(R.id.spScheduleCourse)
        val spDayOfWeek = dialogView.findViewById<Spinner>(R.id.spDayOfWeek)
        val btnStartTime = dialogView.findViewById<TextView>(R.id.btnScheduleStartTime)
        val btnEndTime = dialogView.findViewById<TextView>(R.id.btnScheduleEndTime)
        val etLocation = dialogView.findViewById<EditText>(R.id.etScheduleLocation)
        val etGroup = dialogView.findViewById<EditText>(R.id.etScheduleGroup)
        val etDesc = dialogView.findViewById<EditText>(R.id.etScheduleDesc)
        val btnCancel = dialogView.findViewById<Button>(R.id.btnScheduleCancel)
        val btnSave = dialogView.findViewById<Button>(R.id.btnScheduleSave)

        tvHeader.text = "Edit Class Schedule"
        btnSave.text = "Save Changes"

        etTitle.setText(schedule.courseCode.ifBlank { schedule.title })
        btnStartTime.text = schedule.startTime
        btnEndTime.text = schedule.endTime
        etLocation.setText(schedule.location)
        etGroup.setText(schedule.groupSection)
        etDesc.setText(schedule.description)

        val days = arrayOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
        val dayAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, days)
        dayAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spDayOfWeek.adapter = dayAdapter
        val curDayIdx = days.indexOfFirst { it.equals(schedule.dayOfWeek, ignoreCase = true) }
        if (curDayIdx >= 0) {
            spDayOfWeek.setSelection(curDayIdx)
        }

        val startMinTotal = parseTimeInMinutes(schedule.startTime)
        var startHour = startMinTotal / 60
        var startMinute = startMinTotal % 60
        val endMinTotal = parseTimeInMinutes(schedule.endTime)
        var endHour = endMinTotal / 60
        var endMinute = endMinTotal % 60

        btnStartTime.setOnClickListener {
            TimePickerDialog(this, { _, h, m ->
                startHour = h
                startMinute = m
                val amPm = if (h >= 12) "PM" else "AM"
                val h12 = if (h % 12 == 0) 12 else h % 12
                btnStartTime.text = String.format(Locale.getDefault(), "%02d:%02d %s", h12, m, amPm)
            }, startHour, startMinute, false).show()
        }

        btnEndTime.setOnClickListener {
            TimePickerDialog(this, { _, h, m ->
                endHour = h
                endMinute = m
                val amPm = if (h >= 12) "PM" else "AM"
                val h12 = if (h % 12 == 0) 12 else h % 12
                btnEndTime.text = String.format(Locale.getDefault(), "%02d:%02d %s", h12, m, amPm)
            }, endHour, endMinute, false).show()
        }

        val courseList = mutableListOf<Course>()
        courseList.add(Course("", "None", "No course associated"))
        val courseNames = mutableListOf("None (No course)")
        val spinnerAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, courseNames)
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spCourse.adapter = spinnerAdapter

        var selectedCourseId = schedule.courseId
        var selectedCourseCode = schedule.courseCode

        database.getReference("users").child(uid).child("courses")
            .addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    for (child in snapshot.children) {
                        val c = child.getValue(Course::class.java)
                        if (c != null) {
                            courseList.add(c)
                            courseNames.add("${c.courseCode} - ${c.courseName}")
                        }
                    }
                    spinnerAdapter.notifyDataSetChanged()
                    val matchingIdx = courseList.indexOfFirst {
                        (schedule.courseId.isNotBlank() && it.courseId == schedule.courseId) ||
                            it.courseCode.equals(schedule.courseCode, ignoreCase = true)
                    }
                    if (matchingIdx >= 0) {
                        spCourse.setSelection(matchingIdx)
                    }
                }

                override fun onCancelled(error: DatabaseError) {}
            })

        spCourse.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position >= 0 && position < courseList.size) {
                    selectedCourseId = courseList[position].courseId
                    selectedCourseCode = courseList[position].courseCode
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val dialog = BottomSheetDialog(this, R.style.VoiceBottomSheetDialogTheme)
        dialog.setContentView(dialogView)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true
        btnCancel.setOnClickListener { dialog.dismiss() }

        btnSave.setOnClickListener {
            val title = etTitle.text.toString().trim()
            val location = etLocation.text.toString().trim()
            val group = etGroup.text.toString().trim()
            val description = etDesc.text.toString().trim()
            val dayOfWeek = days[spDayOfWeek.selectedItemPosition]

            if (title.isBlank()) {
                etTitle.error = "Course code required"
                return@setOnClickListener
            }

            btnSave.isEnabled = false

            val updatedSchedule = schedule.copy(
                title = title,
                courseId = selectedCourseId,
                courseCode = if (selectedCourseCode != "None" && selectedCourseCode.isNotBlank()) selectedCourseCode else title,
                dayOfWeek = dayOfWeek,
                startTime = btnStartTime.text.toString(),
                endTime = btnEndTime.text.toString(),
                location = if (location.isNotBlank()) location else "Online",
                groupSection = group,
                description = description
            )

            database.getReference("users").child(uid).child("schedules").child(schedule.scheduleId)
                .setValue(updatedSchedule)
            FirestoreManager.saveSchedule(uid, updatedSchedule) { _, _ -> }

            Toast.makeText(this, "Schedule updated successfully!", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun confirmDeleteSchedule(schedule: Schedule) {
        val uid = auth.currentUser?.uid ?: return

        AlertDialog.Builder(this)
            .setTitle("Delete Schedule")
            .setMessage("Are you sure you want to delete '${schedule.courseCode}'?")
            .setPositiveButton("Delete") { dialog, _ ->
                database.getReference("users").child(uid).child("schedules").child(schedule.scheduleId)
                    .removeValue()
                FirestoreManager.deleteSchedule(uid, schedule.scheduleId) { }

                Toast.makeText(this, "Schedule deleted successfully", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel") { dialog, _ -> dialog.dismiss() }
            .show()
    }

    override fun onResume() {
        super.onResume()
        findViewById<VoiceClassBottomNavView>(R.id.bottomNavigation)?.selectedItemId = R.id.nav_schedule
    }
}
