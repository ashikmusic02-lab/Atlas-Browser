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
    private val firebaseProvider: FirebaseClientProvider,
    private val deviceCountryProvider: () -> String? = { null }
) : DiscoverContentSource {

    override val sourceName: String = "Stories"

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
            ?: throw IllegalStateException("Couldn't load stories. Check your connection.")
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
            ?: throw IllegalStateException("Couldn't load stories. Check your connection.")
        return try {
            val snapshot = db.collection(COLLECTION_POSTS)
                .whereEqualTo("published", true)
                .limit(MAX_QUERY_DOCUMENTS)
                .get()
                .await()

            val categoriesById = cachedCategories.orEmpty().associateBy { it.id }
            val rawPosts = snapshot.toObjects(
                DiscoverPostRemote::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            val items = AdminSyncPolicy.filterAndMapDiscoverPosts(
                rawPosts = rawPosts,
                categoriesById = categoriesById,
                deviceCountryCode = deviceCountryProvider(),
                nowMillis = System.currentTimeMillis(),
                maxPosts = MAX_VISIBLE_POSTS
            )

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
        const val DEFAULT_CACHE_TTL_MS = 15 * 60 * 1000L
        const val MAX_QUERY_DOCUMENTS = 60L
        const val MAX_VISIBLE_POSTS = 30
    }
}
