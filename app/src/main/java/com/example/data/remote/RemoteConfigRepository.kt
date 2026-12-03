package com.example.data.remote

import com.example.firebase.FirebaseClientProvider
import com.example.firebase.OperationType
import com.google.firebase.firestore.DocumentSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

interface RemoteConfigRepository {
    suspend fun fetchPublicConfig(): Result<RemoteAppConfig>
    fun observePublicConfig(): Flow<RemoteAppConfig>
}

class FirestoreRemoteConfigRepository(
    private val firebaseProvider: FirebaseClientProvider
) : RemoteConfigRepository {

    override suspend fun fetchPublicConfig(): Result<RemoteAppConfig> {
        val db = firebaseProvider.firestore ?: return Result.success(RemoteAppConfig())
        val path = "$COLLECTION_CONFIG/$DOC_PUBLIC"
        return try {
            val snapshot = db.collection(COLLECTION_CONFIG).document(DOC_PUBLIC).get().await()
            val config = snapshot.toObject(
                RemoteAppConfig::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: RemoteAppConfig()
            Result.success(config.sanitized())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            firebaseProvider.handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    override fun observePublicConfig(): Flow<RemoteAppConfig> = callbackFlow {
        val db = firebaseProvider.firestore
        if (db == null) {
            trySend(RemoteAppConfig())
            close()
            return@callbackFlow
        }
        val path = "$COLLECTION_CONFIG/$DOC_PUBLIC"
        val registration = db.collection(COLLECTION_CONFIG)
            .document(DOC_PUBLIC)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    firebaseProvider.handleFirestoreError(error, OperationType.GET, path)
                    return@addSnapshotListener
                }
                val config = snapshot?.toObject(
                    RemoteAppConfig::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: RemoteAppConfig()
                trySend(config.sanitized())
            }
        awaitClose { registration.remove() }
    }

    private fun RemoteAppConfig.sanitized(): RemoteAppConfig = AdminSyncPolicy.sanitizeConfig(this)

    companion object {
        const val COLLECTION_CONFIG = "app_config"
        const val DOC_PUBLIC = "public"
    }
}
