package com.example.data.remote

import com.example.firebase.FirebaseClientProvider
import com.example.firebase.OperationType
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

data class RemoteConfigState(
    val config: RemoteAppConfig = RemoteAppConfig(),
    val isRemoteVerified: Boolean = false
)

interface RemoteConfigRepository {
    suspend fun fetchPublicConfig(): Result<RemoteAppConfig>
    fun observePublicConfig(): Flow<RemoteAppConfig>

    suspend fun fetchPublicConfigState(): RemoteConfigState {
        return fetchPublicConfig().fold(
            onSuccess = { RemoteConfigState(config = it, isRemoteVerified = true) },
            onFailure = { RemoteConfigState(config = RemoteAppConfig(), isRemoteVerified = false) }
        )
    }

    fun observePublicConfigState(): Flow<RemoteConfigState> =
        observePublicConfig().map { RemoteConfigState(config = it, isRemoteVerified = true) }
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

    override suspend fun fetchPublicConfigState(): RemoteConfigState {
        val db = firebaseProvider.firestore
            ?: return RemoteConfigState(config = RemoteAppConfig(), isRemoteVerified = false)
        val path = "$COLLECTION_CONFIG/$DOC_PUBLIC"
        return try {
            val snapshot = db.collection(COLLECTION_CONFIG)
                .document(DOC_PUBLIC)
                .get(Source.SERVER)
                .await()
            if (!snapshot.exists() || snapshot.metadata.isFromCache) {
                RemoteConfigState(config = RemoteAppConfig(), isRemoteVerified = false)
            } else {
                val config = snapshot.toObject(
                    RemoteAppConfig::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: return RemoteConfigState(config = RemoteAppConfig(), isRemoteVerified = false)
                RemoteConfigState(config = config.sanitized(), isRemoteVerified = true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            firebaseProvider.handleFirestoreError(e, OperationType.GET, path)
            RemoteConfigState(config = RemoteAppConfig(), isRemoteVerified = false)
        }
    }

    override fun observePublicConfig(): Flow<RemoteAppConfig> =
        observePublicConfigState().map { it.config }

    override fun observePublicConfigState(): Flow<RemoteConfigState> = callbackFlow {
        val db = firebaseProvider.firestore
        if (db == null) {
            trySend(RemoteConfigState(config = RemoteAppConfig(), isRemoteVerified = false))
            close()
            return@callbackFlow
        }
        val path = "$COLLECTION_CONFIG/$DOC_PUBLIC"
        val registration = db.collection(COLLECTION_CONFIG)
            .document(DOC_PUBLIC)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    firebaseProvider.handleFirestoreError(error, OperationType.GET, path)
                    trySend(RemoteConfigState(config = RemoteAppConfig(), isRemoteVerified = false))
                    return@addSnapshotListener
                }
                if (snapshot == null || !snapshot.exists() || snapshot.metadata.isFromCache) {
                    trySend(RemoteConfigState(config = RemoteAppConfig(), isRemoteVerified = false))
                    return@addSnapshotListener
                }
                val config = snapshot.toObject(
                    RemoteAppConfig::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                if (config == null) {
                    trySend(RemoteConfigState(config = RemoteAppConfig(), isRemoteVerified = false))
                } else {
                    trySend(RemoteConfigState(config = config.sanitized(), isRemoteVerified = true))
                }
            }
        awaitClose { registration.remove() }
    }

    private fun RemoteAppConfig.sanitized(): RemoteAppConfig = AdminSyncPolicy.sanitizeConfig(this)

    companion object {
        const val COLLECTION_CONFIG = "app_config"
        const val DOC_PUBLIC = "public"
    }
}
