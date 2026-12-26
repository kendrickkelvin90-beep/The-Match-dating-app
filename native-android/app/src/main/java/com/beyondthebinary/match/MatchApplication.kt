package com.beyondthebinary.match

import android.app.Application
import com.onesignal.OneSignal

class MatchApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        OneSignal.initWithContext(this, ONESIGNAL_APP_ID)
    }

    companion object {
        const val ONESIGNAL_APP_ID = "c5deb192-536d-4498-ba4b-b973d50d5ba6"
    }
}
