package com.example.voiceclass

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

class HomeActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase

    companion object {
        private const val DB_URL = "https://voiceclass-29816-default-rtdb.asia-southeast1.firebasedatabase.app"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)

        val welcomeUserText = findViewById<TextView>(R.id.tvWelcomeUser)
        val signOutButton = findViewById<Button>(R.id.btnSignOut)
        val bottomNav = findViewById<BottomNavigationView>(R.id.bottomNavigation)
        val cardSchedule = findViewById<View>(R.id.cardSchedule)
        val cardTasks = findViewById<View>(R.id.cardTasks)
        val cardVoice = findViewById<View>(R.id.cardVoice)

        setupBottomNavigation(bottomNav, R.id.nav_home)

        val currentUser = auth.currentUser
        if (currentUser != null) {
            val userId = currentUser.uid
            database.reference.child("users").child(userId)
                .addListenerForSingleValueEvent(object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        val fullName = snapshot.child("fullName").getValue(String::class.java)
                        if (!fullName.isNullOrBlank()) {
                            welcomeUserText.text = "Welcome back, $fullName!"
                        } else {
                            welcomeUserText.text = "Welcome back!"
                        }
                    }

                    override fun onCancelled(error: DatabaseError) {
                        welcomeUserText.text = "Welcome back!"
                    }
                })
        }

        signOutButton.setOnClickListener {
            auth.signOut()
            val intent = Intent(this, SignInActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
        }

        cardSchedule?.setOnClickListener {
            startActivity(Intent(this, ScheduleActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            })
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }

        cardTasks?.setOnClickListener {
            startActivity(Intent(this, TasksActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            })
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }

        cardVoice?.setOnClickListener {
            startActivity(Intent(this, VoiceActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            })
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun onResume() {
        super.onResume()
        findViewById<BottomNavigationView>(R.id.bottomNavigation)?.selectedItemId = R.id.nav_home
    }
}
