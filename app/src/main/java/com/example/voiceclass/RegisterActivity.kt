package com.example.voiceclass

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.util.Patterns
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase

class RegisterActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase

    companion object {
        private const val TAG = "VoiceClassDB"
        private const val DB_URL = "https://voiceclass-29816-default-rtdb.asia-southeast1.firebasedatabase.app"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_register)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)

        val nameInput = findViewById<EditText>(R.id.etRegisterName)
        val studentIdInput = findViewById<EditText>(R.id.etRegisterStudentId)
        val emailInput = findViewById<EditText>(R.id.etRegisterEmail)
        val passwordInput = findViewById<EditText>(R.id.etRegisterPassword)
        val confirmPasswordInput = findViewById<EditText>(R.id.etConfirmPassword)
        val createAccountButton = findViewById<Button>(R.id.btnCreateAccount)
        val backToSignIn = findViewById<TextView>(R.id.tvBackToSignIn)

        backToSignIn.setOnClickListener {
            finish()
        }

        createAccountButton.setOnClickListener {
            val name = nameInput.text.toString().trim()
            val studentId = studentIdInput.text.toString().trim()
            val email = emailInput.text.toString().trim()
            val password = passwordInput.text.toString()
            val confirmPassword = confirmPasswordInput.text.toString()

            // Validate name
            if (name.isBlank()) {
                nameInput.error = getString(R.string.error_enter_full_name)
                nameInput.requestFocus()
                return@setOnClickListener
            }

            // Validate Student ID
            if (studentId.isBlank() || !studentId.all { it.isDigit() }) {
                studentIdInput.error = getString(R.string.error_valid_student_id)
                studentIdInput.requestFocus()
                return@setOnClickListener
            }

            // Validate email
            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                emailInput.error = getString(R.string.error_valid_email)
                emailInput.requestFocus()
                return@setOnClickListener
            }

            // Validate password
            if (password.length < 6) {
                passwordInput.error = getString(R.string.error_password_length)
                passwordInput.requestFocus()
                return@setOnClickListener
            }

            // Validate confirmation
            if (password != confirmPassword) {
                confirmPasswordInput.error = getString(R.string.error_passwords_do_not_match)
                confirmPasswordInput.requestFocus()
                return@setOnClickListener
            }

            createAccountButton.isEnabled = false
            createAccountButton.setText(R.string.btn_creating_account)

            auth.createUserWithEmailAndPassword(email, password)
                .addOnCompleteListener { task ->
                    if (!task.isSuccessful) {
                        createAccountButton.isEnabled = true
                        createAccountButton.setText(R.string.btn_create_account)

                        Toast.makeText(
                            this,
                            task.exception?.localizedMessage
                                ?: getString(R.string.error_account_creation_failed),
                            Toast.LENGTH_LONG
                        ).show()
                        return@addOnCompleteListener
                    }

                    val uid = auth.currentUser?.uid
                    if (uid != null) {
                        val userProfile = mapOf(
                            "fullName" to name,
                            "studentId" to studentId,
                            "email" to email
                        )

                        database.getReference("users")
                            .child(uid)
                            .setValue(userProfile)
                            .addOnSuccessListener {
                                Log.d(TAG, "Student profile successfully written to Realtime Database at users/$uid")
                            }
                            .addOnFailureListener { error ->
                                Log.e(TAG, "Failed to write student profile to Realtime Database: ${error.message}", error)
                            }
                    } else {
                        Log.e(TAG, "Registration succeeded but Auth UID is null")
                    }

                    // Reset button state
                    createAccountButton.isEnabled = true
                    createAccountButton.setText(R.string.btn_create_account)

                    Toast.makeText(
                        this,
                        "Account created successfully!",
                        Toast.LENGTH_SHORT
                    ).show()

                    // Navigate immediately to HomeActivity
                    val intent = Intent(this, HomeActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                    finish()
                }
        }
    }

    override fun onResume() {
        super.onResume()
        val createAccountButton = findViewById<Button>(R.id.btnCreateAccount)
        createAccountButton?.isEnabled = true
        createAccountButton?.setText(R.string.btn_create_account)
    }
}
