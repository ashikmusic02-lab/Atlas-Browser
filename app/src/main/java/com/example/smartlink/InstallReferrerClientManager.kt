package com.example.smartlink

import android.content.Context
import com.android.installreferrer.api.InstallReferrerClient
import com.android.installreferrer.api.InstallReferrerStateListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

interface InstallReferrerSource {
    suspend fun fetchInstallReferrer(): InstallReferrerFetchResult
}

/**
 * Wraps Google Play's [InstallReferrerClient] for one-time first-launch deferred
 * Smart Link retrieval with timeout, single-resume safety, and automatic connection teardown.
 */
class PlayInstallReferrerSource(context: Context) : InstallReferrerSource {

    private val appContext = context.applicationContext

    override suspend fun fetchInstallReferrer(): InstallReferrerFetchResult = withContext(Dispatchers.IO) {
        val result = withTimeoutOrNull(CONNECTION_TIMEOUT_MS) {
            queryClientOnce()
        }
        result ?: InstallReferrerFetchResult.TransientError("Install Referrer timed out.")
    }

    private suspend fun queryClientOnce(): InstallReferrerFetchResult =
        suspendCancellableCoroutine { continuation ->
            val resumed = AtomicBoolean(false)
            val client = runCatching { InstallReferrerClient.newBuilder(appContext).build() }
                .getOrElse { error ->
                    if (resumed.compareAndSet(false, true)) {
                        continuation.resume(
                            InstallReferrerFetchResult.EmptyOrUnsupported(
                                error.message ?: "Play Install Referrer unavailable."
                            )
                        )
                    }
                    return@suspendCancellableCoroutine
                }

            fun finishOnce(value: InstallReferrerFetchResult) {
                runCatching { client.endConnection() }
                if (resumed.compareAndSet(false, true) && continuation.isActive) {
                    continuation.resume(value)
                }
            }

            continuation.invokeOnCancellation {
                runCatching { client.endConnection() }
            }

            try {
                client.startConnection(object : InstallReferrerStateListener {
                    override fun onInstallReferrerSetupFinished(responseCode: Int) {
                        when (responseCode) {
                            InstallReferrerClient.InstallReferrerResponse.OK -> {
                                val outcome = runCatching {
                                    val details = client.installReferrer
                                    val referrer = details?.installReferrer.orEmpty().trim()
                                    if (referrer.isEmpty()) {
                                        InstallReferrerFetchResult.EmptyOrUnsupported("Empty install referrer.")
                                    } else {
                                        InstallReferrerFetchResult.Available(
                                            rawReferrer = referrer,
                                            clickTimestampSeconds = details.referrerClickTimestampSeconds,
                                            installBeginTimestampSeconds = details.installBeginTimestampSeconds
                                        )
                                    }
                                }.getOrElse { err ->
                                    InstallReferrerFetchResult.TransientError(
                                        err.message ?: "Failed reading Install Referrer."
                                    )
                                }
                                finishOnce(outcome)
                            }
                            InstallReferrerClient.InstallReferrerResponse.FEATURE_NOT_SUPPORTED,
                            InstallReferrerClient.InstallReferrerResponse.DEVELOPER_ERROR,
                            InstallReferrerClient.InstallReferrerResponse.PERMISSION_ERROR -> {
                                finishOnce(
                                    InstallReferrerFetchResult.EmptyOrUnsupported(
                                        "Install Referrer unsupported or denied (code=$responseCode)."
                                    )
                                )
                            }
                            else -> {
                                finishOnce(
                                    InstallReferrerFetchResult.TransientError(
                                        "Play Store service unavailable (code=$responseCode)."
                                    )
                                )
                            }
                        }
                    }

                    override fun onInstallReferrerServiceDisconnected() {
                        finishOnce(
                            InstallReferrerFetchResult.TransientError(
                                "Play Install Referrer service disconnected."
                            )
                        )
                    }
                })
            } catch (e: Exception) {
                finishOnce(
                    InstallReferrerFetchResult.EmptyOrUnsupported(
                        e.message ?: "Unable to bind Install Referrer service."
                    )
                )
            }
        }

    private companion object {
        const val CONNECTION_TIMEOUT_MS = 8_000L
    }
}
