package com.example.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.ump.ConsentDebugSettings
import com.google.android.ump.ConsentForm
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

/**
 * Manages Google User Messaging Platform (UMP) consent information and privacy forms
 * for AdMob policy compliance across European Economic Area (EEA) and other regulated regions.
 */
object UmpConsentManager {
    private const val TAG = "UmpConsentManager"

    fun requestConsent(
        activity: Activity,
        isTestDevice: Boolean = false,
        onConsentGathered: (canRequestAds: Boolean) -> Unit
    ) {
        val consentInformation = UserMessagingPlatform.getConsentInformation(activity)
        val builder = ConsentRequestParameters.Builder()
        
        if (isTestDevice) {
            val debugSettings = ConsentDebugSettings.Builder(activity)
                .setDebugGeography(ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_EEA)
                // Add test device ID if known
                .build()
            builder.setConsentDebugSettings(debugSettings)
        }

        consentInformation.requestConsentInfoUpdate(
            activity,
            builder.build(),
            {
                // Consent info updated successfully. Check if form is required.
                if (consentInformation.isConsentFormAvailable) {
                    loadAndShowConsentForm(activity, consentInformation, onConsentGathered)
                } else {
                    val canRequest = consentInformation.canRequestAds()
                    AdMobManager.onConsentResult(activity.applicationContext, canRequest)
                    onConsentGathered(canRequest)
                }
            },
            { error ->
                if (com.example.BuildConfig.DEBUG) {
                    Log.d(TAG, "consent_info_update_failed | ${error.message}")
                }
                val canRequest = consentInformation.canRequestAds()
                AdMobManager.onConsentResult(activity.applicationContext, canRequest)
                onConsentGathered(canRequest)
            }
        )
    }

    private fun loadAndShowConsentForm(
        activity: Activity,
        consentInformation: ConsentInformation,
        onConsentGathered: (canRequestAds: Boolean) -> Unit
    ) {
        UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
            if (formError != null && com.example.BuildConfig.DEBUG) {
                Log.d(TAG, "consent_form_error | ${formError.message}")
            }
            val canRequest = consentInformation.canRequestAds()
            AdMobManager.onConsentResult(activity.applicationContext, canRequest)
            onConsentGathered(canRequest)
        }
    }

    fun canRequestAds(context: Context): Boolean {
        return UserMessagingPlatform.getConsentInformation(context).canRequestAds()
    }

    fun isPrivacyOptionsRequired(context: Context): Boolean {
        return UserMessagingPlatform.getConsentInformation(context).privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
    }

    fun showPrivacyOptionsForm(
        activity: Activity,
        onDismissed: (canRequestAds: Boolean) -> Unit
    ) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
            if (formError != null && com.example.BuildConfig.DEBUG) {
                Log.d(TAG, "privacy_options_form_error | ${formError.message}")
            }
            val canRequest = canRequestAds(activity)
            AdMobManager.onConsentResult(activity.applicationContext, canRequest)
            onDismissed(canRequest)
        }
    }
}
