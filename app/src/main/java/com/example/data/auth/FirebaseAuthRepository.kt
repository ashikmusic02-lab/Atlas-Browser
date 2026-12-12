package com.example.data.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.firebase.FirebaseAvailability
import com.example.firebase.FirebaseClientProvider
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Google Sign-In repository backed by Jetpack Credential Manager + FirebaseAuth.
 * Gracefully degrades to signed-out offline mode when google-services.json is absent.
 */
class FirebaseAuthRepository(
    private val firebaseProvider: FirebaseClientProvider
) : AuthRepository {

    override val availability: FirebaseAvailability
        get() = firebaseProvider.availability

    private val _currentUser = MutableStateFlow<BrowserUser?>(null)
    override val currentUser: StateFlow<BrowserUser?> = _currentUser.asStateFlow()

    @Volatile
    private var observerStarted = false

    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        _currentUser.value = firebaseAuth.currentUser?.toBrowserUser()
    }

    override fun initializeObserver() {
        if (observerStarted) return
        val auth = firebaseProvider.auth ?: return
        synchronized(this) {
            if (observerStarted) return
            observerStarted = true
            _currentUser.value = auth.currentUser?.toBrowserUser()
            auth.addAuthStateListener(authStateListener)
        }
    }

    override suspend fun attemptSilentSignIn(context: Context): Result<BrowserUser?> {
        val auth = firebaseProvider.auth ?: return Result.success(null)
        auth.currentUser?.let { return Result.success(it.toBrowserUser()) }

        val clientId = firebaseProvider.webClientId ?: return Result.success(null)
        return try {
            val credentialManager = CredentialManager.create(context)
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(clientId)
                .setAutoSelectEnabled(true)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val response = credentialManager.getCredential(context, request)
            val cred = response.credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val idToken = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(idToken, null)
                ).await()
                val user = authResult.user?.toBrowserUser()
                _currentUser.value = user
                Result.success(user)
            } else {
                Result.success(null)
            }
        } catch (_: NoCredentialException) {
            Result.success(null)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.success(null)
        }
    }

    override suspend fun signInWithGoogle(activityContext: Context): Result<BrowserUser> {
        val hostActivity = findActivity(activityContext)
        if (hostActivity == null || hostActivity.isFinishing || hostActivity.isDestroyed) {
            Log.e(TAG, "Google Sign-In failed: a live host Activity context is required")
            return Result.failure(
                IllegalStateException("Unable to open Google Sign-In right now. Please try again.")
            )
        }
        val auth = firebaseProvider.auth
            ?: run {
                Log.w(TAG, "Auth unavailable during signInWithGoogle")
                return Result.failure(
                    IllegalStateException("Sign-in is currently unavailable.")
                )
            }
        val clientId = firebaseProvider.webClientId
            ?: run {
                Log.w(TAG, "Google web client ID unavailable during signInWithGoogle")
                return Result.failure(
                    IllegalStateException("Sign-in is currently unavailable.")
                )
            }

        return try {
            val credentialManager = CredentialManager.create(hostActivity)
            val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()
            val cred = credentialManager.getCredential(hostActivity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val idToken = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(idToken, null)
                ).await()
                val signedInUser = authResult.user?.toBrowserUser()
                    ?: return Result.failure(IllegalStateException("Sign-in succeeded without a user record."))
                _currentUser.value = signedInUser
                Result.success(signedInUser)
            } else {
                Log.e(TAG, "Google Sign-In failed: unexpected credential type ${cred.type}")
                Result.failure(IllegalStateException("Unexpected credential type received."))
            }
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google credential available on device: ${e.message}", e)
            Result.failure(
                IllegalStateException("No Google account is available on this device. Add a Google account in device Settings and try again.")
            )
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
            Result.failure(AuthCancelledException("Sign-in was cancelled."))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Google Sign-In failed", t)
            val message = t.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Google Sign-In failed. Please try again."
            val failure = if (t is Exception && !t.localizedMessage.isNullOrBlank()) {
                t
            } else {
                IllegalStateException(message, t)
            }
            Result.failure(failure)
        }
    }

    private tailrec fun findActivity(context: Context?): Activity? = when (context) {
        is Activity -> context
        is ContextWrapper -> findActivity(context.baseContext)
        else -> null
    }

    override suspend fun signOut(context: Context): Result<Unit> = withContext(NonCancellable) {
        try {
            val auth = firebaseProvider.auth
            if (auth == null) {
                _currentUser.value = null
                return@withContext Result.success(Unit)
            }
            try {
                CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            }
            auth.signOut()
            _currentUser.value = null
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Sign-out failed", e)
            Result.failure(e)
        }
    }

    fun release() {
        firebaseProvider.auth?.removeAuthStateListener(authStateListener)
    }

    private fun FirebaseUser.toBrowserUser(): BrowserUser = BrowserUser(
        uid = uid,
        displayName = displayName,
        email = email,
        photoUrl = photoUrl?.toString(),
        emailVerified = isEmailVerified
    )

    private companion object {
        const val TAG = "Auth"
    }
}
