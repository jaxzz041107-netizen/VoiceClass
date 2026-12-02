package com.example.voiceclass

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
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

class CoursesActivity : BaseActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase
    private lateinit var notesRepository: NotesRepository

    private lateinit var layoutEmptyState: View
    private lateinit var layoutCoursesContainer: View
    private lateinit var llCoursesList: LinearLayout
    private lateinit var tvCourseCountBadge: TextView
    private val allCourses = mutableListOf<Course>()

    companion object {
        private const val TAG = "VoiceClassDB"
        private const val DB_URL = "https://voiceclass-29816-default-rtdb.asia-southeast1.firebasedatabase.app"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_courses)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)
        notesRepository = NotesRepository.getInstance(applicationContext)

        layoutEmptyState = findViewById(R.id.layoutEmptyState)
        layoutCoursesContainer = findViewById(R.id.layoutCoursesContainer)
        llCoursesList = findViewById(R.id.llCoursesList)
        tvCourseCountBadge = findViewById(R.id.tvCourseCountBadge)

        val btnAddCourseHeader = findViewById<Button>(R.id.btnAddCourseHeader)

        layoutEmptyState.findViewById<TextView>(R.id.tvEmptyStateTitle)?.text = "No courses yet"
        layoutEmptyState.findViewById<TextView>(R.id.tvEmptyStateDescription)?.text =
            "Add a course to start adding lecture notes and audio notes."
        val btnAddCourseEmpty = layoutEmptyState.findViewById<Button>(R.id.btnEmptyStateAction)
        btnAddCourseEmpty?.apply {
            text = "Add course"
            visibility = View.VISIBLE
            setOnClickListener { showAddCourseDialog() }
        }

        findViewById<EditText>(R.id.etSearchCourses).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (allCourses.isNotEmpty()) {
                    val query = s?.toString()?.trim().orEmpty()
                    renderCourseCards(allCourses.filter { course ->
                        course.courseCode.contains(query, true) || course.courseName.contains(query, true) ||
                            course.lecturerName.contains(query, true)
                    })
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        val bottomNav = findViewById<VoiceClassBottomNavView>(R.id.bottomNavigation)
        setupBottomNavigation(bottomNav, R.id.nav_courses, "Courses")

        btnAddCourseHeader?.setOnClickListener {
            showAddCourseDialog()
        }

        loadUserCourses()
    }

    private fun createCourseBottomSheet(dialogView: View): BottomSheetDialog {
        val dialog = BottomSheetDialog(this, R.style.VoiceBottomSheetDialogTheme)
        dialog.setContentView(dialogView)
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
        return dialog
    }

    private fun showAddCourseDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_course, null)
        val etCourseCode = dialogView.findViewById<EditText>(R.id.etDialogCourseCode)
        val etCourseName = dialogView.findViewById<EditText>(R.id.etDialogCourseName)
        val etLecturerName = dialogView.findViewById<EditText>(R.id.etDialogLecturerName)
        val etClassTime = dialogView.findViewById<EditText>(R.id.etDialogClassTime)
        val etVenue = dialogView.findViewById<EditText>(R.id.etDialogVenue)
        val btnCancel = dialogView.findViewById<Button>(R.id.btnDialogCancel)
        val btnSave = dialogView.findViewById<Button>(R.id.btnDialogSave)

        val dialog = createCourseBottomSheet(dialogView)

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        btnSave.setOnClickListener {
            val courseCode = etCourseCode.text.toString().trim()
            val courseName = etCourseName.text.toString().trim()
            val lecturerName = etLecturerName.text.toString().trim()
            val classTime = etClassTime.text.toString().trim()
            val venue = etVenue.text.toString().trim()

            if (courseCode.isBlank()) {
                etCourseCode.error = "Course code is required"
                etCourseCode.requestFocus()
                return@setOnClickListener
            }

            if (courseName.isBlank()) {
                etCourseName.error = "Course name is required"
                etCourseName.requestFocus()
                return@setOnClickListener
            }

            val uid = auth.currentUser?.uid
            if (uid == null) {
                Toast.makeText(this, "User not authenticated. Please sign in.", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                return@setOnClickListener
            }

            btnSave.isEnabled = false

            val coursesRef = database.getReference("users").child(uid).child("courses")
            val courseId = coursesRef.push().key

            if (courseId == null) {
                btnSave.isEnabled = true
                Toast.makeText(this, "Failed to generate course ID.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val course = Course(
                courseId = courseId,
                courseCode = courseCode,
                courseName = courseName,
                lecturerName = lecturerName,
                venue = venue,
                classTime = classTime
            )

            coursesRef.child(courseId).setValue(course)
            FirestoreManager.saveCourse(uid, course) { _, _ -> }

            Log.d(TAG, "Course $courseCode successfully saved under users/$uid/courses/$courseId and Cloud Firestore")
            Toast.makeText(this, "Course added successfully!", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun showEditCourseDialog(course: Course) {
        val uid = auth.currentUser?.uid ?: return

        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_course, null)
        val tvHeader = dialogView.findViewById<TextView>(R.id.tvDialogCourseHeader)
        val etCourseCode = dialogView.findViewById<EditText>(R.id.etDialogCourseCode)
        val etCourseName = dialogView.findViewById<EditText>(R.id.etDialogCourseName)
        val etLecturerName = dialogView.findViewById<EditText>(R.id.etDialogLecturerName)
        val etClassTime = dialogView.findViewById<EditText>(R.id.etDialogClassTime)
        val etVenue = dialogView.findViewById<EditText>(R.id.etDialogVenue)
        val btnCancel = dialogView.findViewById<Button>(R.id.btnDialogCancel)
        val btnSave = dialogView.findViewById<Button>(R.id.btnDialogSave)

        tvHeader.text = "Edit course"
        btnSave.text = "Save changes"

        etCourseCode.setText(course.courseCode)
        etCourseName.setText(course.courseName)
        etLecturerName.setText(course.lecturerName)
        etClassTime.setText(course.classTime)
        etVenue.setText(course.venue)

        val dialog = createCourseBottomSheet(dialogView)

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        btnSave.setOnClickListener {
            val courseCode = etCourseCode.text.toString().trim()
            val courseName = etCourseName.text.toString().trim()
            val lecturerName = etLecturerName.text.toString().trim()
            val classTime = etClassTime.text.toString().trim()
            val venue = etVenue.text.toString().trim()

            if (courseCode.isBlank()) {
                etCourseCode.error = "Course code is required"
                etCourseCode.requestFocus()
                return@setOnClickListener
            }

            if (courseName.isBlank()) {
                etCourseName.error = "Course name is required"
                etCourseName.requestFocus()
                return@setOnClickListener
            }

            btnSave.isEnabled = false

            val updatedCourse = course.copy(
                courseCode = courseCode,
                courseName = courseName,
                lecturerName = lecturerName,
                venue = venue,
                classTime = classTime
            )

            database.getReference("users").child(uid).child("courses").child(course.courseId)
                .setValue(updatedCourse)
            FirestoreManager.saveCourse(uid, updatedCourse) { _, _ -> }

            Log.d(TAG, "Course ${course.courseId} successfully updated in Firestore and RTDB")
            Toast.makeText(this, "Course updated successfully!", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun confirmDeleteCourse(course: Course) {
        val uid = auth.currentUser?.uid ?: return

        AlertDialog.Builder(this)
            .setTitle("Delete course")
            .setMessage("Are you sure you want to delete '${course.courseCode} - ${course.courseName}' and all its notes?")
            .setPositiveButton("Delete") { dialog, _ ->
                database.getReference("users").child(uid).child("courses").child(course.courseId)
                    .removeValue()
                FirestoreManager.deleteCourse(uid, course.courseId) { }

                Log.d(TAG, "Course ${course.courseId} successfully deleted")
                Toast.makeText(this, "Course deleted successfully", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel") { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }

    private fun showCourseOptionsDialog(course: Course) {
        val options = arrayOf("View course", "Edit course", "Delete course")
        AlertDialog.Builder(this)
            .setTitle("${course.courseCode} · ${course.courseName}")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openCourseMaterials(course)
                    1 -> showEditCourseDialog(course)
                    2 -> confirmDeleteCourse(course)
                }
            }
            .show()
    }

    private fun loadUserCourses() {
        val uid = auth.currentUser?.uid ?: run {
            showCoursesErrorState()
            return
        }

        try {
            database.getReference("users").child(uid).child("courses")
                .addValueEventListener(object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        try {
                            val courseList = mutableListOf<Course>()
                            for (courseSnapshot in snapshot.children) {
                                val course = courseSnapshot.getValue(Course::class.java)
                                if (course != null) {
                                    courseList.add(course)
                                }
                            }

                            allCourses.clear()
                            allCourses.addAll(courseList)
                            tvCourseCountBadge.text = "Enrolled · ${courseList.size}"

                            if (courseList.isEmpty()) {
                                layoutEmptyState.visibility = View.VISIBLE
                                layoutCoursesContainer.visibility = View.GONE
                            } else {
                                layoutEmptyState.visibility = View.GONE
                                layoutCoursesContainer.visibility = View.VISIBLE
                                val query = findViewById<EditText>(R.id.etSearchCourses).text.toString().trim()
                                renderCourseCards(courseList.filter { course ->
                                    course.courseCode.contains(query, true) || course.courseName.contains(query, true) ||
                                        course.lecturerName.contains(query, true)
                                })
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Parsing courses error: ${e.message}", e)
                            showCoursesErrorState()
                        }
                    }

                    override fun onCancelled(error: DatabaseError) {
                        Log.e(TAG, "Database error reading courses: ${error.message}", error.toException())
                        showCoursesErrorState()
                    }
                })
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach database listener: ${e.message}", e)
            showCoursesErrorState()
        }
    }

    private fun showCoursesErrorState() {
        startActivity(Intent(this, CoursesLoadErrorActivity::class.java))
        finish()
    }

    private fun renderCourseCards(courses: List<Course>) {
        llCoursesList.removeAllViews()

        if (courses.isEmpty()) {
            llCoursesList.addView(TextView(this).apply {
                text = "No matching courses"
                textSize = 15f
                setTextColor(ContextCompat.getColor(this@CoursesActivity, R.color.color_text_secondary))
                gravity = Gravity.CENTER
                setPadding(0, 36, 0, 36)
            })
            return
        }

        for (course in courses) {
            val cardView = LayoutInflater.from(this).inflate(R.layout.item_course_card, llCoursesList, false)

            val tvBadge = cardView.findViewById<TextView>(R.id.tvCardCourseCodeBadge)
            val tvCourseCode = cardView.findViewById<TextView>(R.id.tvCardCourseCode)
            val tvCourseName = cardView.findViewById<TextView>(R.id.tvCardCourseName)
            val tvLecturerName = cardView.findViewById<TextView>(R.id.tvCardLecturerName)
            val tvClassTime = cardView.findViewById<TextView>(R.id.tvCardClassTime)
            val btnViewMaterials = cardView.findViewById<Button>(R.id.btnCardViewMaterials)

            val codeFormatted = course.courseCode.replace(" ", "")
            tvBadge.text = if (codeFormatted.length >= 6) {
                "${codeFormatted.substring(0, 3)}\n${codeFormatted.substring(3)}"
            } else {
                codeFormatted
            }

            tvCourseCode.text = course.courseCode
            tvCourseName.text = course.courseName

            if (course.lecturerName.isNotBlank()) {
                tvLecturerName.text = "Lecturer: ${course.lecturerName}"
                tvLecturerName.visibility = View.VISIBLE
            } else {
                tvLecturerName.visibility = View.GONE
            }

            if (course.classTime.isNotBlank()) {
                tvClassTime.text = course.classTime
            } else if (course.venue.isNotBlank()) {
                tvClassTime.text = course.venue
            }

            val tvProgress = cardView.findViewById<TextView>(R.id.tvCardProgressText)
            val pbProgress = cardView.findViewById<ProgressBar>(R.id.pbCardProgress)
            val uid = auth.currentUser?.uid

            if (uid != null) {
                lifecycleScope.launch {
                    repeatOnLifecycle(Lifecycle.State.STARTED) {
                        notesRepository.getCourseProgressFlow(course.courseId, uid).collect { stats ->
                            val total = stats.totalLectureNotes + stats.totalAudioNotes
                            val completed = stats.completedLectureNotes + stats.listenedAudioNotes
                            if (total == 0) {
                                tvProgress.text = "0 of 0 · No notes yet"
                                pbProgress.progress = 0
                            } else {
                                tvProgress.text = "$completed/$total · ${stats.progressPercent}%"
                                pbProgress.progress = stats.progressPercent
                            }
                        }
                    }
                }
            }

            btnViewMaterials.setOnClickListener {
                openCourseMaterials(course)
            }

            cardView.setOnLongClickListener {
                showCourseOptionsDialog(course)
                true
            }

            llCoursesList.addView(cardView)
        }
    }

    private fun openCourseMaterials(course: Course) {
        val intent = Intent(this, CourseMaterialsActivity::class.java).apply {
            putExtra(CourseMaterialsActivity.EXTRA_COURSE_ID, course.courseId)
            putExtra(CourseMaterialsActivity.EXTRA_COURSE_CODE, course.courseCode)
            putExtra(CourseMaterialsActivity.EXTRA_COURSE_NAME, course.courseName)
            putExtra("EXTRA_VENUE", course.venue)
            putExtra("EXTRA_CLASS_TIME", course.classTime)
            putExtra("EXTRA_LECTURER_NAME", course.lecturerName)
            putExtra("EXTRA_DAY_OF_WEEK", course.dayOfWeek)
        }
        startActivity(intent)
    }

    override fun onResume() {
        super.onResume()
        findViewById<VoiceClassBottomNavView>(R.id.bottomNavigation)?.selectedItemId = R.id.nav_courses
    }
}
