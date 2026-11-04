package com.example.voiceclass

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

class CoursesActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase

    private lateinit var layoutEmptyState: View
    private lateinit var layoutCoursesContainer: View
    private lateinit var llCoursesList: LinearLayout

    companion object {
        private const val TAG = "VoiceClassDB"
        private const val DB_URL = "https://voiceclass-29816-default-rtdb.asia-southeast1.firebasedatabase.app"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_courses)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)

        layoutEmptyState = findViewById(R.id.layoutEmptyState)
        layoutCoursesContainer = findViewById(R.id.layoutCoursesContainer)
        llCoursesList = findViewById(R.id.llCoursesList)

        val btnAddCourseHeader = findViewById<Button>(R.id.btnAddCourseHeader)
        val btnAddCourseEmpty = findViewById<Button>(R.id.btnAddCourseEmpty)

        val bottomNav = findViewById<BottomNavigationView>(R.id.bottomNavigation)
        setupBottomNavigation(bottomNav, R.id.nav_courses)

        btnAddCourseHeader?.setOnClickListener {
            showAddCourseDialog()
        }

        btnAddCourseEmpty?.setOnClickListener {
            showAddCourseDialog()
        }

        loadUserCourses()
    }

    private fun showAddCourseDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_course, null)
        val etCourseCode = dialogView.findViewById<EditText>(R.id.etDialogCourseCode)
        val etCourseName = dialogView.findViewById<EditText>(R.id.etDialogCourseName)
        val etLecturerName = dialogView.findViewById<EditText>(R.id.etDialogLecturerName)
        val btnCancel = dialogView.findViewById<Button>(R.id.btnDialogCancel)
        val btnSave = dialogView.findViewById<Button>(R.id.btnDialogSave)

        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        btnSave.setOnClickListener {
            val courseCode = etCourseCode.text.toString().trim()
            val courseName = etCourseName.text.toString().trim()
            val lecturerName = etLecturerName.text.toString().trim()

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
                lecturerName = lecturerName
            )

            coursesRef.child(courseId).setValue(course)
                .addOnSuccessListener {
                    Log.d(TAG, "Course $courseCode successfully saved under users/$uid/courses/$courseId")
                    Toast.makeText(this, "Course added successfully!", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                }
                .addOnFailureListener { error ->
                    btnSave.isEnabled = true
                    Log.e(TAG, "Failed to save course: ${error.message}", error)
                    Toast.makeText(this, "Failed to save course: ${error.message}", Toast.LENGTH_LONG).show()
                }
        }

        dialog.show()
    }

    private fun loadUserCourses() {
        val uid = auth.currentUser?.uid ?: return

        database.getReference("users").child(uid).child("courses")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val courseList = mutableListOf<Course>()
                    for (courseSnapshot in snapshot.children) {
                        val course = courseSnapshot.getValue(Course::class.java)
                        if (course != null) {
                            courseList.add(course)
                        }
                    }

                    if (courseList.isEmpty()) {
                        layoutEmptyState.visibility = View.VISIBLE
                        layoutCoursesContainer.visibility = View.GONE
                    } else {
                        layoutEmptyState.visibility = View.GONE
                        layoutCoursesContainer.visibility = View.VISIBLE
                        renderCourseCards(courseList)
                    }
                }

                override fun onCancelled(error: DatabaseError) {
                    Log.e(TAG, "Database error reading courses: ${error.message}", error.toException())
                    Toast.makeText(this@CoursesActivity, "Error loading courses: ${error.message}", Toast.LENGTH_SHORT).show()
                }
            })
    }

    private fun renderCourseCards(courses: List<Course>) {
        llCoursesList.removeAllViews()

        for (course in courses) {
            val cardView = LayoutInflater.from(this).inflate(R.layout.item_course_card, llCoursesList, false)

            val tvCourseCode = cardView.findViewById<TextView>(R.id.tvCardCourseCode)
            val tvCourseName = cardView.findViewById<TextView>(R.id.tvCardCourseName)
            val tvLecturerName = cardView.findViewById<TextView>(R.id.tvCardLecturerName)
            val btnViewMaterials = cardView.findViewById<Button>(R.id.btnCardViewMaterials)

            tvCourseCode.text = course.courseCode
            tvCourseName.text = course.courseName

            if (course.lecturerName.isNotBlank()) {
                tvLecturerName.text = "Lecturer: ${course.lecturerName}"
                tvLecturerName.visibility = View.VISIBLE
            } else {
                tvLecturerName.visibility = View.GONE
            }

            btnViewMaterials.setOnClickListener {
                openCourseMaterials(course.courseId, course.courseCode, course.courseName)
            }

            llCoursesList.addView(cardView)
        }
    }

    private fun openCourseMaterials(courseId: String, courseCode: String, courseName: String) {
        val intent = Intent(this, CourseMaterialsActivity::class.java).apply {
            putExtra(CourseMaterialsActivity.EXTRA_COURSE_ID, courseId)
            putExtra(CourseMaterialsActivity.EXTRA_COURSE_CODE, courseCode)
            putExtra(CourseMaterialsActivity.EXTRA_COURSE_NAME, courseName)
        }
        startActivity(intent)
    }

    override fun onResume() {
        super.onResume()
        findViewById<BottomNavigationView>(R.id.bottomNavigation)?.selectedItemId = R.id.nav_courses
    }
}
