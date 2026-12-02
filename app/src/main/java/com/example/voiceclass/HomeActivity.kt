package com.example.voiceclass

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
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
import java.util.Locale

class HomeActivity : BaseActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase
    private lateinit var notesRepository: NotesRepository

    // 1. Header Views
    private lateinit var tvWelcomeUser: TextView
    private lateinit var tvDateHeader: TextView
    private lateinit var btnSettings: ImageView

    // 2. Next Class Card Views
    private lateinit var cardNextClass: View
    private lateinit var chipNextClassStatus: TextView
    private lateinit var layoutNextClassContent: View
    private lateinit var tvNextClassCourse: TextView
    private lateinit var tvNextClassTime: TextView
    private lateinit var tvNextClassVenue: TextView
    private lateinit var layoutNextClassEmpty: View
    private lateinit var btnAddScheduleHome: View

    // 3. Due Soon Card Views
    private lateinit var cardDueSoon: View
    private lateinit var btnSeeAllReminders: Button
    private lateinit var llDueSoonList: LinearLayout
    private lateinit var layoutDueSoonEmpty: TextView

    // 4. Progress Card Views
    private lateinit var cardHomeProgress: View
    private lateinit var layoutProgressContent: View
    private lateinit var tvProgressLectureCount: TextView
    private lateinit var pbProgressLecture: ProgressBar
    private lateinit var tvProgressAudioCount: TextView
    private lateinit var pbProgressAudio: ProgressBar
    private lateinit var layoutProgressEmpty: TextView

    // 5. Continue Card Views
    private lateinit var cardContinueListening: View
    private lateinit var layoutResumeContent: View
    private lateinit var tvResumeTitle: TextView
    private lateinit var tvResumePosition: TextView
    private lateinit var btnResumeMaterial: View
    private lateinit var layoutResumeEmpty: TextView

    // Bottom Voice Hint
    private lateinit var layoutVoiceHint: View

    private var activeSchedules: List<Schedule> = emptyList()
    private var activeReminders: List<Reminder> = emptyList()
    private var studentFirstName: String = ""

    companion object {
        private const val DB_URL = "https://voiceclass-29816-default-rtdb.asia-southeast1.firebasedatabase.app"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)
        notesRepository = NotesRepository.getInstance(applicationContext)

        initViews()
        setupListeners()

        val bottomNav = findViewById<VoiceClassBottomNavView>(R.id.bottomNavigation)
        setupBottomNavigation(bottomNav, R.id.nav_home, "Home")

        val dateFormat = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault())
        tvDateHeader.text = dateFormat.format(Calendar.getInstance().time)

        loadUserData()
        loadSchedulesData()
        loadRemindersData()
        observeHomeProgress()
        loadContinueMaterial()
    }

    private fun initViews() {
        tvWelcomeUser = findViewById(R.id.tvWelcomeUser)
        tvDateHeader = findViewById(R.id.tvDateHeader)
        btnSettings = findViewById(R.id.btnSettings)

        cardNextClass = findViewById(R.id.cardNextClass)
        chipNextClassStatus = findViewById(R.id.chipNextClassStatus)
        layoutNextClassContent = findViewById(R.id.layoutNextClassContent)
        tvNextClassCourse = findViewById(R.id.tvNextClassCourse)
        tvNextClassTime = findViewById(R.id.tvNextClassTime)
        tvNextClassVenue = findViewById(R.id.tvNextClassVenue)
        layoutNextClassEmpty = findViewById(R.id.layoutNextClassEmpty)
        btnAddScheduleHome = findViewById(R.id.btnAddScheduleHome)

        cardDueSoon = findViewById(R.id.cardDueSoon)
        btnSeeAllReminders = findViewById(R.id.btnSeeAllReminders)
        llDueSoonList = findViewById(R.id.llDueSoonList)
        layoutDueSoonEmpty = findViewById(R.id.layoutDueSoonEmpty)

        cardHomeProgress = findViewById(R.id.cardHomeProgress)
        layoutProgressContent = findViewById(R.id.layoutProgressContent)
        tvProgressLectureCount = findViewById(R.id.tvProgressLectureCount)
        pbProgressLecture = findViewById(R.id.pbProgressLecture)
        tvProgressAudioCount = findViewById(R.id.tvProgressAudioCount)
        pbProgressAudio = findViewById(R.id.pbProgressAudio)
        layoutProgressEmpty = findViewById(R.id.layoutProgressEmpty)

        cardContinueListening = findViewById(R.id.cardContinueListening)
        layoutResumeContent = findViewById(R.id.layoutResumeContent)
        tvResumeTitle = findViewById(R.id.tvResumeTitle)
        tvResumePosition = findViewById(R.id.tvResumePosition)
        btnResumeMaterial = findViewById(R.id.btnResumeMaterial)
        layoutResumeEmpty = findViewById(R.id.layoutResumeEmpty)

        layoutVoiceHint = findViewById(R.id.layoutVoiceHint)
    }

    private fun setupListeners() {
        btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        cardNextClass.setOnClickListener { openScheduleScreen() }
        btnAddScheduleHome.setOnClickListener { openScheduleScreen() }

        btnSeeAllReminders.setOnClickListener { openTasksScreen() }
        cardDueSoon.setOnClickListener { openTasksScreen() }

        cardHomeProgress.setOnClickListener { openProgressScreen() }

        layoutVoiceHint.setOnClickListener { openVoiceScreen() }
    }

    private fun getGreetingPrefix(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when {
            hour < 12 -> "Good morning"
            hour < 18 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    private fun loadUserData() {
        val currentUser = auth.currentUser ?: return
        val userId = currentUser.uid

        database.reference.child("users").child(userId)
            .addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val fullName = snapshot.child("fullName").getValue(String::class.java)
                    if (!fullName.isNullOrBlank()) {
                        studentFirstName = fullName.split(" ").firstOrNull()?.trim() ?: fullName
                        tvWelcomeUser.text = "${getGreetingPrefix()}, $studentFirstName"
                    } else {
                        tvWelcomeUser.text = getGreetingPrefix()
                    }
                }

                override fun onCancelled(error: DatabaseError) {
                    tvWelcomeUser.text = getGreetingPrefix()
                }
            })
    }

    private fun loadSchedulesData() {
        val uid = auth.currentUser?.uid ?: return

        database.getReference("users").child(uid).child("schedules")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val list = mutableListOf<Schedule>()
                    for (child in snapshot.children) {
                        val schedule = child.getValue(Schedule::class.java) ?: continue
                        list.add(schedule)
                    }
                    activeSchedules = list
                    updateNextClassCard()
                }

                override fun onCancelled(error: DatabaseError) {}
            })
    }

    private fun updateNextClassCard() {
        if (activeSchedules.isEmpty()) {
            layoutNextClassContent.visibility = View.GONE
            chipNextClassStatus.visibility = View.GONE
            layoutNextClassEmpty.visibility = View.VISIBLE
            cardNextClass.contentDescription = "Next class: No classes scheduled"
            return
        }

        layoutNextClassEmpty.visibility = View.GONE
        layoutNextClassContent.visibility = View.VISIBLE
        chipNextClassStatus.visibility = View.VISIBLE

        val now = Calendar.getInstance()
        val currentDayName = SimpleDateFormat("EEEE", Locale.getDefault()).format(now.time)
        val currentMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)

        val todayClasses = activeSchedules.filter { it.dayOfWeek.equals(currentDayName, ignoreCase = true) }
            .sortedBy { parseTimeInMinutes(it.startTime) }

        var nextSchedule: Schedule? = null
        var chipText = ""

        // Check today's classes
        for (sched in todayClasses) {
            val startMin = parseTimeInMinutes(sched.startTime)
            val endMin = parseTimeInMinutes(sched.endTime)

            if (currentMinutes in startMin until endMin) {
                nextSchedule = sched
                chipText = "In progress"
                break
            } else if (currentMinutes < startMin) {
                nextSchedule = sched
                val diffMin = startMin - currentMinutes
                chipText = if (diffMin < 60) {
                    "Starts in $diffMin min"
                } else {
                    val hours = diffMin / 60
                    val remMin = diffMin % 60
                    if (remMin == 0) "Starts in ${hours}h" else "Starts in ${hours}h ${remMin}m"
                }
                break
            }
        }

        // If no more classes today, find the first class in upcoming days of the week
        if (nextSchedule == null) {
            val daysOfWeek = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
            val todayIdx = daysOfWeek.indexOfFirst { it.equals(currentDayName, ignoreCase = true) }

            for (offset in 1..7) {
                val nextDayIdx = (todayIdx + offset) % 7
                val nextDayName = daysOfWeek[nextDayIdx]
                val classesOnDay = activeSchedules.filter { it.dayOfWeek.equals(nextDayName, ignoreCase = true) }
                    .sortedBy { parseTimeInMinutes(it.startTime) }

                if (classesOnDay.isNotEmpty()) {
                    nextSchedule = classesOnDay.first()
                    val sTime = nextSchedule.startTime.replace(":00", "").trim()
                    chipText = if (offset == 1) {
                        "Tomorrow, $sTime"
                    } else {
                        val abbr = nextDayName.take(3)
                        "$abbr, $sTime"
                    }
                    break
                }
            }
        }

        val sched = nextSchedule ?: activeSchedules.first()
        val courseCodeDisplay = sched.courseCode.ifBlank { sched.title }
        val titleDisplay = if (sched.title.isNotBlank() && sched.title != courseCodeDisplay) {
            "$courseCodeDisplay · ${sched.title}"
        } else {
            courseCodeDisplay
        }

        tvNextClassCourse.text = titleDisplay
        tvNextClassTime.text = "${sched.startTime} – ${sched.endTime}"
        val venue = if (sched.location.isNotBlank()) sched.location else "Online"
        tvNextClassVenue.text = venue
        chipNextClassStatus.text = chipText.ifBlank { "Scheduled" }

        cardNextClass.contentDescription = "Next class: $courseCodeDisplay, $venue, ${sched.startTime} to ${sched.endTime}, $chipText"
    }

    private fun loadRemindersData() {
        val uid = auth.currentUser?.uid ?: return

        database.getReference("users").child(uid).child("reminders")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val list = mutableListOf<Reminder>()
                    for (child in snapshot.children) {
                        val r = child.getValue(Reminder::class.java)
                        if (r != null) {
                            val keyId = child.key.orEmpty()
                            val isDone = child.child("isDone").getValue(Boolean::class.java)
                                ?: child.child("isCompleted").getValue(Boolean::class.java)
                                ?: r.getResolvedIsDone()
                            val migrated = r.copy(id = keyId, reminderId = keyId, isDone = isDone, isCompleted = isDone).migrated()
                            LocalReminderStore.getInstance(this@HomeActivity).saveReminder(migrated)
                            if (!isDone) {
                                list.add(migrated)
                            }
                        }
                    }
                    activeReminders = list
                    updateDueSoonCard()
                }

                override fun onCancelled(error: DatabaseError) {}
            })
    }

    private fun updateDueSoonCard() {
        llDueSoonList.removeAllViews()

        if (activeReminders.isEmpty()) {
            layoutDueSoonEmpty.visibility = View.VISIBLE
            llDueSoonList.visibility = View.GONE
            return
        }

        layoutDueSoonEmpty.visibility = View.GONE
        llDueSoonList.visibility = View.VISIBLE

        val nowMs = System.currentTimeMillis()

        // Overdue first, then by due time
        val sorted = activeReminders.sortedWith(
            compareBy(
                { val due = it.getResolvedDueAt(); if (due in 1 until nowMs) 0 else 1 },
                { val due = it.getResolvedDueAt(); if (due > 0) due else Long.MAX_VALUE }
            )
        ).take(3)

        val inflater = LayoutInflater.from(this)

        for (reminder in sorted) {
            val itemView = inflater.inflate(R.layout.item_home_due_soon, llDueSoonList, false)
            val btnCheck = itemView.findViewById<View>(R.id.btnCheckReminder)
            val ivCheck = itemView.findViewById<ImageView>(R.id.ivCheckIcon)
            val tvTitle = itemView.findViewById<TextView>(R.id.tvDueSoonTitle)
            val tvSubtitle = itemView.findViewById<TextView>(R.id.tvDueSoonSubtitle)
            val tvTime = itemView.findViewById<TextView>(R.id.tvDueSoonTime)
            val tvPriority = itemView.findViewById<TextView>(R.id.tvDueSoonPriority)

            tvTitle.text = reminder.title
            val courseText = reminder.subject.ifBlank { "Course" }
            tvSubtitle.text = "$courseText · ${reminder.type}"

            val dueAt = reminder.getResolvedDueAt()
            val isOverdue = dueAt in 1 until nowMs

            if (isOverdue) {
                tvTime.text = "Overdue"
                tvTime.setTextColor(ContextCompat.getColor(this, R.color.color_error))
            } else if (reminder.time.isNotBlank()) {
                tvTime.text = reminder.time
                tvTime.setTextColor(ContextCompat.getColor(this, R.color.color_text_secondary))
            } else {
                tvTime.text = "Due soon"
                tvTime.setTextColor(ContextCompat.getColor(this, R.color.color_text_secondary))
            }

            val priorityWord = reminder.priority.ifBlank { "Medium" }
            tvPriority.text = priorityWord
            if (priorityWord.equals("High", ignoreCase = true) || isOverdue) {
                tvPriority.setTextColor(ContextCompat.getColor(this, R.color.color_error))
            } else {
                tvPriority.setTextColor(ContextCompat.getColor(this, R.color.color_text_secondary))
            }

            btnCheck.setOnClickListener {
                ivCheck.setImageResource(R.drawable.ic_check_circle_done)
                ivCheck.setColorFilter(ContextCompat.getColor(this, R.color.color_primary))
                markReminderDone(reminder)
            }

            itemView.setOnClickListener { openTasksScreen() }

            llDueSoonList.addView(itemView)
        }
    }

    private fun markReminderDone(reminder: Reminder) {
        val uid = auth.currentUser?.uid ?: return
        val reminderId = reminder.getResolvedId()
        if (reminderId.isBlank()) return

        val ref = database.getReference("users").child(uid).child("reminders").child(reminderId)
        val updates = mapOf(
            "isDone" to true,
            "isCompleted" to true
        )

        ref.updateChildren(updates).addOnSuccessListener {
            VibrationHelper.vibrate(this, 40L)
            LocalReminderStore.getInstance(this).markDone(reminderId)
            ReminderScheduler.cancelReminder(this, reminderId)
            ReminderScheduler.cancelSnooze(this, reminderId)
            NotificationManagerCompat.from(this).cancel(reminderId.hashCode())

            Snackbar.make(findViewById(android.R.id.content), "Marked as done", Snackbar.LENGTH_LONG)
                .setAction("Undo") {
                    ref.updateChildren(mapOf("isDone" to false, "isCompleted" to false))
                    val restored = reminder.copy(isDone = false, isCompleted = false)
                    LocalReminderStore.getInstance(this).saveReminder(restored)
                    ReminderScheduler.scheduleReminder(this, restored)
                }
                .setActionTextColor(ContextCompat.getColor(this, R.color.color_primary))
                .show()
        }.addOnFailureListener { error ->
            Toast.makeText(this, "Failed to update: ${error.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun observeHomeProgress() {
        val uid = auth.currentUser?.uid ?: return

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                notesRepository.getOverallStatsFlow(uid).collect { stats ->
                    val totalLectures = stats.totalLectureNotes
                    val completedLectures = stats.completedLectureNotes
                    val totalAudio = stats.totalAudioNotes
                    val listenedAudio = stats.listenedAudioNotes

                    if (totalLectures == 0 && totalAudio == 0) {
                        layoutProgressContent.visibility = View.GONE
                        layoutProgressEmpty.visibility = View.VISIBLE
                    } else {
                        layoutProgressEmpty.visibility = View.GONE
                        layoutProgressContent.visibility = View.VISIBLE

                        tvProgressLectureCount.text = "$completedLectures of $totalLectures"
                        pbProgressLecture.progress = if (totalLectures > 0) {
                            (completedLectures * 100) / totalLectures
                        } else 0

                        tvProgressAudioCount.text = "$listenedAudio of $totalAudio"
                        pbProgressAudio.progress = if (totalAudio > 0) {
                            (listenedAudio * 100) / totalAudio
                        } else 0
                    }
                }
            }
        }
    }

    private fun loadContinueMaterial() {
        val uid = auth.currentUser?.uid ?: return
        lifecycleScope.launch {
            val latestNote = notesRepository.getLatestLectureNote(uid)
            val latestAudio = notesRepository.getLatestAudioNote(uid)

            if (latestNote == null && latestAudio == null) {
                layoutResumeContent.visibility = View.GONE
                layoutResumeEmpty.visibility = View.VISIBLE
                btnResumeMaterial.visibility = View.GONE
                return@launch
            }

            layoutResumeEmpty.visibility = View.GONE
            layoutResumeContent.visibility = View.VISIBLE
            btnResumeMaterial.visibility = View.VISIBLE

            if (latestNote != null && (latestAudio == null || latestNote.uploadedAt >= latestAudio.createdAt)) {
                tvResumeTitle.text = latestNote.title
                val pageText = if (latestNote.lastPage > 0) "Page ${latestNote.lastPage}" else "Not started"
                tvResumePosition.text = pageText
                btnResumeMaterial.setOnClickListener {
                    val intent = Intent(this@HomeActivity, LectureNoteReaderActivity::class.java).apply {
                        putExtra("EXTRA_NOTE_ID", latestNote.id)
                        putExtra("EXTRA_USER_ID", latestNote.userId)
                        putExtra("EXTRA_COURSE_ID", latestNote.courseId)
                        putExtra("EXTRA_TITLE", latestNote.title)
                        putExtra("EXTRA_FILE_PATH", latestNote.relativePath)
                        putExtra("EXTRA_FILE_TYPE", latestNote.fileType)
                        putExtra("EXTRA_LAST_PAGE", latestNote.lastPage)
                        putExtra("EXTRA_COURSE_HEADER", latestNote.courseId)
                    }
                    startActivity(intent)
                }
            } else if (latestAudio != null) {
                tvResumeTitle.text = latestAudio.title
                val posLeftMs = (latestAudio.durationMs - latestAudio.lastPositionMs).coerceAtLeast(0)
                val durMin = posLeftMs / 1000 / 60
                val durSec = (posLeftMs / 1000) % 60
                val posLeftStr = String.format(Locale.getDefault(), "%d:%02d left", durMin, durSec)
                tvResumePosition.text = posLeftStr
                btnResumeMaterial.setOnClickListener {
                    val durTotalMin = latestAudio.durationMs / 1000 / 60
                    val durTotalSec = (latestAudio.durationMs / 1000) % 60
                    val durStr = String.format(Locale.getDefault(), "%02d:%02d", durTotalMin, durTotalSec)
                    val intent = Intent(this@HomeActivity, AudioPlayerActivity::class.java).apply {
                        putExtra("EXTRA_AUDIO_ID", latestAudio.id)
                        putExtra("EXTRA_USER_ID", latestAudio.userId)
                        putExtra("EXTRA_TITLE", latestAudio.title)
                        putExtra("EXTRA_SUBTITLE", "${latestAudio.courseId} · $durStr")
                        putExtra("EXTRA_FILE_PATH", latestAudio.relativePath)
                        putExtra("EXTRA_LAST_POSITION_MS", latestAudio.lastPositionMs)
                        putExtra("EXTRA_IS_LISTENED", latestAudio.isListened)
                    }
                    startActivity(intent)
                }
            }
        }
    }

    private fun parseTimeInMinutes(timeStr: String): Int {
        if (timeStr.isBlank()) return 8 * 60
        return try {
            val date = SimpleDateFormat("h:mm a", Locale.US).parse(timeStr.trim())
            if (date != null) {
                val cal = Calendar.getInstance().apply { time = date }
                cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            } else 8 * 60
        } catch (_: Exception) {
            try {
                val date24 = SimpleDateFormat("H:mm", Locale.US).parse(timeStr.trim())
                if (date24 != null) {
                    val cal = Calendar.getInstance().apply { time = date24 }
                    cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                } else 8 * 60
            } catch (_: Exception) {
                8 * 60
            }
        }
    }

    private fun openProgressScreen() {
        startActivity(Intent(this, ProgressActivity::class.java))
    }

    private fun openScheduleScreen() {
        startActivity(Intent(this, ScheduleActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        })
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun openTasksScreen() {
        startActivity(Intent(this, TasksActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        })
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun openVoiceScreen() {
        VoiceBottomSheetDialogFragment.show(this, "Home")
    }

    override fun onResume() {
        super.onResume()
        findViewById<VoiceClassBottomNavView>(R.id.bottomNavigation)?.selectedItemId = R.id.nav_home
        loadContinueMaterial()
    }
}
