package com.example

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Installs a local-only uncaught exception handler that saves the latest crash report
 * to app-private filesDir/last_crash.txt before delegating to the previous handler.
 */
object CrashReporter {
    const val CRASH_FILE_NAME = "last_crash.txt"
    private val installed = AtomicBoolean(false)

    fun install(context: Context) {
        try {
            val appContext = context.applicationContext ?: context
            if (!installed.compareAndSet(false, true)) return
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    writeCrashReport(appContext, thread, throwable)
                } catch (_: Throwable) {
                    // Never allow crash logging to throw a secondary exception
                } finally {
                    previousHandler?.uncaughtException(thread, throwable)
                }
            }
        } catch (_: Throwable) {
            // Never crash during handler installation
        }
    }

    fun getCrashReportFile(context: Context): File {
        return File(context.filesDir, CRASH_FILE_NAME)
    }

    fun readCrashReport(context: Context): String? {
        return try {
            val file = getCrashReportFile(context)
            if (file.exists() && file.isFile) {
                file.readText().takeIf { it.isNotBlank() }
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun clearCrashReport(context: Context): Boolean {
        return try {
            val file = getCrashReportFile(context)
            !file.exists() || file.delete()
        } catch (_: Throwable) {
            false
        }
    }

    private fun writeCrashReport(context: Context, thread: Thread, throwable: Throwable) {
        val report = formatCrashReport(
            threadName = "${thread.name} (id=${thread.id})",
            appVersion = resolveAppVersion(context),
            androidVersion = "Android ${Build.VERSION.RELEASE ?: "unknown"} (API ${Build.VERSION.SDK_INT})",
            deviceModel = listOfNotNull(
                Build.MANUFACTURER?.takeIf { it.isNotBlank() },
                Build.MODEL?.takeIf { it.isNotBlank() }
            ).joinToString(" ").ifBlank { "unknown" },
            timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).format(Date()),
            throwable = throwable
        )
        val target = getCrashReportFile(context)
        target.writeText(report)
    }

    @Suppress("DEPRECATION")
    private fun resolveAppVersion(context: Context): String {
        return try {
            val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                pkgInfo.versionCode.toLong()
            }
            val versionName = pkgInfo.versionName ?: BuildConfig.VERSION_NAME
            "$versionName ($versionCode)"
        } catch (_: Throwable) {
            "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
        }
    }

    internal fun formatCrashReport(
        threadName: String,
        appVersion: String,
        androidVersion: String,
        deviceModel: String,
        timestamp: String,
        throwable: Throwable
    ): String {
        val stackWriter = StringWriter()
        throwable.printStackTrace(PrintWriter(stackWriter))
        return buildString {
            appendLine("Timestamp: $timestamp")
            appendLine("App Version: $appVersion")
            appendLine("Android Version: $androidVersion")
            appendLine("Device Model: $deviceModel")
            appendLine("Thread: $threadName")
            appendLine()
            appendLine("Stack Trace:")
            append(stackWriter.toString())
        }
    }
}
