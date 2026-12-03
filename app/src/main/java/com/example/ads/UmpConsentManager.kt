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
                    onConsentGathered(consentInformation.canRequestAds())
                }
            },
            { error ->
                Log.w(TAG, "Consent info update failed: ${error.message}")
                onConsentGathered(consentInformation.canRequestAds())
            }
        )
    }

    private fun loadAndShowConsentForm(
        activity: Activity,
        consentInformation: ConsentInformation,
        onConsentGathered: (canRequestAds: Boolean) -> Unit
    ) {
        UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
            if (formError != null) {
                Log.w(TAG, "Consent form error: ${formError.message}")
            }
            onConsentGathered(consentInformation.canRequestAds())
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
            if (formError != null) {
                Log.w(TAG, "Privacy options form error: ${formError.message}")
            }
            onDismissed(canRequestAds(activity))
        }
    }
}
