package com.beyondthebinary.match

import android.app.Application

class MatchApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        OneSignalManager.initialize(this)
    }
}
