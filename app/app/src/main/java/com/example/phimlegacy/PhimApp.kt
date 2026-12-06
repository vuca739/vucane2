package com.example.phimlegacy

import android.app.Application

class PhimApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
    }
}
