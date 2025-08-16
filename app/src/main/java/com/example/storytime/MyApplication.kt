package com.example.storytime

import android.app.Application

class MyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppPreferences.init(this)
    }
}