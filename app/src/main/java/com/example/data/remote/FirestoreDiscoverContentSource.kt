package com.example.data.remote

import com.example.data.repository.DiscoverCategory
import com.example.data.repository.DiscoverContentSource
import com.example.data.repository.DiscoverItem
import com.example.firebase.FirebaseClientProvider
import com.example.firebase.OperationType
import com.google.firebase.firestore.DocumentSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Remote Discover content source backed by Cloud Firestore collections
 * (`discover_categories` and `discover_posts`), with safe in-memory caching
 * and strict URL validation.
 */
class FirestoreDiscoverContentSource(
    private val firebaseProvider: FirebaseClientProvider
) : DiscoverContentSource {

    override val sourceName: String = "Cloud Firestore"

    @Volatile
    private var cachedCategories: List<DiscoverCategory>? = null

    @Volatile
    private var cachedItems: List<DiscoverItem>? = null

    @Volatile
    private var lastFetchTimeMillis: Long = 0L

    fun hasFreshCache(ttlMillis: Long = DEFAULT_CACHE_TTL_MS): Boolean {
        return cachedItems != null && (System.currentTimeMillis() - lastFetchTimeMillis) <= ttlMillis
    }

    fun getCachedCategoriesOrEmpty(): List<DiscoverCategory> = cachedCategories.orEmpty()

    fun getCachedItemsOrNull(): List<DiscoverItem>? = cachedItems

    fun invalidateCache() {
        cachedCategories = null
        cachedItems = null
        lastFetchTimeMillis = 0L
    }

    override suspend fun fetchCategories(): List<DiscoverCategory> {
        val db = firebaseProvider.firestore
            ?: throw IllegalStateException("Firestore unavailable: Firebase is not configured.")
        return try {
            val snapshot = db.collection(COLLECTION_CATEGORIES)
                .whereEqualTo("active", true)
                .get()
                .await()

            val rawCategories = snapshot.toObjects(
                DiscoverCategoryRemote::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            val categories = AdminSyncPolicy.mapRemoteCategories(rawCategories)

            cachedCategories = categories
            categories
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            firebaseProvider.handleFirestoreError(e, OperationType.LIST, COLLECTION_CATEGORIES)
            throw e
        }
    }

    override suspend fun fetchDiscoverItems(): List<DiscoverItem> {
        val db = firebaseProvider.firestore
            ?: throw IllegalStateException("Firestore unavailable: Firebase is not configured.")
        return try {
            val snapshot = db.collection(COLLECTION_POSTS)
                .whereEqualTo("published", true)
                .get()
                .await()

            val categoriesById = cachedCategories.orEmpty().associateBy { it.id }

            val items = snapshot.toObjects(
                DiscoverPostRemote::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
                .mapNotNull { remote -> AdminSyncPolicy.mapRemotePostOrNull(remote, categoriesById) }
                .sortedByDescending { it.publishedAtMillis }

            cachedItems = items
            lastFetchTimeMillis = System.currentTimeMillis()
            items
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            firebaseProvider.handleFirestoreError(e, OperationType.LIST, COLLECTION_POSTS)
            throw e
        }
    }

    companion object {
        const val COLLECTION_CATEGORIES = "discover_categories"
        const val COLLECTION_POSTS = "discover_posts"
        const val DEFAULT_CACHE_TTL_MS = 5 * 60 * 1000L
    }
}
