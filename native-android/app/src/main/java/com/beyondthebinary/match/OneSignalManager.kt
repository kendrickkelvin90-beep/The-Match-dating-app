package com.beyondthebinary.match

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.onesignal.OneSignal
import com.onesignal.debug.LogLevel
import com.onesignal.user.subscriptions.IPushSubscriptionObserver
import com.onesignal.user.subscriptions.PushSubscriptionChangedState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/**
 * Single entry point for native OneSignal SDK operations.
 *
 * The observer is retained for the process lifetime because OneSignal keeps
 * subscription observers weakly. The dialog is shown only after the server
 * assigns a real push subscription ID (never for a local- placeholder).
 */
object OneSignalManager {
    private const val APP_ID = "c5deb192-536d-4498-ba4b-b973d50d5ba6"
    private const val PREFERENCES = "onesignal_sdk"
    private const val DIALOG_SHOWN_KEY = "push_registration_dialog_shown"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val permissionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var initialized = false
    private var pushSubscriptionObserver: IPushSubscriptionObserver? = null
    private var currentActivity = WeakReference<Activity>(null)
    private var applicationContext: Context? = null
    private var dialogShownThisProcess = false

    fun initialize(context: Context) {
        if (initialized) return

        val appContext = context.applicationContext
        applicationContext = appContext
        OneSignal.initWithContext(appContext, APP_ID)

        val observer = object : IPushSubscriptionObserver {
            override fun onPushSubscriptionChange(state: PushSubscriptionChangedState) {
                maybeShowIntegrationDialog(state.current.id)
            }
        }
        // Keep a strong reference for the lifetime of the application.
        pushSubscriptionObserver = observer
        OneSignal.User.pushSubscription.addObserver(observer)
        initialized = true

        // The server-assigned ID may exist before an Activity attaches.
        maybeShowIntegrationDialog(OneSignal.User.pushSubscription.id)
    }

    fun attachActivity(activity: Activity) {
        currentActivity = WeakReference(activity)
        maybeShowIntegrationDialog(OneSignal.User.pushSubscription.id)
    }

    fun detachActivity(activity: Activity) {
        if (currentActivity.get() === activity) {
            currentActivity.clear()
        }
    }

    fun login(externalUserId: String) {
        if (initialized && externalUserId.isNotBlank()) {
            runCatching { OneSignal.login(externalUserId) }
        }
    }

    fun logout() {
        if (initialized) runCatching { OneSignal.logout() }
    }

    /** Called by the website bridge; permission itself is requested only by the verification dialog. */
    fun checkPushRegistration() {
        if (initialized) maybeShowIntegrationDialog(OneSignal.User.pushSubscription.id)
    }

    fun setVerboseLogging(enabled: Boolean) {
        OneSignal.Debug.logLevel = if (enabled) LogLevel.VERBOSE else LogLevel.NONE
    }

    private fun isRegistered(subscriptionId: String?): Boolean =
        !subscriptionId.isNullOrEmpty() && !subscriptionId.startsWith("local-")

    private fun maybeShowIntegrationDialog(subscriptionId: String?) {
        if (!isRegistered(subscriptionId)) return

        // SDK callbacks may arrive off the main thread. Serialize dialog creation
        // on the main thread and persist the shown flag only after it is displayed.
        mainHandler.post {
            if (dialogShownThisProcess) return@post

            val context = applicationContext ?: return@post
            val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            if (preferences.getBoolean(DIALOG_SHOWN_KEY, false)) {
                dialogShownThisProcess = true
                return@post
            }

            val activity = currentActivity.get() ?: return@post
            if (activity.isFinishing || activity.isDestroyed) return@post

            val dialog = AlertDialog.Builder(activity)
                .setTitle("Your OneSignal SDK integration is complete!")
                .setMessage(
                    "You can now send Push Notifications & In-App Messages through OneSignal. " +
                        "Tap below to enable push notifications."
                )
                .setPositiveButton("Got it") { _, _ ->
                    requestPushPermission()
                }
                .setCancelable(false)
                .create()

            if (activity.isFinishing || activity.isDestroyed) return@post
            dialog.show()
            dialogShownThisProcess = true
            preferences.edit().putBoolean(DIALOG_SHOWN_KEY, true).apply()
        }
    }

    private fun requestPushPermission() {
        permissionScope.launch {
            runCatching { OneSignal.Notifications.requestPermission(true) }
        }
    }
}
