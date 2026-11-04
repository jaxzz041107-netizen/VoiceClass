package com.example.voiceclass

import android.app.Activity
import android.content.Intent
import com.google.android.material.bottomnavigation.BottomNavigationView

fun Activity.setupBottomNavigation(bottomNavigationView: BottomNavigationView, currentItemId: Int) {
    bottomNavigationView.selectedItemId = currentItemId

    bottomNavigationView.setOnItemSelectedListener { item ->
        if (item.itemId == currentItemId) return@setOnItemSelectedListener true

        val targetClass: Class<out Activity>? = when (item.itemId) {
            R.id.nav_home -> HomeActivity::class.java
            R.id.nav_courses -> CoursesActivity::class.java
            R.id.nav_voice -> VoiceActivity::class.java
            R.id.nav_schedule -> ScheduleActivity::class.java
            R.id.nav_tasks -> TasksActivity::class.java
            else -> null
        }

        if (targetClass != null) {
            val intent = Intent(this, targetClass)
            intent.flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            startActivity(intent)
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
            true
        } else {
            false
        }
    }
}
