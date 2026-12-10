package com.example.browser

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.result.ActivityResultLauncher

object DefaultBrowserHelper {

    const val FALLBACK_SETTINGS_MESSAGE =
        "Open Settings > Apps > Default apps > Browser app and choose Ujan Browser"

    private const val PROBE_URL = "http://www.example.com"
    private const val SYSTEM_RESOLVER_PACKAGE = "android"

    fun isDefaultBrowser(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = runCatching {
                context.getSystemService(RoleManager::class.java)
            }.getOrNull() ?: return false
            runCatching {
                roleManager.isRoleHeld(RoleManager.ROLE_BROWSER)
            }.getOrDefault(false)
        } else {
            isDefaultBrowserLegacy(context)
        }
    }

    private fun isDefaultBrowserLegacy(context: Context): Boolean {
        val probeIntent = Intent(Intent.ACTION_VIEW, Uri.parse(PROBE_URL)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val resolved = runCatching {
            context.packageManager.resolveActivity(probeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrNull() ?: return false
        val resolvedPackage = resolved.activityInfo?.packageName ?: return false
        if (resolvedPackage == SYSTEM_RESOLVER_PACKAGE) {
            return false
        }
        return resolvedPackage == context.packageName
    }

    fun buildRequestIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = runCatching {
                context.getSystemService(RoleManager::class.java)
            }.getOrNull()
            if (roleManager != null) {
                val roleAvailable = runCatching {
                    roleManager.isRoleAvailable(RoleManager.ROLE_BROWSER)
                }.getOrDefault(false)
                val roleHeld = runCatching {
                    roleManager.isRoleHeld(RoleManager.ROLE_BROWSER)
                }.getOrDefault(false)
                if (roleAvailable && !roleHeld) {
                    return roleManager.createRequestRoleIntent(RoleManager.ROLE_BROWSER)
                }
            }
        }
        val manageDefaults = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
        val canResolveManageDefaults = runCatching {
            manageDefaults.resolveActivity(context.packageManager) != null
        }.getOrDefault(false)
        return if (canResolveManageDefaults) {
            manageDefaults
        } else {
            Intent(Settings.ACTION_SETTINGS)
        }
    }

    fun launchDefaultBrowserRequest(
        context: Context,
        launcher: ActivityResultLauncher<Intent>,
        onBeforeSystemLaunch: () -> Unit,
        onFallbackMessage: (String) -> Unit
    ) {
        onBeforeSystemLaunch()
        val primaryIntent = buildRequestIntent(context)
        try {
            launcher.launch(primaryIntent)
        } catch (_: ActivityNotFoundException) {
            if (primaryIntent.action != Settings.ACTION_SETTINGS) {
                try {
                    launcher.launch(Intent(Settings.ACTION_SETTINGS))
                } catch (_: ActivityNotFoundException) {
                    onFallbackMessage(FALLBACK_SETTINGS_MESSAGE)
                } catch (_: SecurityException) {
                    onFallbackMessage(FALLBACK_SETTINGS_MESSAGE)
                }
            } else {
                onFallbackMessage(FALLBACK_SETTINGS_MESSAGE)
            }
        } catch (_: SecurityException) {
            onFallbackMessage(FALLBACK_SETTINGS_MESSAGE)
        }
    }
}
