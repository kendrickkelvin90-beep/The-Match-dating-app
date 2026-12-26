package com.beyondthebinary.match

import android.app.Activity
import android.content.Context
import java.lang.ref.WeakReference
import android.util.Log
import com.onesignal.OneSignal
import com.onesignal.debug.LogLevel
import com.onesignal.user.subscriptions.IPushSubscriptionObserver
import com.onesignal.user.subscriptions.PushSubscriptionChangedState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Single entry point for native OneSignal SDK operations.
 *
 * Permission is requested only after the signed-in member explicitly taps
 * the website's Enable Notifications control. Subscription creation is
 * observed independently; it is never used as a prerequisite for asking
 * Android for notification permission.
 */
object OneSignalManager {
    private const val APP_ID = "c5deb192-536d-4498-ba4b-b973d50d5ba6"

    private val permissionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var initialized = false
    private var pushSubscriptionObserver: IPushSubscriptionObserver? = null
    @Volatile
    private var currentActivity: WeakReference<Activity>? = null

    fun attachActivity(activity: Activity) {
        currentActivity = WeakReference(activity)
    }

    fun detachActivity(activity: Activity) {
        if (currentActivity?.get() === activity) currentActivity = null
    }

    fun initialize(context: Context) {
        if (initialized) return

        OneSignal.initWithContext(context.applicationContext, APP_ID)
        OneSignal.Debug.logLevel = LogLevel.VERBOSE

        val observer = object : IPushSubscriptionObserver {
            override fun onPushSubscriptionChange(state: PushSubscriptionChangedState) {
                Log.i(
                    "MatchOneSignal",
                    "Push subscription changed: idPresent=${!state.current.id.isNullOrBlank()}, " +
                        "tokenPresent=${!state.current.token.isNullOrBlank()}, " +
                        "optedIn=${state.current.optedIn}"
                )
            }
        }
        // OneSignal retains observers weakly; keep this reference for app lifetime.
        pushSubscriptionObserver = observer
        OneSignal.User.pushSubscription.addObserver(observer)
        initialized = true

        Log.i("MatchOneSignal", "Initialized OneSignal SDK")
    }

    fun login(externalUserId: String) {
        if (initialized && externalUserId.isNotBlank()) {
            runCatching { OneSignal.login(externalUserId) }
                .onFailure { Log.e("MatchOneSignal", "OneSignal login failed", it) }
        }
    }

    fun logout() {
        if (initialized) {
            runCatching { OneSignal.logout() }
                .onFailure { Log.e("MatchOneSignal", "OneSignal logout failed", it) }
        }
    }

    /**
     * Called from the authenticated website's explicit Enable Notifications
     * action. Do not wait for a subscription ID before requesting permission:
     * permission is one of the steps needed to complete device registration.
     */
    fun requestPushPermission(onResult: (Boolean) -> Unit) {
        if (!initialized) {
            Log.e("MatchOneSignal", "Permission requested before SDK initialization")
            onResult(false)
            return
        }

        permissionScope.launch {
            val granted = runCatching {
                OneSignal.Notifications.requestPermission(true)
            }.onFailure {
                Log.e("MatchOneSignal", "Android notification permission request failed", it)
            }.getOrDefault(false)

            Log.i("MatchOneSignal", "Android notification permission result: $granted")
            onResult(granted)
        }
    }

    fun setVerboseLogging(enabled: Boolean) {
        OneSignal.Debug.logLevel = if (enabled) LogLevel.VERBOSE else LogLevel.NONE
    }
}
