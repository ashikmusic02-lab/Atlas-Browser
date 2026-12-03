package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.util.UUID

/**
 * Manages Android 8+ NotificationChannels, Android 13+ POST_NOTIFICATIONS runtime
 * checks, and safe PendingIntent construction for notification taps.
 */
object NotificationChannelManager {

    fun ensureChannelsCreated(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val channels = listOf(
            NotificationChannel(
                NotificationType.CHANNEL_GENERAL,
                "General & Features",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "General Atlas Browser updates and newly released features."
            },
            NotificationChannel(
                NotificationType.CHANNEL_DISCOVER,
                "Discover & Featured Content",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "New Discover articles and featured editorial content."
            },
            NotificationChannel(
                NotificationType.CHANNEL_ANNOUNCEMENTS,
                "Important Service Announcements",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Critical reliability, security, or service status notices."
            },
            NotificationChannel(
                NotificationType.CHANNEL_PROMOTIONS,
                "Promotional & Campaign Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Optional Smart Link campaigns and featured announcements."
            }
        )
        manager.createNotificationChannels(channels)
    }

    fun readPermissionState(
        context: Context,
        canAskDirectly: Boolean = false
    ): NotificationPermissionState {
        val osGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val systemEnabled = runCatching {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }.getOrDefault(true)
        return NotificationPermissionState(
            osPermissionGranted = osGranted,
            notificationsEnabledInSystem = systemEnabled,
            canAskPermissionDirectly = canAskDirectly
        )
    }

    fun showNotification(
        context: Context,
        payload: IncomingNotificationPayload
    ): Boolean {
        ensureChannelsCreated(context)
        val permState = readPermissionState(context)
        if (!permState.canReceiveSystemNotifications) {
            return false
        }

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationPayloadParser.EXTRA_IS_NOTIFICATION_TAP, true)
            putExtra(NotificationPayloadParser.EXTRA_TAP_NONCE, UUID.randomUUID().toString())
            putExtra(NotificationPayloadParser.EXTRA_NOTIFICATION_ID, payload.notificationId)
            payload.campaignId?.let { putExtra(NotificationPayloadParser.EXTRA_CAMPAIGN_ID, it) }
            putExtra(NotificationPayloadParser.EXTRA_NOTIFICATION_TYPE, payload.type.wireValue)
            putExtra(NotificationPayloadParser.EXTRA_TARGET_TOPIC, payload.topic.topicName)
            putExtra(NotificationPayloadParser.EXTRA_TITLE, payload.title)
            payload.destinationUrl?.let { putExtra(NotificationPayloadParser.EXTRA_DESTINATION_URL, it) }
            payload.smartLinkId?.let { putExtra(NotificationPayloadParser.EXTRA_SMART_LINK_ID, it) }
            putExtra(NotificationPayloadParser.EXTRA_ACTIVE, payload.active.toString())
        }

        val requestCode = payload.notificationId.hashCode()
        val pendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val priority = if (payload.type == NotificationType.IMPORTANT_SERVICE) {
            NotificationCompat.PRIORITY_HIGH
        } else {
            NotificationCompat.PRIORITY_DEFAULT
        }

        val notification = NotificationCompat.Builder(context, payload.type.channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(payload.title)
            .setContentText(payload.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(payload.message))
            .setPriority(priority)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setContentIntent(pendingIntent)
            .build()

        return runCatching {
            @Suppress("MissingPermission")
            NotificationManagerCompat.from(context).notify(requestCode, notification)
            true
        }.getOrDefault(false)
    }

    fun extractStringMapFromIntent(intent: Intent?): Map<String, String> {
        val extras: Bundle = intent?.extras ?: return emptyMap()
        val result = linkedMapOf<String, String>()
        for (key in extras.keySet()) {
            @Suppress("DEPRECATION")
            val value = extras.get(key)
            if (value != null && key != NotificationPayloadParser.EXTRA_IS_NOTIFICATION_TAP) {
                result[key] = value.toString()
            }
        }
        return result
    }
}
