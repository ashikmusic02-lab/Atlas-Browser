package com.example.firebase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Compatibility layer for calling server-side Firebase Cloud Functions
 * (reserved for future Smart Link resolution and campaign event aggregation).
 */
class FirebaseFunctionsGateway(
    private val firebaseProvider: FirebaseClientProvider
) {
    val isAvailable: Boolean
        get() = firebaseProvider.functions != null

    suspend fun callFunction(
        functionName: String,
        payload: Map<String, Any?> = emptyMap()
    ): Result<Any?> {
        val functions = firebaseProvider.functions
            ?: return Result.failure(
                IllegalStateException("Firebase Cloud Functions unavailable: Firebase is not configured.")
            )
        return try {
            val cleanPayload = payload.filterValues { it != null }
            val result = functions
                .getHttpsCallable(functionName)
                .call(cleanPayload)
                .await()
            Result.success(result.getData())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
