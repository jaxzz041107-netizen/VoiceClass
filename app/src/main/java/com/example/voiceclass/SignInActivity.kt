package com.example.voiceclass

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.util.Patterns
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

class SignInActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase
    private var passwordVisible = false

    companion object {
        private const val DB_URL = "https://voiceclass-29816-default-rtdb.asia-southeast1.firebasedatabase.app"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_sign_in)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)

        val studentIdInput = findViewById<EditText>(R.id.etStudentId)
        val passwordInput = findViewById<EditText>(R.id.etPassword)
        val togglePassword = findViewById<TextView>(R.id.tvTogglePassword)
        val forgotPassword = findViewById<TextView>(R.id.tvForgotPassword)
        val signInButton = findViewById<Button>(R.id.btnSignIn)
        val registerLink = findViewById<TextView>(R.id.tvGoToRegister)
        val rememberMe = findViewById<CheckBox>(R.id.cbRememberMe)

        // Show or hide password
        togglePassword.setOnClickListener {
            passwordVisible = !passwordVisible

            val cursor = passwordInput.selectionStart

            passwordInput.inputType = if (passwordVisible) {
                InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_VARIATION_PASSWORD
            }

            passwordInput.setSelection(
                cursor.coerceIn(0, passwordInput.text.length)
            )
            togglePassword.text = if (passwordVisible) "◎" else "◉"
        }

        // Open registration
        registerLink.setOnClickListener {
            startActivity(
                Intent(this, RegisterActivity::class.java)
            )
        }

        // Firebase password recovery using Email or Student ID
        forgotPassword.setOnClickListener {
            val input = studentIdInput.text.toString().trim()

            if (input.isBlank()) {
                studentIdInput.error = "Enter your Student ID or Email first"
                studentIdInput.requestFocus()
                return@setOnClickListener
            }

            val isEmail = Patterns.EMAIL_ADDRESS.matcher(input).matches()
            val isStudentId = input.all { it.isDigit() } && input.length >= 4

            if (!isEmail && !isStudentId) {
                studentIdInput.error = "Enter a valid Student ID or Email address"
                studentIdInput.requestFocus()
                return@setOnClickListener
            }

            forgotPassword.isEnabled = false

            if (isEmail) {
                sendPasswordReset(input, forgotPassword)
            } else {
                database.reference.child("users")
                    .orderByChild("studentId")
                    .equalTo(input)
                    .addListenerForSingleValueEvent(object : ValueEventListener {
                        override fun onDataChange(snapshot: DataSnapshot) {
                            if (snapshot.exists() && snapshot.children.count() > 0) {
                                val email = snapshot.children.first()
                                    .child("email").getValue(String::class.java)
                                if (!email.isNullOrBlank()) {
                                    sendPasswordReset(email, forgotPassword)
                                } else {
                                    forgotPassword.isEnabled = true
                                    Toast.makeText(
                                        this@SignInActivity,
                                        "No email associated with this Student ID.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            } else {
                                forgotPassword.isEnabled = true
                                Toast.makeText(
                                    this@SignInActivity,
                                    "No account found for this Student ID.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }

                        override fun onCancelled(error: DatabaseError) {
                            forgotPassword.isEnabled = true
                            val msg = if (error.message.contains("Permission denied", ignoreCase = true)) {
                                "Permission denied. Sign in with your email address or update Firebase rules."
                            } else {
                                "Database error: ${error.message}"
                            }
                            Toast.makeText(this@SignInActivity, msg, Toast.LENGTH_LONG).show()
                        }
                    })
            }
        }

        // Firebase sign-in with Student ID or Email
        signInButton.setOnClickListener {
            val input = studentIdInput.text.toString().trim()
            val password = passwordInput.text.toString()

            if (input.isBlank()) {
                studentIdInput.error = "Enter your Student ID or Email address"
                studentIdInput.requestFocus()
                return@setOnClickListener
            }

            if (password.isBlank()) {
                passwordInput.error = "Enter your password"
                passwordInput.requestFocus()
                return@setOnClickListener
            }

            val isEmail = Patterns.EMAIL_ADDRESS.matcher(input).matches()
            val isStudentId = input.all { it.isDigit() } && input.length >= 4

            if (!isEmail && !isStudentId) {
                studentIdInput.error = "Enter a valid Student ID or Email address"
                studentIdInput.requestFocus()
                return@setOnClickListener
            }

            signInButton.isEnabled = false
            signInButton.text = "Signing in..."

            if (isEmail) {
                performSignIn(input, password, signInButton)
            } else {
                // Look up registered email using Student ID
                database.reference.child("users")
                    .orderByChild("studentId")
                    .equalTo(input)
                    .addListenerForSingleValueEvent(object : ValueEventListener {
                        override fun onDataChange(snapshot: DataSnapshot) {
                            if (snapshot.exists() && snapshot.children.count() > 0) {
                                val userSnapshot = snapshot.children.first()
                                val email = userSnapshot.child("email").getValue(String::class.java)
                                if (!email.isNullOrBlank()) {
                                    performSignIn(email, password, signInButton)
                                } else {
                                    signInButton.isEnabled = true
                                    signInButton.text = "Sign in"
                                    Toast.makeText(
                                        this@SignInActivity,
                                        "Could not find an email associated with this Student ID.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            } else {
                                signInButton.isEnabled = true
                                signInButton.text = "Sign in"
                                Toast.makeText(
                                    this@SignInActivity,
                                    "No account found for this Student ID. Check your ID or register first.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }

                        override fun onCancelled(error: DatabaseError) {
                            signInButton.isEnabled = true
                            signInButton.text = "Sign in"
                            val msg = if (error.message.contains("Permission denied", ignoreCase = true)) {
                                "Permission denied reading database before login. Use your email address to sign in, or update Firebase security rules."
                            } else {
                                "Database error: ${error.message}"
                            }
                            Toast.makeText(this@SignInActivity, msg, Toast.LENGTH_LONG).show()
                        }
                    })
            }
        }

        rememberMe.setOnCheckedChangeListener { _, checked ->
            Toast.makeText(
                this,
                if (checked) "Remember me selected"
                else "Remember me deselected",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onResume() {
        super.onResume()
        // Ensure sign in button is always interactive when returning to screen
        val signInButton = findViewById<Button>(R.id.btnSignIn)
        signInButton?.isEnabled = true
        signInButton?.text = "Sign in"
    }

    private fun performSignIn(email: String, password: String, signInButton: Button) {
        auth.signInWithEmailAndPassword(email, password)
            .addOnCompleteListener { task ->
                signInButton.isEnabled = true
                signInButton.text = "Sign in"

                if (task.isSuccessful) {
                    val intent = Intent(this, HomeActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                    finish()
                } else {
                    Toast.makeText(
                        this,
                        task.exception?.localizedMessage
                            ?: "Sign-in failed. Check your credentials and password.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
    }

    private fun sendPasswordReset(email: String, forgotPassword: TextView) {
        auth.sendPasswordResetEmail(email)
            .addOnCompleteListener { task ->
                forgotPassword.isEnabled = true

                val message = if (task.isSuccessful) {
                    "If an account exists for this student, a password reset email will be sent."
                } else {
                    "Unable to request a password reset. Please try again."
                }

                Toast.makeText(
                    this,
                    message,
                    Toast.LENGTH_LONG
                ).show()
            }
    }
}
