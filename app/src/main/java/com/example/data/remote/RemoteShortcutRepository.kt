package com.example.data.remote

import com.example.firebase.FirebaseClientProvider
import com.example.firebase.OperationType
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.QuerySnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

interface RemoteShortcutRepository {
    suspend fun fetchActiveShortcuts(): Result<List<RemoteShortcutModel>>
    fun observeActiveShortcuts(): Flow<List<RemoteShortcutModel>>
}

class FirestoreShortcutRepository(
    private val firebaseProvider: FirebaseClientProvider
) : RemoteShortcutRepository {

    override suspend fun fetchActiveShortcuts(): Result<List<RemoteShortcutModel>> {
        val db = firebaseProvider.firestore
            ?: return Result.failure(IllegalStateException("Firestore unavailable: Firebase is not configured."))
        return try {
            val snapshot = db.collection(COLLECTION_SHORTCUTS)
                .whereEqualTo("active", true)
                .get()
                .await()

            Result.success(snapshot.toValidatedShortcuts())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            firebaseProvider.handleFirestoreError(e, OperationType.LIST, COLLECTION_SHORTCUTS)
            Result.failure(e)
        }
    }

    override fun observeActiveShortcuts(): Flow<List<RemoteShortcutModel>> = callbackFlow {
        val db = firebaseProvider.firestore
        if (db == null) {
            close()
            return@callbackFlow
        }
        val registration = db.collection(COLLECTION_SHORTCUTS)
            .whereEqualTo("active", true)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    firebaseProvider.handleFirestoreError(error, OperationType.LIST, COLLECTION_SHORTCUTS)
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(snapshot.toValidatedShortcuts())
                }
            }
        awaitClose { registration.remove() }
    }

    private fun QuerySnapshot.toValidatedShortcuts(): List<RemoteShortcutModel> {
        val raw = toObjects(
            RemoteShortcutModel::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )
        return AdminSyncPolicy.validateAndSortShortcuts(raw)
    }

    companion object {
        const val COLLECTION_SHORTCUTS = "website_shortcuts"
    }
}
