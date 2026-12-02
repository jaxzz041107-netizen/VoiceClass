package com.example.voiceclass

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import kotlinx.coroutines.launch

class SignInActivity : BaseActivity() {

    private lateinit var auth: FirebaseAuth
    private var passwordVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_sign_in)

        auth = FirebaseAuth.getInstance()

        val studentIdInput = findViewById<EditText>(R.id.etStudentId)
        val passwordInput = findViewById<EditText>(R.id.etPassword)
        val togglePassword = findViewById<TextView>(R.id.tvTogglePassword)
        val forgotPassword = findViewById<TextView>(R.id.tvForgotPassword)
        val signInButton = findViewById<Button>(R.id.btnSignIn)
        val registerLink = findViewById<TextView>(R.id.tvGoToRegister)
        val layoutErrorBanner = findViewById<View>(R.id.layoutErrorBanner)
        val tvErrorBannerText = findViewById<TextView>(R.id.tvErrorBannerText)

        togglePassword.setOnClickListener {
            passwordVisible = !passwordVisible

            val cursor = passwordInput.selectionStart
            passwordInput.inputType = if (passwordVisible) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }

            passwordInput.setSelection(cursor.coerceIn(0, passwordInput.text.length))
            togglePassword.text = if (passwordVisible) "Hide" else "Show"
        }

        registerLink.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }

        forgotPassword.setOnClickListener {
            startActivity(Intent(this, ForgotPasswordActivity::class.java))
        }

        signInButton.setOnClickListener {
            val studentId = studentIdInput.text.toString().trim()
            val password = passwordInput.text.toString()

            layoutErrorBanner.visibility = View.GONE

            if (!StudentIdMapper.isValidStudentId(studentId)) {
                studentIdInput.error = "Enter your 10-digit student ID"
                studentIdInput.requestFocus()
                return@setOnClickListener
            }

            if (password.isBlank()) {
                passwordInput.error = "Enter your password"
                passwordInput.requestFocus()
                return@setOnClickListener
            }

            signInButton.isEnabled = false
            signInButton.text = "Signing in..."

            val email = StudentIdMapper.toEmail(studentId)

            auth.signInWithEmailAndPassword(email, password)
                .addOnCompleteListener { task ->
                    signInButton.isEnabled = true
                    signInButton.text = "Sign in"

                    if (task.isSuccessful) {
                        auth.currentUser?.uid?.let { uid ->
                            lifecycleScope.launch {
                                SettingsRepository.getInstance(applicationContext).syncFromCloud(uid)
                            }
                        }
                        val intent = Intent(this, HomeActivity::class.java)
                        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        startActivity(intent)
                        finish()
                    } else {
                        val exception = task.exception
                        val msg = when (exception) {
                            is FirebaseAuthInvalidCredentialsException, is FirebaseAuthInvalidUserException ->
                                "Student ID or password is incorrect. Please try again."
                            is FirebaseNetworkException ->
                                "No internet connection, try again"
                            else ->
                                exception?.localizedMessage?.ifBlank { "Student ID or password is incorrect. Please try again." }
                                    ?: "Student ID or password is incorrect. Please try again."
                        }
                        tvErrorBannerText.text = msg
                        layoutErrorBanner.visibility = View.VISIBLE
                    }
                }
        }
    }

    override fun onResume() {
        super.onResume()
        val signInButton = findViewById<Button>(R.id.btnSignIn)
        signInButton?.isEnabled = true
        signInButton?.text = "Sign in"
    }
}
