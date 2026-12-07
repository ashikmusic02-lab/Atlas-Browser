package com.example.data.remote

import android.content.Context
import android.telephony.TelephonyManager
import java.util.Locale

/**
 * Resolves the device's 2-letter uppercase ISO country code without requiring location permissions:
 * SIM country -> Network country -> Locale country.
 */
object DeviceCountryResolver {

    fun normalizeCountryCode(raw: String?): String? {
        val cleaned = raw?.trim()?.uppercase(Locale.US) ?: return null
        return if (cleaned.length == 2 && cleaned.all { it in 'A'..'Z' }) cleaned else null
    }

    fun resolveCountryCode(context: Context): String? {
        val telephony = runCatching {
            context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        }.getOrNull()

        val simCountry = normalizeCountryCode(telephony?.simCountryIso)
        if (simCountry != null) return simCountry

        val networkCountry = normalizeCountryCode(telephony?.networkCountryIso)
        if (networkCountry != null) return networkCountry

        return normalizeCountryCode(Locale.getDefault().country)
    }
}
