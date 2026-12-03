package com.example.firebase

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

data class FirebaseAvailability(
    val isConfigured: Boolean = false,
    val hasGoogleWebClientId: Boolean = false,
    val projectId: String? = null,
    val databaseId: String? = null,
    val statusMessage: String = "Firebase not configured yet"
)

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

/**
 * Safely initializes Firebase services at runtime only when google-services.json
 * has been packaged into the APK. Allows Atlas Browser to run fully offline/locally
 * when google-services.json is absent, without hardcoding any keys or IDs.
 */
class FirebaseClientProvider(context: Context) {

    private val appContext = context.applicationContext

    val firebaseApp: FirebaseApp? by lazy { resolveOrInitializeFirebaseApp() }

    val webClientId: String? by lazy { readOptionalStringResource("default_web_client_id") }

    val customDatabaseId: String? by lazy { readOptionalStringResource("firestore_database_id") }

    val auth: FirebaseAuth? by lazy {
        firebaseApp?.let { app ->
            runCatching { FirebaseAuth.getInstance(app) }
                .onFailure { Log.w(TAG, "FirebaseAuth unavailable: ${it.message}") }
                .getOrNull()
        }
    }

    val firestore: FirebaseFirestore? by lazy {
        firebaseApp?.let { app ->
            runCatching {
                val dbId = customDatabaseId
                if (!dbId.isNullOrBlank()) {
                    FirebaseFirestore.getInstance(app, dbId)
                } else {
                    FirebaseFirestore.getInstance(app)
                }
            }
                .onFailure { Log.w(TAG, "FirebaseFirestore unavailable: ${it.message}") }
                .getOrNull()
        }
    }

    val functions: FirebaseFunctions? by lazy {
        firebaseApp?.let { app ->
            runCatching { FirebaseFunctions.getInstance(app) }
                .onFailure { Log.w(TAG, "FirebaseFunctions unavailable: ${it.message}") }
                .getOrNull()
        }
    }

    val analytics: FirebaseAnalytics? by lazy { resolveAnalytics() }

    @SuppressLint("MissingPermission")
    private fun resolveAnalytics(): FirebaseAnalytics? {
        return firebaseApp?.let {
            runCatching { FirebaseAnalytics.getInstance(appContext) }
                .onFailure { Log.w(TAG, "FirebaseAnalytics unavailable: ${it.message}") }
                .getOrNull()
        }
    }

    val availability: FirebaseAvailability by lazy {
        val app = firebaseApp
        val clientId = webClientId
        val dbId = customDatabaseId
        when {
            app == null -> FirebaseAvailability(
                isConfigured = false,
                hasGoogleWebClientId = false,
                projectId = null,
                databaseId = null,
                statusMessage = "Add google-services.json in app/ to connect Firebase."
            )
            clientId.isNullOrBlank() -> FirebaseAvailability(
                isConfigured = true,
                hasGoogleWebClientId = false,
                projectId = app.options.projectId,
                databaseId = dbId ?: "(default)",
                statusMessage = "Firebase connected (${app.options.projectId ?: "project"}); enable Google Sign-In in Firebase Console and re-download google-services.json."
            )
            else -> FirebaseAvailability(
                isConfigured = true,
                hasGoogleWebClientId = true,
                projectId = app.options.projectId,
                databaseId = dbId ?: "(default)",
                statusMessage = "Connected to Firebase (${app.options.projectId ?: "project"})"
            )
        }
    }

    private fun resolveOrInitializeFirebaseApp(): FirebaseApp? {
        FirebaseApp.getApps(appContext).firstOrNull()?.let { return it }
        val googleAppId = readOptionalStringResource("google_app_id")
        if (googleAppId.isNullOrBlank()) {
            Log.i(TAG, "google-services.json not present; running in local fallback mode.")
            return null
        }
        return runCatching { FirebaseApp.initializeApp(appContext) }
            .onFailure { Log.w(TAG, "FirebaseApp initialization skipped: ${it.message}") }
            .getOrNull()
    }

    @SuppressLint("DiscouragedApi")
    private fun readOptionalStringResource(resourceName: String): String? {
        val resId = appContext.resources.getIdentifier(resourceName, "string", appContext.packageName)
        if (resId == 0) return null
        return runCatching { appContext.getString(resId).trim().takeIf { it.isNotEmpty() } }
            .getOrNull()
    }

    fun handleFirestoreError(
        exception: Throwable,
        operationType: OperationType,
        path: String?
    ): String {
        val causes = generateSequence(exception) { it.cause }
        val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
            ?: causes.firstOrNull { it !is CancellationException }
            ?: exception

        val currentUser = auth?.currentUser
        val providerInfoList = currentUser?.providerData?.map { provider ->
            JSONObject().apply {
                put("providerId", provider.providerId)
                put("email", provider.email)
            }
        } ?: emptyList()

        val authInfoJson = JSONObject().apply {
            put("userId", currentUser?.uid)
            put("email", currentUser?.email)
            put("emailVerified", currentUser?.isEmailVerified)
            put("tenantId", currentUser?.tenantId)
            put("providerInfo", JSONArray(providerInfoList))
        }

        val errorInfoJson = JSONObject().apply {
            put("error", rootError.message ?: rootError.toString())
            put("operationType", operationType.value)
            put("path", path)
            put("authInfo", authInfoJson)
        }

        val jsonString = errorInfoJson.toString()
        Log.e("FirestoreError", "Firestore Error: $jsonString")
        return jsonString
    }

    private companion object {
        const val TAG = "FirebaseClientProvider"
    }
}
