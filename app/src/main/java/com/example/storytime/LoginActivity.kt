package com.example.storytime

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.storytime.databinding.ActivityLoginBinding

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        binding.loginBtn.setOnClickListener {
            handleAuth("LOGIN")
        }

        binding.registerBtn.setOnClickListener {
            handleAuth("REGISTER")
        }
    }

    private fun handleAuth(command: String) {
        val username = binding.usernameInput.text.toString().trim()
        val password = binding.passwordInput.text.toString().trim()

        if (username.isEmpty() || password.isEmpty()) {
            binding.statusText.text = "Username and password cannot be empty."
            return
        }
        if (username.contains(" ") || password.contains(" ")) {
            binding.statusText.text = "Username/password cannot contain spaces."
            return
        }

        // Return all info to MainActivity to handle
        val resultIntent = Intent().apply {
            putExtra("command", "$command $username $password")
            putExtra("username", username)
            putExtra("password", password)
        }
        setResult(Activity.RESULT_OK, resultIntent)
        finish()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}