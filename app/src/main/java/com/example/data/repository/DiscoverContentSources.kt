package com.example.data.repository

/**
 * Abstraction for Discover content providers.
 */
interface DiscoverContentSource {
    val sourceName: String
    suspend fun fetchCategories(): List<DiscoverCategory>
    suspend fun fetchDiscoverItems(): List<DiscoverItem>
}
