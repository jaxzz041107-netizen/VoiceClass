package com.example.voiceclass

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.voiceclass.stt.PdfToSpeechManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CourseMaterialsActivity : BaseActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase

    // Top Bar & Navigation
    private lateinit var tvCourseCode: TextView
    private lateinit var tvCourseName: TextView
    private lateinit var btnHeaderAction: Button

    // Segmented Switcher
    private lateinit var btnTabLectureNotes: TextView
    private lateinit var btnTabAudioNotes: TextView

    // Containers
    private lateinit var layoutLectureNotesContainer: View
    private lateinit var layoutAudioNotesContainer: View

    // Course Info Card Views
    private lateinit var tvLecturerName: TextView
    private lateinit var tvClassDetails: TextView
    private lateinit var tvNotesCompletedCount: TextView
    private lateinit var pbNotesCompleted: ProgressBar

    // Lecture Notes
    private lateinit var tvLectureNotesSectionHeader: TextView
    private lateinit var llLectureNotesList: LinearLayout
    private lateinit var layoutEmptyLectureNotes: View

    // Audio Notes
    private lateinit var tvAudioNotesSectionHeader: TextView
    private lateinit var llAudioNotesList: LinearLayout
    private lateinit var layoutEmptyAudioNotes: View
    private lateinit var btnUploadAudioFile: Button

    // Audio Filters
    private lateinit var btnFilterAll: TextView
    private lateinit var btnFilterFavourites: TextView
    private lateinit var btnFilterRecorded: TextView
    private lateinit var btnFilterUploaded: TextView

    // State Variables
    private var currentCourseId: String = ""
    private var currentCourseCode: String = "CSP650"
    private var currentCourseName: String = "Final Year Project"
    private var currentVenue: String = "TH05"
    private var currentClassTime: String = "10 AM - 12 PM"
    private var currentLecturer: String = "Dr. Rozi"
    private var currentDayOfWeek: String = "Mon"

    private var activeTabPosition = 0 // 0 = Lecture notes, 1 = Audio notes
    private var activeAudioFilter = AudioFilter.ALL

    private lateinit var notesRepository: NotesRepository
    private lateinit var fileStorageManager: FileStorageManager

    private val allLectureNotes = mutableListOf<LectureNoteEntity>()
    private val allAudioNotes = mutableListOf<AudioNoteEntity>()
    private var audioJob: Job? = null

    private val recordLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            Toast.makeText(this, "Recording added to audio notes", Toast.LENGTH_SHORT).show()
        }
    }

    private val audioFilePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            uploadAudioFile(uri)
        }
    }

    private val lectureNoteFilePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            showUploadLectureNoteDialog(uri)
        }
    }

    enum class AudioFilter {
        ALL, FAVOURITES, RECORDED, UPLOADED
    }

    companion object {
        const val EXTRA_COURSE_ID = "EXTRA_COURSE_ID"
        const val EXTRA_COURSE_CODE = "EXTRA_COURSE_CODE"
        const val EXTRA_COURSE_NAME = "EXTRA_COURSE_NAME"
        private const val DB_URL = "https://voiceclass-29816-default-rtdb.asia-southeast1.firebasedatabase.app"
        val SUPPORTED_NOTE_MIME_TYPES = arrayOf(
            "application/pdf",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_course_materials)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)
        notesRepository = NotesRepository.getInstance(applicationContext)
        fileStorageManager = FileStorageManager.getInstance(applicationContext)

        initViews()
        extractIntentData()
        setupEmptyStates()
        setupListeners()
        setupBottomNav()

        switchTab(0)
        observeCourseProgress()
        loadLectureNotes()
        loadAudioNotes()
    }

    private fun initViews() {
        tvCourseCode = findViewById(R.id.tvCourseCode)
        tvCourseName = findViewById(R.id.tvCourseName)
        btnHeaderAction = findViewById(R.id.btnHeaderAction)

        btnTabLectureNotes = findViewById(R.id.btnTabLectureNotes)
        btnTabAudioNotes = findViewById(R.id.btnTabAudioNotes)

        layoutLectureNotesContainer = findViewById(R.id.layoutLectureNotesContainer)
        layoutAudioNotesContainer = findViewById(R.id.layoutAudioNotesContainer)

        tvLecturerName = findViewById(R.id.tvLecturerName)
        tvClassDetails = findViewById(R.id.tvClassDetails)
        tvNotesCompletedCount = findViewById(R.id.tvNotesCompletedCount)
        pbNotesCompleted = findViewById(R.id.pbNotesCompleted)

        tvLectureNotesSectionHeader = findViewById(R.id.tvLectureNotesSectionHeader)
        llLectureNotesList = findViewById(R.id.llLectureNotesList)
        layoutEmptyLectureNotes = findViewById(R.id.layoutEmptyLectureNotes)

        tvAudioNotesSectionHeader = findViewById(R.id.tvAudioNotesSectionHeader)
        llAudioNotesList = findViewById(R.id.llAudioNotesList)
        layoutEmptyAudioNotes = findViewById(R.id.layoutEmptyAudioNotes)
        btnUploadAudioFile = findViewById(R.id.btnUploadAudioFile)

        btnFilterAll = findViewById(R.id.btnFilterAll)
        btnFilterFavourites = findViewById(R.id.btnFilterFavourites)
        btnFilterRecorded = findViewById(R.id.btnFilterRecorded)
        btnFilterUploaded = findViewById(R.id.btnFilterUploaded)
    }

    private fun setupEmptyStates() {
        layoutEmptyLectureNotes.findViewById<ImageView>(R.id.ivEmptyStateIcon)
            ?.setImageResource(R.drawable.ic_empty_box)
        layoutEmptyLectureNotes.findViewById<TextView>(R.id.tvEmptyStateTitle)?.text =
            "No lecture notes yet"
        layoutEmptyLectureNotes.findViewById<TextView>(R.id.tvEmptyStateDescription)?.text =
            "Upload slides or PDF notes for this course."
        layoutEmptyLectureNotes.findViewById<Button>(R.id.btnEmptyStateAction)?.apply {
            text = "Add lecture note"
            visibility = View.VISIBLE
            setOnClickListener {
                lectureNoteFilePickerLauncher.launch(SUPPORTED_NOTE_MIME_TYPES)
            }
        }

        layoutEmptyAudioNotes.findViewById<ImageView>(R.id.ivEmptyStateIcon)
            ?.setImageResource(R.drawable.ic_mic_line)
        layoutEmptyAudioNotes.findViewById<TextView>(R.id.tvEmptyStateTitle)?.text =
            "No audio notes yet"
        layoutEmptyAudioNotes.findViewById<TextView>(R.id.tvEmptyStateDescription)?.text =
            "Record a lecture or upload an audio file."
        layoutEmptyAudioNotes.findViewById<Button>(R.id.btnEmptyStateAction)?.apply {
            text = "Record lecture"
            visibility = View.VISIBLE
            setOnClickListener {
                launchRecordScreen()
            }
        }
    }

    private fun extractIntentData() {
        currentCourseId = intent.getStringExtra(EXTRA_COURSE_ID) ?: ""
        currentCourseCode = intent.getStringExtra(EXTRA_COURSE_CODE) ?: "CSP650"
        currentCourseName = intent.getStringExtra(EXTRA_COURSE_NAME) ?: "Final Year Project"
        currentVenue = intent.getStringExtra("EXTRA_VENUE") ?: "TH05"
        currentClassTime = intent.getStringExtra("EXTRA_CLASS_TIME") ?: "10 AM - 12 PM"
        currentLecturer = intent.getStringExtra("EXTRA_LECTURER_NAME") ?: "Dr. Rozi"
        currentDayOfWeek = intent.getStringExtra("EXTRA_DAY_OF_WEEK") ?: "Mon"

        if (currentLecturer.isBlank()) currentLecturer = "Dr. Rozi"
        if (currentVenue.isBlank()) currentVenue = "TH05"
        if (currentClassTime.isBlank()) currentClassTime = "10 AM - 12 PM"
        if (currentDayOfWeek.isBlank()) currentDayOfWeek = "Mon"

        tvCourseCode.text = currentCourseCode
        tvCourseName.text = currentCourseName

        tvLecturerName.text = currentLecturer
        tvClassDetails.text = "$currentDayOfWeek • $currentClassTime • $currentVenue"
    }

    private fun setupListeners() {
        findViewById<View>(R.id.btnBack).setOnClickListener {
            finish()
        }

        btnTabLectureNotes.setOnClickListener { switchTab(0) }
        btnTabAudioNotes.setOnClickListener { switchTab(1) }

        btnHeaderAction.setOnClickListener {
            if (activeTabPosition == 0) {
                lectureNoteFilePickerLauncher.launch(SUPPORTED_NOTE_MIME_TYPES)
            } else {
                launchRecordScreen()
            }
        }

        btnUploadAudioFile.setOnClickListener {
            audioFilePickerLauncher.launch(arrayOf("audio/*"))
        }

        btnFilterAll.setOnClickListener { applyAudioFilter(AudioFilter.ALL) }
        btnFilterFavourites.setOnClickListener { applyAudioFilter(AudioFilter.FAVOURITES) }
        btnFilterRecorded.setOnClickListener { applyAudioFilter(AudioFilter.RECORDED) }
        btnFilterUploaded.setOnClickListener { applyAudioFilter(AudioFilter.UPLOADED) }
    }

    private fun setupBottomNav() {
        val bottomNav = findViewById<VoiceClassBottomNavView>(R.id.bottomNavigation)
        setupBottomNavigation(bottomNav, R.id.nav_courses, "CourseDetail")
    }

    private fun switchTab(position: Int) {
        activeTabPosition = position
        val padHorizontal = (14 * resources.displayMetrics.density).toInt()
        val primaryColor = ContextCompat.getColor(this, R.color.color_primary)
        val secondaryTextColor = ContextCompat.getColor(this, R.color.color_text_secondary)
        val onPrimaryColor = ContextCompat.getColor(this, R.color.color_on_primary)

        if (position == 0) {
            btnTabLectureNotes.setBackgroundResource(R.drawable.bg_segment_selected)
            btnTabLectureNotes.setTextColor(primaryColor)
            btnTabLectureNotes.setTypeface(null, Typeface.BOLD)

            btnTabAudioNotes.setBackgroundResource(0)
            btnTabAudioNotes.setTextColor(secondaryTextColor)
            btnTabAudioNotes.setTypeface(null, Typeface.NORMAL)

            layoutLectureNotesContainer.visibility = View.VISIBLE
            layoutAudioNotesContainer.visibility = View.GONE

            btnHeaderAction.visibility = View.VISIBLE
            btnHeaderAction.text = "Add note"
            btnHeaderAction.contentDescription = "Add lecture note"
            btnHeaderAction.setTextColor(primaryColor)
            btnHeaderAction.setBackgroundResource(R.drawable.bg_button_outline)
            btnHeaderAction.backgroundTintList = null
            btnHeaderAction.setPadding(padHorizontal, 0, padHorizontal, 0)
        } else {
            btnTabLectureNotes.setBackgroundResource(0)
            btnTabLectureNotes.setTextColor(secondaryTextColor)
            btnTabLectureNotes.setTypeface(null, Typeface.NORMAL)

            btnTabAudioNotes.setBackgroundResource(R.drawable.bg_segment_selected)
            btnTabAudioNotes.setTextColor(primaryColor)
            btnTabAudioNotes.setTypeface(null, Typeface.BOLD)

            layoutLectureNotesContainer.visibility = View.GONE
            layoutAudioNotesContainer.visibility = View.VISIBLE

            btnHeaderAction.visibility = View.VISIBLE
            btnHeaderAction.text = "Record"
            btnHeaderAction.contentDescription = "Record lecture"
            btnHeaderAction.setTextColor(onPrimaryColor)
            btnHeaderAction.setBackgroundResource(R.drawable.bg_button_primary)
            btnHeaderAction.backgroundTintList = null
            btnHeaderAction.setPadding(padHorizontal, 0, padHorizontal, 0)
        }
    }

    private fun applyAudioFilter(filter: AudioFilter) {
        activeAudioFilter = filter

        val selectedBg = R.drawable.bg_filter_chip_selected
        val normalBg = R.drawable.bg_filter_chip_unselected
        val primaryColor = ContextCompat.getColor(this, R.color.color_primary)
        val normalColor = ContextCompat.getColor(this, R.color.color_text_secondary)

        fun styleChip(view: TextView, selected: Boolean) {
            view.setBackgroundResource(if (selected) selectedBg else normalBg)
            view.setTextColor(if (selected) primaryColor else normalColor)
            view.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
        }

        styleChip(btnFilterAll, filter == AudioFilter.ALL)
        styleChip(btnFilterFavourites, filter == AudioFilter.FAVOURITES)
        styleChip(btnFilterRecorded, filter == AudioFilter.RECORDED)
        styleChip(btnFilterUploaded, filter == AudioFilter.UPLOADED)

        loadAudioNotes()
    }

    private fun launchRecordScreen() {
        val intent = Intent(this, RecordLectureActivity::class.java).apply {
            putExtra(RecordLectureActivity.EXTRA_COURSE_ID, currentCourseId)
            putExtra(RecordLectureActivity.EXTRA_COURSE_CODE, currentCourseCode)
            putExtra(RecordLectureActivity.EXTRA_COURSE_NAME, currentCourseName)
        }
        recordLauncher.launch(intent)
    }

    // ==========================================
    // Lecture Notes Logic (Room + Local Storage)
    // ==========================================

    private fun loadLectureNotes() {
        val uid = auth.currentUser?.uid ?: return
        if (currentCourseId.isBlank()) return

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                notesRepository.getLectureNotes(currentCourseId, uid).collect { notes ->
                    allLectureNotes.clear()
                    allLectureNotes.addAll(notes)
                    updateLectureNotesUI()
                }
            }
        }
    }

    private fun observeCourseProgress() {
        val uid = auth.currentUser?.uid ?: return
        if (currentCourseId.isBlank()) return

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                notesRepository.getCourseProgressFlow(currentCourseId, uid).collect { stats ->
                    val total = stats.totalLectureNotes + stats.totalAudioNotes
                    val completed = stats.completedLectureNotes + stats.listenedAudioNotes
                    if (total == 0) {
                        tvNotesCompletedCount.text = "0 of 0 · No notes yet"
                        pbNotesCompleted.progress = 0
                    } else {
                        tvNotesCompletedCount.text = "$completed of $total · ${stats.progressPercent}%"
                        pbNotesCompleted.progress = stats.progressPercent
                    }
                }
            }
        }
    }

    private fun updateLectureNotesUI() {
        val totalCount = allLectureNotes.size

        tvLectureNotesSectionHeader.text = "Lecture notes • $totalCount"

        llLectureNotesList.removeAllViews()

        if (allLectureNotes.isEmpty()) {
            layoutEmptyLectureNotes.visibility = View.VISIBLE
            llLectureNotesList.visibility = View.GONE
        } else {
            layoutEmptyLectureNotes.visibility = View.GONE
            llLectureNotesList.visibility = View.VISIBLE

            for (note in allLectureNotes) {
                val cardView = LayoutInflater.from(this).inflate(R.layout.item_lecture_note_card, llLectureNotesList, false)
                val tvTitle = cardView.findViewById<TextView>(R.id.tvLectureNoteTitle)
                val tvSubtitle = cardView.findViewById<TextView>(R.id.tvLectureNoteSubtitle)
                val btnOptions = cardView.findViewById<View>(R.id.btnLectureNoteOptions)

                tvTitle.text = note.title

                val statusText = when {
                    note.isCompleted -> "Completed"
                    note.lastPage > 0 -> "In progress"
                    else -> "Not started"
                }

                val formattedSize = formatFileSize(note.sizeBytes)
                val subtitlePrefix = "${note.fileType} • $formattedSize • "
                val fullSubtitle = "$subtitlePrefix$statusText"
                val spannable = SpannableString(fullSubtitle)

                val statusColor = if (note.isCompleted) {
                    ContextCompat.getColor(this, R.color.color_success)
                } else {
                    ContextCompat.getColor(this, R.color.color_text_secondary)
                }
                spannable.setSpan(
                    ForegroundColorSpan(statusColor),
                    subtitlePrefix.length,
                    fullSubtitle.length,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                tvSubtitle.text = spannable

                cardView.setOnClickListener {
                    openLectureNote(note)
                }

                btnOptions.setOnClickListener {
                    showLectureNoteOptionsMenu(note)
                }

                llLectureNotesList.addView(cardView)
            }
        }
    }

    private fun openLectureNote(note: LectureNoteEntity) {
        val intent = Intent(this, LectureNoteReaderActivity::class.java).apply {
            putExtra("EXTRA_NOTE_ID", note.id)
            putExtra("EXTRA_USER_ID", note.userId)
            putExtra("EXTRA_COURSE_ID", note.courseId)
            putExtra("EXTRA_TITLE", note.title)
            putExtra("EXTRA_COURSE_HEADER", "$currentCourseCode · $currentCourseName")
            putExtra("EXTRA_FILE_PATH", note.relativePath)
            putExtra("EXTRA_FILE_TYPE", note.fileType)
            putExtra("EXTRA_LAST_PAGE", note.lastPage)
        }
        startActivity(intent)
    }

    private fun showLectureNoteOptionsMenu(note: LectureNoteEntity) {
        val options = arrayOf(
            "Open note",
            "🎧 Convert to Audio Note (Listen)",
            if (note.isCompleted) "Mark as in progress" else "Mark as completed",
            "Rename",
            "Delete note"
        )
        AlertDialog.Builder(this)
            .setTitle(note.title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openLectureNote(note)
                    1 -> convertLectureNoteToAudioNote(note)
                    2 -> toggleLectureNoteStatus(note)
                    3 -> showRenameLectureNoteDialog(note)
                    4 -> deleteLectureNote(note)
                }
            }
            .show()
    }

    private fun convertLectureNoteToAudioNote(note: LectureNoteEntity) {
        val uid = auth.currentUser?.uid ?: return
        val file = fileStorageManager.openAsFile(note.relativePath)
        if (!file.exists()) {
            Toast.makeText(this, "Lecture note file unavailable", Toast.LENGTH_SHORT).show()
            return
        }

        Toast.makeText(this, "Converting lecture note to Audio Note...", Toast.LENGTH_SHORT).show()
        val manager = PdfToSpeechManager.getInstance(applicationContext)
        val text = manager.extractTextFromDocument(file)

        val audioDir = File(filesDir, "audio_notes").apply { mkdirs() }
        val audioFile = File(audioDir, "CONVERTED_${System.currentTimeMillis()}.wav")

        manager.synthesizeTextToAudioFile(text, audioFile) { success ->
            runOnUiThread {
                if (success) {
                    lifecycleScope.launch {
                        notesRepository.saveUploadedAudio(
                            sourceUri = Uri.fromFile(audioFile),
                            userId = uid,
                            courseId = note.courseId,
                            title = "${note.title} (Audio)"
                        )
                        Toast.makeText(this@CourseMaterialsActivity, "Converted! Available in Audio Notes tab.", Toast.LENGTH_LONG).show()
                    }
                } else {
                    Toast.makeText(this@CourseMaterialsActivity, "Failed to convert note to audio", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun toggleLectureNoteStatus(note: LectureNoteEntity) {
        val uid = auth.currentUser?.uid ?: return
        lifecycleScope.launch {
            notesRepository.setLectureNoteCompleted(note.id, uid, !note.isCompleted)
        }
    }

    private fun showRenameLectureNoteDialog(note: LectureNoteEntity) {
        val uid = auth.currentUser?.uid ?: return
        val input = EditText(this).apply {
            setText(note.title)
            setSelection(note.title.length)
        }
        AlertDialog.Builder(this)
            .setTitle("Rename lecture note")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val newTitle = input.text.toString().trim()
                if (newTitle.isNotBlank()) {
                    lifecycleScope.launch {
                        notesRepository.renameLectureNote(note.id, uid, newTitle)
                        Toast.makeText(this@CourseMaterialsActivity, "Note renamed", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteLectureNote(note: LectureNoteEntity) {
        val uid = auth.currentUser?.uid ?: return
        AlertDialog.Builder(this)
            .setTitle("Delete lecture note")
            .setMessage("Delete '${note.title}' and its local file?")
            .setPositiveButton("Delete") { dialog, _ ->
                lifecycleScope.launch {
                    notesRepository.deleteLectureNote(note.id, uid)
                    Toast.makeText(this@CourseMaterialsActivity, "Lecture note deleted", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                }
            }
            .setNegativeButton("Cancel") { dialog, _ -> dialog.dismiss() }
            .show()
    }

    private fun showUploadLectureNoteDialog(fileUri: Uri) {
        val uid = auth.currentUser?.uid ?: return
        val (fileName, _) = fileStorageManager.queryFileMetadata(fileUri)
        val ext = fileStorageManager.getFileExtension(fileUri, fileName, "pdf")
        val detectedType = when (ext.lowercase(Locale.ROOT)) {
            "pdf" -> "PDF"
            "pptx", "ppt" -> "PPTX"
            "docx", "doc" -> "DOCX"
            else -> ext.uppercase(Locale.ROOT)
        }

        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_material, null)
        val btnPickFile = dialogView.findViewById<Button>(R.id.btnPickFileFromDevice)
        val etTitle = dialogView.findViewById<EditText>(R.id.etDialogMaterialTitle)
        val etDesc = dialogView.findViewById<EditText>(R.id.etDialogMaterialDesc)
        val etType = dialogView.findViewById<EditText>(R.id.etDialogMaterialType)
        val tvPicked = dialogView.findViewById<TextView>(R.id.tvPickedFileName)
        val layoutProgress = dialogView.findViewById<View>(R.id.layoutUploadProgress)
        val pbProgress = dialogView.findViewById<ProgressBar>(R.id.pbDialogUploadProgress)
        val tvStatus = dialogView.findViewById<TextView>(R.id.tvDialogUploadStatus)
        val btnCancel = dialogView.findViewById<Button>(R.id.btnDialogCancelMaterial)
        val btnSave = dialogView.findViewById<Button>(R.id.btnDialogSaveMaterial)

        tvPicked?.text = "File: $fileName"
        etTitle?.setText(fileName.substringBeforeLast('.'))
        etType?.setText(detectedType)
        etType?.isEnabled = false

        val dialog = BottomSheetDialog(this, R.style.VoiceBottomSheetDialogTheme)
        dialog.setContentView(dialogView)
        dialog.setCancelable(false)
        dialog.window?.setDimAmount(0.45f)
        @Suppress("DEPRECATION")
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.let { sheet ->
                sheet.elevation = 0f
                val behavior = BottomSheetBehavior.from(sheet)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
            }
        }

        var uploadJob: Job? = null

        btnPickFile?.setOnClickListener {
            uploadJob?.cancel()
            dialog.dismiss()
            lectureNoteFilePickerLauncher.launch(SUPPORTED_NOTE_MIME_TYPES)
        }

        btnCancel.setOnClickListener {
            uploadJob?.cancel()
            dialog.dismiss()
        }

        btnSave.setOnClickListener {
            val title = etTitle.text.toString().trim().ifBlank { fileName.substringBeforeLast('.') }
            val desc = etDesc.text.toString().trim()

            btnSave.isEnabled = false
            layoutProgress.visibility = View.VISIBLE
            pbProgress.progress = 0
            tvStatus.text = "Copying file into internal storage..."

            uploadJob = lifecycleScope.launch {
                val result = notesRepository.saveLectureNote(
                    sourceUri = fileUri,
                    userId = uid,
                    courseId = currentCourseId,
                    title = title,
                    description = desc,
                    onProgress = { progress ->
                        runOnUiThread {
                            pbProgress.progress = (progress * 100).toInt()
                            tvStatus.text = "Copying file: ${(progress * 100).toInt()}%"
                        }
                    }
                )

                if (result.isSuccess) {
                    Toast.makeText(this@CourseMaterialsActivity, "Lecture note uploaded successfully!", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                } else {
                    btnSave.isEnabled = true
                    layoutProgress.visibility = View.GONE
                    val msg = result.exceptionOrNull()?.message ?: "Upload failed"
                    Toast.makeText(this@CourseMaterialsActivity, msg, Toast.LENGTH_LONG).show()
                }
            }
        }

        dialog.show()
    }

    private fun formatFileSize(bytes: Long): String {
        if (bytes <= 0) return "0 KB"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return if (mb >= 1.0) {
            String.format(Locale.getDefault(), "%.1f MB", mb)
        } else {
            String.format(Locale.getDefault(), "%.0f KB", kb)
        }
    }

    // ==========================================
    // Audio Notes Logic (Room + Local Storage)
    // ==========================================

    private fun loadAudioNotes() {
        val uid = auth.currentUser?.uid ?: return
        if (currentCourseId.isBlank()) return

        audioJob?.cancel()
        audioJob = lifecycleScope.launch {
            val repoFilter = when (activeAudioFilter) {
                AudioFilter.ALL -> AudioFilterType.ALL
                AudioFilter.FAVOURITES -> AudioFilterType.FAVOURITES
                AudioFilter.RECORDED -> AudioFilterType.RECORDED
                AudioFilter.UPLOADED -> AudioFilterType.UPLOADED
            }
            notesRepository.getAudioNotes(currentCourseId, uid, repoFilter).collect { notes ->
                allAudioNotes.clear()
                allAudioNotes.addAll(notes)
                renderAudioNoteCards()
            }
        }
    }

    private fun renderAudioNoteCards() {
        tvAudioNotesSectionHeader.text = "Audio notes • ${allAudioNotes.size}"
        llAudioNotesList.removeAllViews()

        if (allAudioNotes.isEmpty()) {
            layoutEmptyAudioNotes.visibility = View.VISIBLE
            llAudioNotesList.visibility = View.GONE
        } else {
            layoutEmptyAudioNotes.visibility = View.GONE
            llAudioNotesList.visibility = View.VISIBLE

            val dateFormat = SimpleDateFormat("d MMM", Locale.getDefault())

            for (note in allAudioNotes) {
                val cardView = LayoutInflater.from(this).inflate(R.layout.item_audio_note_card, llAudioNotesList, false)
                val tvTitle = cardView.findViewById<TextView>(R.id.tvAudioNoteTitle)
                val tvSubtitle = cardView.findViewById<TextView>(R.id.tvAudioNoteSubtitle)
                val ivFav = cardView.findViewById<ImageButton>(R.id.ivAudioNoteFavourite)
                val btnOptions = cardView.findViewById<View>(R.id.btnAudioNoteOptions)

                val displaySource = if (note.source.equals("RECORDED", ignoreCase = true)) "Recorded" else "Uploaded"
                val durationStr = formatDuration(note.durationMs)
                val dateStr = dateFormat.format(Date(note.createdAt))

                tvTitle.text = note.title
                tvSubtitle.text = "$displaySource • $durationStr • $dateStr"

                ivFav.visibility = View.VISIBLE
                if (note.isFavourite) {
                    ivFav.setImageResource(R.drawable.ic_star_filled)
                    ivFav.contentDescription = "Remove from favourites"
                } else {
                    ivFav.setImageResource(R.drawable.ic_star_line)
                    ivFav.contentDescription = "Add to favourites"
                }

                cardView.setOnClickListener {
                    openAudioPlayer(note)
                }

                ivFav.setOnClickListener {
                    toggleAudioFavourite(note)
                }

                btnOptions.setOnClickListener {
                    showAudioNoteBottomSheet(note)
                }

                llAudioNotesList.addView(cardView)
            }
        }
    }

    private fun openAudioPlayer(note: AudioNoteEntity) {
        val durationStr = formatDuration(note.durationMs)
        val intent = Intent(this, AudioPlayerActivity::class.java).apply {
            putExtra("EXTRA_AUDIO_ID", note.id)
            putExtra("EXTRA_USER_ID", note.userId)
            putExtra("EXTRA_TITLE", note.title)
            putExtra("EXTRA_SUBTITLE", "$currentCourseCode · $durationStr")
            putExtra("EXTRA_FILE_PATH", note.relativePath)
            putExtra("EXTRA_LAST_POSITION_MS", note.lastPositionMs)
            putExtra("EXTRA_IS_LISTENED", note.isListened)
        }
        startActivity(intent)
    }

    private fun toggleAudioFavourite(note: AudioNoteEntity) {
        val uid = auth.currentUser?.uid ?: return
        lifecycleScope.launch {
            notesRepository.setAudioFavourite(note.id, uid, !note.isFavourite)
        }
    }

    private fun showAudioNoteBottomSheet(note: AudioNoteEntity) {
        val durationStr = formatDuration(note.durationMs)
        val dialog = AudioNoteBottomSheetDialog.newInstance(
            note.title,
            "$currentCourseCode · $durationStr",
            note.isFavourite
        )

        dialog.onPlayListener = {
            openAudioPlayer(note)
        }

        dialog.onRenameListener = {
            showRenameAudioDialog(note)
        }

        dialog.onFavouriteListener = {
            toggleAudioFavourite(note)
        }

        dialog.onChangeSubjectListener = {
            showChangeSubjectDialog(note)
        }

        dialog.onDeleteListener = {
            deleteAudioNote(note)
        }

        dialog.show(supportFragmentManager, "AudioNoteOptions")
    }

    private fun showRenameAudioDialog(note: AudioNoteEntity) {
        val uid = auth.currentUser?.uid ?: return
        val input = EditText(this).apply {
            setText(note.title)
            setSelection(note.title.length)
        }
        AlertDialog.Builder(this)
            .setTitle("Rename audio note")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val newTitle = input.text.toString().trim()
                if (newTitle.isNotBlank()) {
                    lifecycleScope.launch {
                        notesRepository.renameAudioNote(note.id, uid, newTitle)
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showChangeSubjectDialog(note: AudioNoteEntity) {
        val uid = auth.currentUser?.uid ?: return
        database.getReference("users").child(uid).child("courses")
            .addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val courses = mutableListOf<Course>()
                    for (child in snapshot.children) {
                        val c = child.getValue(Course::class.java)
                        if (c != null) courses.add(c)
                    }

                    if (courses.isEmpty()) {
                        Toast.makeText(this@CourseMaterialsActivity, "No other courses found.", Toast.LENGTH_SHORT).show()
                        return
                    }

                    val items = courses.map { "${it.courseCode} - ${it.courseName}" }.toTypedArray()
                    AlertDialog.Builder(this@CourseMaterialsActivity)
                        .setTitle("Select course")
                        .setItems(items) { _, which ->
                            val targetCourse = courses[which]
                            lifecycleScope.launch {
                                notesRepository.changeAudioNoteCourse(note.id, uid, targetCourse.courseId)
                                Toast.makeText(this@CourseMaterialsActivity, "Moved to ${targetCourse.courseCode}", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }

                override fun onCancelled(error: DatabaseError) {}
            })
    }

    private fun deleteAudioNote(note: AudioNoteEntity) {
        val uid = auth.currentUser?.uid ?: return
        AlertDialog.Builder(this)
            .setTitle("Delete audio note")
            .setMessage("Delete '${note.title}'?")
            .setPositiveButton("Delete") { dialog, _ ->
                lifecycleScope.launch {
                    val success = notesRepository.deleteAudioNote(note.id, uid)
                    if (success) {
                        Toast.makeText(this@CourseMaterialsActivity, "Audio note deleted", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this@CourseMaterialsActivity, "Failed to delete audio note", Toast.LENGTH_SHORT).show()
                    }
                }
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun uploadAudioFile(uri: Uri) {
        val uid = auth.currentUser?.uid ?: return
        val fileName = getFileName(uri)
        val defaultTitle = fileName.substringBeforeLast('.').ifBlank { "Audio note" }

        lifecycleScope.launch {
            Toast.makeText(this@CourseMaterialsActivity, "Uploading audio note...", Toast.LENGTH_SHORT).show()
            val result = notesRepository.saveUploadedAudio(
                sourceUri = uri,
                userId = uid,
                courseId = currentCourseId,
                title = defaultTitle
            )

            if (result.isSuccess) {
                Toast.makeText(this@CourseMaterialsActivity, "Audio file uploaded!", Toast.LENGTH_SHORT).show()
            } else {
                val errorMsg = result.exceptionOrNull()?.message ?: "Upload failed"
                Toast.makeText(this@CourseMaterialsActivity, errorMsg, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "00:00"
        val totalSeconds = durationMs / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
    }

    private fun getFileName(uri: Uri): String {
        var name = ""
        try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index != -1) name = cursor.getString(index)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return name.ifBlank { uri.lastPathSegment ?: "File" }
    }

    override fun onResume() {
        super.onResume()
        findViewById<VoiceClassBottomNavView>(R.id.bottomNavigation)?.selectedItemId = R.id.nav_courses
    }
}
