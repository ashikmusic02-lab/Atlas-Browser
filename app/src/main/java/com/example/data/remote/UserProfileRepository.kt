package com.example.data.remote

import com.example.data.auth.BrowserUser
import com.example.firebase.FirebaseClientProvider
import com.example.firebase.OperationType
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

interface UserProfileRepository {
    suspend fun ensureProfileExists(
        user: BrowserUser,
        preferredTheme: String,
        preferredSearchEngine: String
    ): Result<UserProfileRemote>

    suspend fun fetchCurrentProfile(): Result<UserProfileRemote?>

    suspend fun updatePreferences(
        preferredTheme: String,
        preferredSearchEngine: String
    ): Result<Unit>
}

class FirestoreUserProfileRepository(
    private val firebaseProvider: FirebaseClientProvider
) : UserProfileRepository {

    private fun requireUserId(): String {
        return firebaseProvider.auth?.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing user profile.")
    }

    override suspend fun ensureProfileExists(
        user: BrowserUser,
        preferredTheme: String,
        preferredSearchEngine: String
    ): Result<UserProfileRemote> {
        val db = firebaseProvider.firestore
            ?: return Result.failure(IllegalStateException("Firestore unavailable: Firebase is not configured."))
        val path = "$COLLECTION_USERS/${user.uid}"
        return try {
            val uid = requireUserId()
            check(uid == user.uid) { "Signed-in user mismatch; refusing cross-user profile write." }
            val docRef = db.collection(COLLECTION_USERS).document(uid)
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                val existing = snapshot.toObject(
                    UserProfileRemote::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                val safeDisplayName = (user.displayName ?: existing?.displayName ?: "Atlas User")
                    .trim()
                    .ifBlank { "Atlas User" }
                    .take(80)
                val partialUpdate = buildMap<String, Any> {
                    put("displayName", safeDisplayName)
                    user.email?.take(160)?.let { put("email", it) }
                    user.photoUrl?.take(500)?.let { put("photoUrl", it) }
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(partialUpdate).await()
                val refreshed = docRef.get().await().toObject(
                    UserProfileRemote::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: UserProfileRemote(
                    id = uid,
                    userId = uid,
                    displayName = safeDisplayName,
                    email = user.email,
                    photoUrl = user.photoUrl,
                    preferredTheme = preferredTheme,
                    preferredSearchEngine = preferredSearchEngine,
                    role = "USER"
                )
                Result.success(refreshed)
            } else {
                val safeDisplayName = (user.displayName ?: "Atlas User")
                    .trim()
                    .ifBlank { "Atlas User" }
                    .take(80)
                val createPayload = buildMap<String, Any> {
                    put("userId", uid)
                    put("displayName", safeDisplayName)
                    user.email?.take(160)?.let { put("email", it) }
                    user.photoUrl?.take(500)?.let { put("photoUrl", it) }
                    put("preferredTheme", preferredTheme.take(24))
                    put("preferredSearchEngine", preferredSearchEngine.take(24))
                    put("role", "USER")
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(createPayload).await()
                Result.success(
                    UserProfileRemote(
                        id = uid,
                        userId = uid,
                        displayName = safeDisplayName,
                        email = user.email,
                        photoUrl = user.photoUrl,
                        preferredTheme = preferredTheme,
                        preferredSearchEngine = preferredSearchEngine,
                        role = "USER"
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            firebaseProvider.handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun fetchCurrentProfile(): Result<UserProfileRemote?> {
        val db = firebaseProvider.firestore
            ?: return Result.failure(IllegalStateException("Firestore unavailable: Firebase is not configured."))
        val uid = firebaseProvider.auth?.currentUser?.uid ?: return Result.success(null)
        val path = "$COLLECTION_USERS/$uid"
        return try {
            val snapshot = db.collection(COLLECTION_USERS).document(uid).get().await()
            val profile = snapshot.toObject(
                UserProfileRemote::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            firebaseProvider.handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    override suspend fun updatePreferences(
        preferredTheme: String,
        preferredSearchEngine: String
    ): Result<Unit> {
        val db = firebaseProvider.firestore
            ?: return Result.failure(IllegalStateException("Firestore unavailable: Firebase is not configured."))
        var path = COLLECTION_USERS
        return try {
            val uid = requireUserId()
            path = "$COLLECTION_USERS/$uid"
            db.collection(COLLECTION_USERS).document(uid).update(
                mapOf(
                    "preferredTheme" to preferredTheme.take(24),
                    "preferredSearchEngine" to preferredSearchEngine.take(24),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            firebaseProvider.handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    companion object {
        const val COLLECTION_USERS = "users"
    }
}
