package com.sky.wallapp

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Google's User Messaging Platform: asks users in the EEA, UK and Switzerland for ad consent before
 * any ad is requested, and lets them change it later ([showPrivacyOptions]). Elsewhere nothing is shown
 * and ads start right away. The consent message itself is set up in AdMob → Privacy & messaging.
 */
object AdConsent {

    private const val TAG = "AdConsent"
    private val mobileAdsStarted = AtomicBoolean(false)

    /** True once ads may be requested (consent given, or not needed where the user is). */
    @Volatile
    var canRequestAds = false
        private set

    /** Updates consent, shows the form if needed, then calls [onReady] once ads may load. */
    fun gather(activity: Activity, onReady: () -> Unit) {
        val info = UserMessagingPlatform.getConsentInformation(activity)
        info.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
                    error?.let { Log.w(TAG, "Consent form: ${it.errorCode} ${it.message}") }
                    startIfAllowed(activity, info, onReady)
                }
            },
            { error ->
                Log.w(TAG, "Consent update: ${error.errorCode} ${error.message}")
                startIfAllowed(activity, info, onReady)
            }
        )
        // Consent from an earlier session can be used straight away, without waiting for the update
        startIfAllowed(activity, info, onReady)
    }

    private fun startIfAllowed(activity: Activity, info: ConsentInformation, onReady: () -> Unit) {
        if (!info.canRequestAds()) return
        canRequestAds = true
        if (mobileAdsStarted.compareAndSet(false, true)) MobileAds.initialize(activity.applicationContext) {}
        onReady()
    }

    /** Whether the user is somewhere that requires an "Ad privacy" entry point in settings. */
    fun privacyOptionsRequired(context: Context): Boolean =
        UserMessagingPlatform.getConsentInformation(context).privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
            error?.let { Log.w(TAG, "Privacy options: ${it.errorCode} ${it.message}") }
        }
    }
}
