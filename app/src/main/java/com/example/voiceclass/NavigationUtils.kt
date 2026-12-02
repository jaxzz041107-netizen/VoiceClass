package com.example.voiceclass

import android.app.Activity
import android.content.Intent
import androidx.appcompat.app.AppCompatActivity

fun AppCompatActivity.setupBottomNavigation(
    bottomNav: VoiceClassBottomNavView,
    currentItemId: Int,
    screenName: String = ""
) {
    bottomNav.selectedItemId = currentItemId

    bottomNav.setOnItemSelectedListener { itemId ->
        if (itemId == R.id.nav_voice) {
            VoiceBottomSheetDialogFragment.toggle(this, screenName)
            return@setOnItemSelectedListener false
        }

        if (itemId == currentItemId) return@setOnItemSelectedListener true

        val targetClass: Class<out Activity>? = when (itemId) {
            R.id.nav_home -> HomeActivity::class.java
            R.id.nav_courses -> CoursesActivity::class.java
            R.id.nav_schedule -> ScheduleActivity::class.java
            R.id.nav_tasks -> TasksActivity::class.java
            else -> null
        }

        if (targetClass != null) {
            val intent = Intent(this, targetClass).apply {
                flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            }
            startActivity(intent)
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
            true
        } else {
            false
        }
    }
}
