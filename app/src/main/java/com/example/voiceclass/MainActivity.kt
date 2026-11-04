package com.example.voiceclass

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.auth.FirebaseAuth

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Auto-navigate to HomeActivity if already signed in
        if (FirebaseAuth.getInstance().currentUser != null) {
            startActivity(Intent(this, HomeActivity::class.java))
            finish()
            return
        }

        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        // Handle system bars and screen padding
        ViewCompat.setOnApplyWindowInsetsListener(
            findViewById(R.id.main)
        ) { v, insets ->
            val systemBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars()
            )

            v.setPadding(
                systemBars.left,
                systemBars.top,
                systemBars.right,
                systemBars.bottom
            )

            insets
        }

        // Get Started button opens the sign-in screen
        findViewById<Button>(R.id.btnGetStarted)
            .setOnClickListener {
                startActivity(
                    Intent(this, SignInActivity::class.java)
                )
            }

        // Skip button opens the sign-in screen
        findViewById<TextView>(R.id.tvSkip)
            .setOnClickListener {
                startActivity(
                    Intent(this, SignInActivity::class.java)
                )
            }
    }
}
