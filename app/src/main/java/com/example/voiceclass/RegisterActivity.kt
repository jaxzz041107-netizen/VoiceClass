package com.example.voiceclass

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.voiceclass.data.FirestoreManager
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.database.FirebaseDatabase

class RegisterActivity : BaseActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase

    companion object {
        private const val DB_URL = "https://voiceclass-29816-default-rtdb.asia-southeast1.firebasedatabase.app"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_register)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)

        val btnBack = findViewById<View>(R.id.btnTopBarBack) ?: findViewById<View>(R.id.btnBack)
        val tvTopBarTitle = findViewById<TextView>(R.id.tvTopBarTitle)
        tvTopBarTitle?.text = "Sign up"
        val fullNameInput = findViewById<EditText>(R.id.etFullName)
        val studentIdInput = findViewById<EditText>(R.id.etStudentId)
        val tvDerivedEmailHint = findViewById<TextView>(R.id.tvDerivedEmailHint)
        val passwordInput = findViewById<EditText>(R.id.etPassword)
        val confirmPasswordInput = findViewById<EditText>(R.id.etConfirmPassword)
        val registerButton = findViewById<Button>(R.id.btnRegister)
        val signInLink = findViewById<TextView>(R.id.tvGoToSignIn)
        val layoutErrorBanner = findViewById<View>(R.id.layoutErrorBanner)
        val tvErrorBannerText = findViewById<TextView>(R.id.tvErrorBannerText)

        btnBack?.setOnClickListener { finish() }
        signInLink?.setOnClickListener { finish() }

        studentIdInput?.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val input = s?.toString()?.trim().orEmpty()
                tvDerivedEmailHint?.text = "Your UiTM email: ${StudentIdMapper.toEmail(input.ifBlank { "2024123456" })}"
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        registerButton?.setOnClickListener {
            val fullName = fullNameInput.text.toString().trim()
            val studentId = studentIdInput.text.toString().trim()
            val password = passwordInput.text.toString()
            val confirmPassword = confirmPasswordInput.text.toString()

            layoutErrorBanner.visibility = View.GONE

            if (fullName.isBlank()) {
                fullNameInput.error = "Full name is required"
                fullNameInput.requestFocus()
                return@setOnClickListener
            }

            if (!StudentIdMapper.isValidStudentId(studentId)) {
                studentIdInput.error = "Enter your 10-digit student ID"
                studentIdInput.requestFocus()
                return@setOnClickListener
            }

            if (password.length < 8) {
                passwordInput.error = "Password must be at least 8 characters"
                passwordInput.requestFocus()
                return@setOnClickListener
            }

            if (password != confirmPassword) {
                confirmPasswordInput.error = "Passwords do not match"
                confirmPasswordInput.requestFocus()
                return@setOnClickListener
            }

            registerButton.isEnabled = false
            registerButton.text = "Creating account..."

            val email = StudentIdMapper.toEmail(studentId)

            auth.createUserWithEmailAndPassword(email, password)
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        val uid = auth.currentUser?.uid
                        if (uid != null) {
                            val user = User(
                                uid = uid,
                                fullName = fullName,
                                studentId = studentId,
                                email = email
                            )
                            database.reference.child("users").child(uid).setValue(user)
                            FirestoreManager.saveUserProfile(user) { _, _ -> }
                        }

                        val intent = Intent(this, AccountCreatedActivity::class.java)
                        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        startActivity(intent)
                        finish()
                    } else {
                        registerButton.isEnabled = true
                        registerButton.text = "Sign up"

                        val exception = task.exception
                        val msg = when (exception) {
                            is FirebaseAuthUserCollisionException ->
                                "This student ID is already registered"
                            is FirebaseNetworkException ->
                                "No internet connection, try again"
                            else ->
                                exception?.localizedMessage?.ifBlank { "This student ID is already registered" }
                                    ?: "This student ID is already registered"
                        }
                        tvErrorBannerText.text = msg
                        layoutErrorBanner.visibility = View.VISIBLE
                    }
                }
        }
    }
}
