package com.example.voiceclass

import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class TasksActivity : BaseActivity() {

    private val viewModel: RemindersViewModel by viewModels()

    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase

    // Top Area & Switcher
    private lateinit var btnAddReminderSquare: View
    private lateinit var btnSegmentDay: TextView
    private lateinit var btnSegmentWeek: TextView
    private lateinit var btnSegmentMonth: TextView
    private lateinit var btnSegmentAll: TextView

    // Shared Calendar
    private lateinit var calendarReminders: VoiceClassCalendarView

    // Content & States
    private lateinit var layoutReminderList: ScrollView
    private lateinit var llReminderList: LinearLayout
    private lateinit var pbRemindersLoading: ProgressBar
    private lateinit var layoutTasksEmptyState: View
    private lateinit var btnAddTaskEmpty: Button
    private lateinit var layoutRemindersErrorState: View
    private lateinit var btnRemindersTryAgain: Button

    private var isCompletedSectionExpanded = false

    companion object {
        private const val DB_URL = "https://voiceclass-29816-default-rtdb.asia-southeast1.firebasedatabase.app"
        private const val KEY_SELECTED_VIEW = "KEY_SELECTED_VIEW"
        private const val KEY_SELECTED_DATE = "KEY_SELECTED_DATE"
        private const val KEY_CALENDAR_EXPANDED = "KEY_CALENDAR_EXPANDED"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tasks)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)

        bindViews()
        setupSwitcher()
        setupCalendar()
        setupActions()

        val bottomNav = findViewById<VoiceClassBottomNavView>(R.id.bottomNavigation)
        setupBottomNavigation(bottomNav, R.id.nav_tasks, "Reminders")

        if (savedInstanceState != null) {
            val savedMode = savedInstanceState.getString(KEY_SELECTED_VIEW)
            if (savedMode != null) {
                try {
                    viewModel.selectView(ReminderViewMode.valueOf(savedMode))
                } catch (_: Exception) {
                }
            }
            val savedDate = CalendarDayKey.deserialize(savedInstanceState.getString(KEY_SELECTED_DATE))
            if (savedDate != null) {
                viewModel.selectDate(savedDate)
                calendarReminders.setSelectedDate(savedDate, scrollToDate = true)
            }
            if (savedInstanceState.containsKey(KEY_CALENDAR_EXPANDED)) {
                viewModel.setCalendarExpanded(savedInstanceState.getBoolean(KEY_CALENDAR_EXPANDED))
            }
        }

        observeViewModel()
        loadFirebaseReminders()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SELECTED_VIEW, viewModel.selectedView.value.name)
        outState.putString(KEY_SELECTED_DATE, CalendarEngine.fromCalendar(viewModel.selectedDate.value).serialize())
        outState.putBoolean(KEY_CALENDAR_EXPANDED, viewModel.isCalendarExpanded.value)
    }

    private fun bindViews() {
        btnAddReminderSquare = findViewById(R.id.btnAddReminderSquare)
        btnSegmentDay = findViewById(R.id.btnSegmentDay)
        btnSegmentWeek = findViewById(R.id.btnSegmentWeek)
        btnSegmentMonth = findViewById(R.id.btnSegmentMonth)
        btnSegmentAll = findViewById(R.id.btnSegmentAll)

        calendarReminders = findViewById(R.id.calendarReminders)

        layoutReminderList = findViewById(R.id.layoutReminderList)
        llReminderList = findViewById(R.id.llReminderList)
        pbRemindersLoading = findViewById(R.id.pbRemindersLoading)
        layoutTasksEmptyState = findViewById(R.id.layoutTasksEmptyState)
        btnAddTaskEmpty = findViewById(R.id.btnAddTaskEmpty)
        layoutRemindersErrorState = findViewById(R.id.layoutRemindersErrorState)
        btnRemindersTryAgain = findViewById(R.id.btnRemindersTryAgain)
    }

    private fun setupSwitcher() {
        btnSegmentDay.setOnClickListener { viewModel.selectView(ReminderViewMode.DAY) }
        btnSegmentWeek.setOnClickListener { viewModel.selectView(ReminderViewMode.WEEK) }
        btnSegmentMonth.setOnClickListener { viewModel.selectView(ReminderViewMode.MONTH) }
        btnSegmentAll.setOnClickListener { viewModel.selectView(ReminderViewMode.ALL) }
    }

    private fun setupCalendar() {
        calendarReminders.setAccessibilityItemLabels("reminder", "reminders")
        calendarReminders.onDateSelectedListener = { dayKey ->
            viewModel.selectDate(dayKey)
        }
        calendarReminders.onVisibleMonthChangedListener = { yearMonth ->
            viewModel.setVisibleMonth(yearMonth)
        }
        calendarReminders.onWeekChangedListener = { weekDays ->
            weekDays.firstOrNull()?.let { viewModel.setVisibleWeekMonday(it) }
        }
        calendarReminders.onExpandedChangedListener = { expanded ->
            viewModel.setCalendarExpanded(expanded)
        }
    }

    private fun setupActions() {
        btnAddReminderSquare.setOnClickListener { openNewReminderScreen() }
        btnAddTaskEmpty.setOnClickListener { openNewReminderScreen() }
        btnRemindersTryAgain.setOnClickListener {
            viewModel.setLoading(true)
            loadFirebaseReminders()
        }
    }

    private fun openNewReminderScreen(prefilledDate: Calendar? = null) {
        val intent = Intent(this, NewReminderActivity::class.java)
        if (prefilledDate != null) {
            val sdf = SimpleDateFormat("EEE, d MMM yyyy", Locale.US)
            intent.putExtra("EXTRA_PREFILLED_DATE", sdf.format(prefilledDate.time))
            intent.putExtra("EXTRA_PREFILLED_MILLIS", prefilledDate.timeInMillis)
        }
        startActivity(intent)
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.selectedView.collect { mode ->
                        updateSwitcherUi(mode)
                        updateCalendarVisibility(mode)
                        val state = viewModel.uiState.value
                        if (state is RemindersUiState.Success) {
                            renderContentForCurrentMode(state)
                        }
                    }
                }
                launch {
                    viewModel.selectedDate.collect { cal ->
                        calendarReminders.setSelectedDate(cal, scrollToDate = false)
                        val state = viewModel.uiState.value
                        if (state is RemindersUiState.Success) {
                            renderContentForCurrentMode(state)
                        }
                    }
                }
                launch {
                    viewModel.displayedWeekMonday.collect {
                        val state = viewModel.uiState.value
                        if (state is RemindersUiState.Success &&
                            viewModel.selectedView.value == ReminderViewMode.WEEK
                        ) {
                            renderContentForCurrentMode(state)
                        }
                    }
                }
                launch {
                    viewModel.isCalendarExpanded.collect { expanded ->
                        calendarReminders.setExpanded(expanded, notifyListener = false)
                    }
                }
                launch {
                    viewModel.uiState.collect { state ->
                        renderUiState(state)
                    }
                }
            }
        }
    }

    private fun updateCalendarVisibility(mode: ReminderViewMode) {
        calendarReminders.visibility = if (mode == ReminderViewMode.ALL) View.GONE else View.VISIBLE
    }

    private fun updateSwitcherUi(selected: ReminderViewMode) {
        val segments = listOf(
            btnSegmentDay to ReminderViewMode.DAY,
            btnSegmentWeek to ReminderViewMode.WEEK,
            btnSegmentMonth to ReminderViewMode.MONTH,
            btnSegmentAll to ReminderViewMode.ALL
        )

        val primaryColor = ContextCompat.getColor(this, R.color.color_primary)
        val secondaryColor = ContextCompat.getColor(this, R.color.color_text_secondary)

        for ((view, mode) in segments) {
            if (mode == selected) {
                view.setBackgroundResource(R.drawable.bg_segment_selected)
                view.setTextColor(primaryColor)
                view.setTypeface(null, Typeface.BOLD)
            } else {
                view.setBackgroundResource(R.drawable.bg_segment_unselected)
                view.setTextColor(secondaryColor)
                view.setTypeface(null, Typeface.NORMAL)
            }
        }
    }

    private fun renderUiState(state: RemindersUiState) {
        when (state) {
            is RemindersUiState.Loading -> {
                pbRemindersLoading.visibility = View.VISIBLE
                layoutReminderList.visibility = View.GONE
                layoutTasksEmptyState.visibility = View.GONE
                layoutRemindersErrorState.visibility = View.GONE
            }
            is RemindersUiState.Error -> {
                pbRemindersLoading.visibility = View.GONE
                layoutReminderList.visibility = View.GONE
                layoutTasksEmptyState.visibility = View.GONE
                layoutRemindersErrorState.visibility = View.VISIBLE
            }
            is RemindersUiState.Success -> {
                pbRemindersLoading.visibility = View.GONE
                layoutRemindersErrorState.visibility = View.GONE
                layoutTasksEmptyState.visibility = View.GONE
                layoutReminderList.visibility = View.VISIBLE
                calendarReminders.setDatesWithItems(
                    CalendarEngine.computeReminderDots(state.allReminders)
                )
                renderContentForCurrentMode(state)
            }
        }
    }

    private fun renderContentForCurrentMode(state: RemindersUiState.Success) {
        llReminderList.removeAllViews()
        layoutTasksEmptyState.visibility = View.GONE

        when (viewModel.selectedView.value) {
            ReminderViewMode.DAY -> renderSelectedDayReminders(state, includeTimeColumn = true)
            ReminderViewMode.WEEK -> renderWeekView(state)
            ReminderViewMode.MONTH -> renderSelectedDayReminders(state, includeTimeColumn = false)
            ReminderViewMode.ALL -> renderAllView(state)
        }
    }

    private fun renderSelectedDayReminders(
        state: RemindersUiState.Success,
        includeTimeColumn: Boolean
    ) {
        val selectedCal = viewModel.selectedDate.value
        val dayReminders = state.allReminders.filter {
            RemindersEngine.isSameDay(it.getResolvedDueAt(), selectedCal)
        }.sortedBy { it.getResolvedDueAt() }

        val headingLayout = buildSectionHeaderLayout(
            title = SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(selectedCal.time),
            countText = "${dayReminders.size} ${if (dayReminders.size == 1) "reminder" else "reminders"}"
        )
        llReminderList.addView(headingLayout)

        if (dayReminders.isEmpty()) {
            llReminderList.addView(buildEmptyDayWithAddButton(selectedCal))
            return
        }

        val contentList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(20), 0, dpToPx(20), 0)
        }

        val secondaryColor = ContextCompat.getColor(this, R.color.color_text_secondary)

        for (reminder in dayReminders) {
            if (includeTimeColumn) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }

                val tvTimeCol = TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dpToPx(56), LinearLayout.LayoutParams.WRAP_CONTENT)
                    text = reminder.time.ifBlank {
                        val dueAt = reminder.getResolvedDueAt()
                        if (dueAt > 0) SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(dueAt)) else ""
                    }
                    setTextColor(secondaryColor)
                    textSize = 12.5f
                    gravity = Gravity.START
                }
                row.addView(tvTimeCol)

                val card = createReminderCardView(reminder, showDateInTime = false).apply {
                    (layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                        lp.width = 0
                        lp.weight = 1f
                    } ?: run {
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                }
                row.addView(card)
                contentList.addView(row)
            } else {
                contentList.addView(createReminderCardView(reminder, showDateInTime = false))
            }
        }

        llReminderList.addView(contentList)
    }

    private fun renderWeekView(state: RemindersUiState.Success) {
        val weekMonday = viewModel.displayedWeekMonday.value
        val weekDays = CalendarEngine.getWeekDays(weekMonday)

        val agendaContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(20), 0, dpToPx(20), 0)
        }

        val todayKey = CalendarEngine.today()
        val secondaryColor = ContextCompat.getColor(this, R.color.color_text_secondary)

        for (dayKey in weekDays) {
            val dayCal = dayKey.toCalendar()
            val dayReminders = state.allReminders.filter {
                RemindersEngine.isSameDay(it.getResolvedDueAt(), dayCal)
            }.sortedBy { it.getResolvedDueAt() }

            val isToday = (dayKey == todayKey)
            val dayLabel = SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(dayCal.time)
            val headerTitle = if (isToday) "$dayLabel · Today" else dayLabel
            val headerCount = "${dayReminders.size} ${if (dayReminders.size == 1) "reminder" else "reminders"}"

            val dayHeader = buildSectionHeaderLayout(headerTitle, headerCount, horizontalPadding = 0)
            agendaContainer.addView(dayHeader)

            if (dayReminders.isEmpty()) {
                val emptyRow = TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dpToPx(12)
                    }
                    minHeight = dpToPx(48)
                    gravity = Gravity.CENTER
                    text = "No reminders"
                    setTextColor(secondaryColor)
                    textSize = 13f
                    setBackgroundResource(R.drawable.bg_dashed_empty_day)
                }
                agendaContainer.addView(emptyRow)
            } else {
                for (reminder in dayReminders) {
                    agendaContainer.addView(createReminderCardView(reminder, showDateInTime = true))
                }
            }
        }

        llReminderList.addView(agendaContainer)
    }

    private fun renderAllView(state: RemindersUiState.Success) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(20), dpToPx(8), dpToPx(20), 0)
        }

        val errorColor = ContextCompat.getColor(this, R.color.color_error)
        val primaryTextColor = ContextCompat.getColor(this, R.color.color_text_primary)
        val tertiaryTextColor = ContextCompat.getColor(this, R.color.color_text_tertiary)

        // 1. Overdue Section
        if (state.overdue.isNotEmpty()) {
            val header = buildSectionHeaderLayout(
                title = "Overdue",
                countText = "${state.overdue.size}",
                titleColor = errorColor,
                horizontalPadding = 0
            )
            container.addView(header)
            for (reminder in state.overdue) {
                container.addView(createReminderCardView(reminder, showDateInTime = true))
            }
        }

        // 2. Today Section
        if (state.today.isNotEmpty()) {
            val header = buildSectionHeaderLayout(
                title = "Today",
                countText = "${state.today.size}",
                horizontalPadding = 0
            )
            container.addView(header)
            for (reminder in state.today) {
                container.addView(createReminderCardView(reminder, showDateInTime = false))
            }
        }

        // 3. Upcoming Section
        if (state.upcoming.isNotEmpty()) {
            val header = buildSectionHeaderLayout(
                title = "Upcoming",
                countText = "${state.upcoming.size}",
                horizontalPadding = 0
            )
            container.addView(header)
            for (reminder in state.upcoming) {
                container.addView(createReminderCardView(reminder, showDateInTime = true))
            }
        }

        // 4. Completed Section (Collapsible Row)
        if (state.completed.isNotEmpty()) {
            val completedRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dpToPx(16)
                    bottomMargin = dpToPx(12)
                }
                minimumHeight = dpToPx(48)
                setBackgroundResource(R.drawable.bg_card_surface)
                setPadding(dpToPx(16), dpToPx(12), dpToPx(16), dpToPx(12))
                isClickable = true
                isFocusable = true
            }

            val tvCompletedTitle = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                text = "Completed (${state.completed.size})"
                setTextColor(primaryTextColor)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
            }
            completedRow.addView(tvCompletedTitle)

            val ivChevron = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dpToPx(20), dpToPx(20))
                setImageResource(
                    if (isCompletedSectionExpanded) R.drawable.ic_expand_less else R.drawable.ic_chevron_right
                )
                setColorFilter(tertiaryTextColor)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            completedRow.addView(ivChevron)

            val completedCardsLayout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                visibility = if (isCompletedSectionExpanded) View.VISIBLE else View.GONE
            }

            for (reminder in state.completed) {
                completedCardsLayout.addView(createReminderCardView(reminder, showDateInTime = true))
            }

            completedRow.setOnClickListener {
                isCompletedSectionExpanded = !isCompletedSectionExpanded
                ivChevron.setImageResource(
                    if (isCompletedSectionExpanded) R.drawable.ic_expand_less else R.drawable.ic_chevron_right
                )
                completedCardsLayout.visibility = if (isCompletedSectionExpanded) View.VISIBLE else View.GONE
            }

            container.addView(completedRow)
            container.addView(completedCardsLayout)
        }

        if (state.allReminders.isEmpty()) {
            layoutTasksEmptyState.visibility = View.VISIBLE
        } else {
            layoutTasksEmptyState.visibility = View.GONE
            llReminderList.addView(container)
        }
    }

    private fun buildSectionHeaderLayout(
        title: String,
        countText: String,
        titleColor: Int = ContextCompat.getColor(this, R.color.color_text_primary),
        horizontalPadding: Int = 20
    ): View {
        val secondaryColor = ContextCompat.getColor(this, R.color.color_text_secondary)
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(horizontalPadding), dpToPx(16), dpToPx(horizontalPadding), dpToPx(8))

            val tvTitle = TextView(this@TasksActivity).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                text = title
                setTextColor(titleColor)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
            }
            addView(tvTitle)

            val tvCount = TextView(this@TasksActivity).apply {
                text = countText
                setTextColor(secondaryColor)
                textSize = 13f
            }
            addView(tvCount)
        }
    }

    private fun buildEmptyDayWithAddButton(dateCal: Calendar): View {
        val secondaryColor = ContextCompat.getColor(this, R.color.color_text_secondary)
        val onPrimaryColor = ContextCompat.getColor(this, R.color.color_on_primary)
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dpToPx(20), dpToPx(32), dpToPx(20), dpToPx(32))

            val tv = TextView(this@TasksActivity).apply {
                text = "No reminders for this day"
                setTextColor(secondaryColor)
                textSize = 14f
            }
            addView(tv)

            val btn = Button(this@TasksActivity).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dpToPx(12)
                }
                minimumHeight = dpToPx(48)
                setPadding(dpToPx(20), 0, dpToPx(20), 0)
                text = "Add reminder"
                isAllCaps = false
                setTextColor(onPrimaryColor)
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_add_reminder_btn)
                setOnClickListener { openNewReminderScreen(dateCal) }
            }
            addView(btn)
        }
    }

    fun createReminderCardView(reminder: Reminder, showDateInTime: Boolean = false): View {
        val cardView = LayoutInflater.from(this).inflate(R.layout.item_reminder_card, llReminderList, false)
        val isDone = reminder.getResolvedIsDone()

        val ivCheckIcon = cardView.findViewById<ImageView>(R.id.ivCheckIcon)
        val btnToggleDone = cardView.findViewById<View>(R.id.btnToggleDone)
        val tvTitle = cardView.findViewById<TextView>(R.id.tvReminderTitle)
        val tvSubtitle = cardView.findViewById<TextView>(R.id.tvReminderSubtitle)
        val tvTime = cardView.findViewById<TextView>(R.id.tvReminderTime)
        val tvPriority = cardView.findViewById<TextView>(R.id.tvReminderPriority)

        val primaryTextColor = ContextCompat.getColor(this, R.color.color_text_primary)
        val secondaryTextColor = ContextCompat.getColor(this, R.color.color_text_secondary)
        val tertiaryTextColor = ContextCompat.getColor(this, R.color.color_text_tertiary)
        val errorColor = ContextCompat.getColor(this, R.color.color_error)

        tvTitle.text = reminder.title
        if (isDone) {
            ivCheckIcon.setImageResource(R.drawable.ic_check_circle_done)
            tvTitle.paintFlags = tvTitle.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            tvTitle.setTextColor(tertiaryTextColor)
        } else {
            ivCheckIcon.setImageResource(R.drawable.ic_circle_outline)
            tvTitle.paintFlags = tvTitle.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            tvTitle.setTextColor(primaryTextColor)
        }

        val subject = reminder.subject.ifBlank { "CSP650" }
        val type = reminder.type.ifBlank { "Assignment" }
        tvSubtitle.text = "$subject · $type"

        if (showDateInTime) {
            val dueAt = reminder.getResolvedDueAt()
            if (dueAt > 0) {
                val sdf = SimpleDateFormat("EEE d MMM, h:mm a", Locale.getDefault())
                tvTime.text = sdf.format(Date(dueAt))
            } else if (reminder.date.isNotBlank()) {
                tvTime.text = if (reminder.time.isNotBlank()) "${reminder.date}, ${reminder.time}" else reminder.date
            } else {
                tvTime.text = reminder.time
            }
        } else {
            tvTime.text = reminder.time.ifBlank {
                val dueAt = reminder.getResolvedDueAt()
                if (dueAt > 0) {
                    SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(dueAt))
                } else {
                    ""
                }
            }
        }

        val priority = reminder.priority.ifBlank { "Medium" }
        tvPriority.text = priority
        if (priority.equals("High", ignoreCase = true)) {
            tvPriority.setTextColor(errorColor)
        } else {
            tvPriority.setTextColor(secondaryTextColor)
        }

        btnToggleDone.setOnClickListener {
            toggleReminderCompletion(reminder, markAsDone = !isDone)
        }

        cardView.setOnClickListener {
            openReminderDetail(reminder)
        }

        return cardView
    }

    private fun toggleReminderCompletion(reminder: Reminder, markAsDone: Boolean) {
        val uid = auth.currentUser?.uid ?: return
        val reminderId = reminder.getResolvedId()
        if (reminderId.isBlank()) return

        val ref = database.getReference("users").child(uid).child("reminders").child(reminderId)
        val updates = mapOf(
            "isDone" to markAsDone,
            "isCompleted" to markAsDone
        )

        ref.updateChildren(updates).addOnSuccessListener {
            if (markAsDone) {
                VibrationHelper.vibrate(this, 40L)
                LocalReminderStore.getInstance(this).markDone(reminderId)
                ReminderScheduler.cancelReminder(this, reminderId)
                NotificationManagerCompat.from(this).cancel(reminderId.hashCode())

                Snackbar.make(findViewById(android.R.id.content), "Marked as done", Snackbar.LENGTH_LONG)
                    .setAction("Undo") {
                        toggleReminderCompletion(reminder, markAsDone = false)
                    }
                    .setActionTextColor(ContextCompat.getColor(this, R.color.color_primary))
                    .show()
            } else {
                val restored = reminder.copy(isDone = false, isCompleted = false)
                LocalReminderStore.getInstance(this).saveReminder(restored)
                ReminderScheduler.scheduleReminder(this, restored)
                Toast.makeText(this, "Reminder restored", Toast.LENGTH_SHORT).show()
            }
        }.addOnFailureListener { error ->
            Toast.makeText(this, "Failed to update: ${error.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openReminderDetail(reminder: Reminder) {
        val intent = Intent(this, ReminderDetailActivity::class.java).apply {
            putExtra("EXTRA_REMINDER_ID", reminder.getResolvedId())
            putExtra("EXTRA_TITLE", reminder.title)
            putExtra("EXTRA_SUBJECT", reminder.subject)
            putExtra("EXTRA_TYPE", reminder.type)
            putExtra("EXTRA_DUE", "${reminder.date}, ${reminder.time}")
            putExtra("EXTRA_PRIORITY", reminder.priority)
        }
        startActivity(intent)
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }

    private fun loadFirebaseReminders() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            viewModel.setError("User not authenticated.")
            return
        }

        database.getReference("users").child(uid).child("reminders")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val list = mutableListOf<Reminder>()
                    for (child in snapshot.children) {
                        val reminder = child.getValue(Reminder::class.java)
                        if (reminder != null) {
                            val isDone = child.child("isDone").getValue(Boolean::class.java)
                                ?: child.child("isCompleted").getValue(Boolean::class.java)
                                ?: child.child("completed").getValue(Boolean::class.java)
                                ?: reminder.getResolvedIsDone()
                            val keyId = child.key.orEmpty()
                            val resolvedId = reminder.getResolvedId().ifBlank { keyId }
                            val migratedReminder = reminder.copy(
                                id = resolvedId,
                                reminderId = resolvedId,
                                isDone = isDone,
                                isCompleted = isDone
                            ).migrated()
                            list.add(migratedReminder)
                        }
                    }
                    LocalReminderStore.getInstance(this@TasksActivity).saveAll(list)
                    viewModel.updateReminders(list)
                }

                override fun onCancelled(error: DatabaseError) {
                    viewModel.setError(error.message)
                }
            })
    }

    override fun onResume() {
        super.onResume()
        findViewById<VoiceClassBottomNavView>(R.id.bottomNavigation)?.selectedItemId = R.id.nav_tasks
    }
}
