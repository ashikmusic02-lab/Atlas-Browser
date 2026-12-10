package com.example.data.auth

import android.content.Context
import com.example.data.remote.UserProfileRemote
import com.example.firebase.FirebaseAvailability
import kotlinx.coroutines.flow.StateFlow

data class BrowserUser(
    val uid: String,
    val displayName: String?,
    val email: String?,
    val photoUrl: String?,
    val emailVerified: Boolean
)

sealed interface AuthUiState {
    data class FirebaseNotConfigured(val message: String) : AuthUiState
    data object SignedOut : AuthUiState
    data object Loading : AuthUiState
    data class SignedIn(
        val user: BrowserUser,
        val profile: UserProfileRemote? = null
    ) : AuthUiState
    data class Error(val message: String) : AuthUiState
}

class AuthCancelledException(message: String) : Exception(message)

interface AuthRepository {
    val currentUser: StateFlow<BrowserUser?>
    val availability: FirebaseAvailability

    fun initializeObserver() {}
    suspend fun attemptSilentSignIn(context: Context): Result<BrowserUser?>
    suspend fun signInWithGoogle(activityContext: Context): Result<BrowserUser>
    suspend fun signOut(context: Context): Result<Unit>
}
