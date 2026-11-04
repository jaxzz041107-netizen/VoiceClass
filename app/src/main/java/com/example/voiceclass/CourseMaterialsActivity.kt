package com.example.voiceclass

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

class CourseMaterialsActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase

    private lateinit var layoutEmptyState: View
    private lateinit var layoutMaterialsContainer: View
    private lateinit var llMaterialsList: LinearLayout

    companion object {
        const val EXTRA_COURSE_ID = "EXTRA_COURSE_ID"
        const val EXTRA_COURSE_CODE = "EXTRA_COURSE_CODE"
        const val EXTRA_COURSE_NAME = "EXTRA_COURSE_NAME"

        private const val TAG = "VoiceClassDB"
        private const val DB_URL = "https://voiceclass-29816-default-rtdb.asia-southeast1.firebasedatabase.app"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_course_materials)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)

        val btnBack = findViewById<TextView>(R.id.btnBack)
        val tvCourseCode = findViewById<TextView>(R.id.tvCourseCode)
        val tvCourseName = findViewById<TextView>(R.id.tvCourseName)
        val btnUploadHeader = findViewById<Button>(R.id.btnUploadMaterialHeader)
        val btnUploadEmpty = findViewById<Button>(R.id.btnUploadMaterialEmpty)
        val bottomNav = findViewById<BottomNavigationView>(R.id.bottomNavigation)

        layoutEmptyState = findViewById(R.id.layoutEmptyState)
        layoutMaterialsContainer = findViewById(R.id.layoutMaterialsContainer)
        llMaterialsList = findViewById(R.id.llMaterialsList)

        setupBottomNavigation(bottomNav, R.id.nav_courses)

        val courseId = intent.getStringExtra(EXTRA_COURSE_ID) ?: ""
        val courseCode = intent.getStringExtra(EXTRA_COURSE_CODE) ?: "COURSE"
        val courseName = intent.getStringExtra(EXTRA_COURSE_NAME) ?: "Course Materials"

        tvCourseCode.text = courseCode
        tvCourseName.text = courseName

        btnBack.setOnClickListener {
            finish()
        }

        btnUploadHeader?.setOnClickListener {
            Toast.makeText(this, "Upload material functionality coming soon", Toast.LENGTH_SHORT).show()
        }

        btnUploadEmpty?.setOnClickListener {
            Toast.makeText(this, "Upload material functionality coming soon", Toast.LENGTH_SHORT).show()
        }

        loadCourseMaterials(courseId)
    }

    private fun loadCourseMaterials(courseId: String) {
        val uid = auth.currentUser?.uid

        if (uid.isNullOrBlank() || courseId.isBlank()) {
            layoutEmptyState.visibility = View.VISIBLE
            layoutMaterialsContainer.visibility = View.GONE
            return
        }

        database.getReference("users")
            .child(uid)
            .child("courses")
            .child(courseId)
            .child("materials")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val materialList = mutableListOf<Material>()
                    for (materialSnapshot in snapshot.children) {
                        val material = materialSnapshot.getValue(Material::class.java)
                        if (material != null) {
                            materialList.add(material)
                        }
                    }

                    if (materialList.isEmpty()) {
                        layoutEmptyState.visibility = View.VISIBLE
                        layoutMaterialsContainer.visibility = View.GONE
                    } else {
                        layoutEmptyState.visibility = View.GONE
                        layoutMaterialsContainer.visibility = View.VISIBLE
                        renderMaterialCards(materialList)
                    }
                }

                override fun onCancelled(error: DatabaseError) {
                    Log.e(TAG, "Database error reading materials: ${error.message}", error.toException())
                    layoutEmptyState.visibility = View.VISIBLE
                    layoutMaterialsContainer.visibility = View.GONE
                }
            })
    }

    private fun renderMaterialCards(materials: List<Material>) {
        llMaterialsList.removeAllViews()

        for (material in materials) {
            val cardView = LayoutInflater.from(this).inflate(R.layout.item_material_card, llMaterialsList, false)

            val tvIcon = cardView.findViewById<TextView>(R.id.tvMaterialIcon)
            val tvTitle = cardView.findViewById<TextView>(R.id.tvMaterialTitle)
            val tvDesc = cardView.findViewById<TextView>(R.id.tvMaterialDesc)
            val tvType = cardView.findViewById<TextView>(R.id.tvMaterialType)

            tvTitle.text = material.title
            tvDesc.text = material.description
            tvType.text = if (material.fileType.isNotBlank()) material.fileType.uppercase() else "DOC"

            configureFileTypeStyling(material.fileType, tvIcon, tvType)

            llMaterialsList.addView(cardView)
        }
    }

    private fun configureFileTypeStyling(fileType: String, tvIcon: TextView, tvType: TextView) {
        val typeUpper = fileType.uppercase()
        when {
            typeUpper.contains("PDF") -> {
                tvIcon.text = "📄"
                tvType.setTextColor(Color.parseColor("#0066CC"))
                tvType.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#E5F3FF"))
            }
            typeUpper.contains("DOC") || typeUpper.contains("WORD") -> {
                tvIcon.text = "📝"
                tvType.setTextColor(Color.parseColor("#1E7E34"))
                tvType.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#EAF7EC"))
            }
            typeUpper.contains("PPT") || typeUpper.contains("SLIDE") -> {
                tvIcon.text = "📊"
                tvType.setTextColor(Color.parseColor("#D9381E"))
                tvType.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FDE8E8"))
            }
            typeUpper.contains("VIDEO") || typeUpper.contains("MP4") -> {
                tvIcon.text = "🎥"
                tvType.setTextColor(Color.parseColor("#CC5500"))
                tvType.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FFF2E5"))
            }
            else -> {
                tvIcon.text = "📁"
                tvType.setTextColor(Color.parseColor("#602D8A"))
                tvType.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F0E6F7"))
            }
        }
    }

    override fun onResume() {
        super.onResume()
        findViewById<BottomNavigationView>(R.id.bottomNavigation)?.selectedItemId = R.id.nav_courses
    }
}
