package com.example.data.repository

import com.example.R

/**
 * Abstraction designed so future phases (remote Discover & Admin Panel sync)
 * can swap in a remote-backed source without changing ViewModels or Composables.
 */
interface DiscoverContentSource {
    val sourceName: String
    suspend fun fetchCategories(): List<DiscoverCategory>
    suspend fun fetchDiscoverItems(): List<DiscoverItem>
}

/**
 * Curated offline-capable content source used prior to backend integration.
 */
class LocalCuratedDiscoverSource : DiscoverContentSource {

    override val sourceName: String = "Local Curated Catalog"

    private val techCategory = DiscoverCategory(id = "tech", label = "Technology", sortOrder = 1)
    private val scienceCategory = DiscoverCategory(id = "science", label = "Science", sortOrder = 2)
    private val worldCategory = DiscoverCategory(id = "world", label = "World", sortOrder = 3)
    private val designCategory = DiscoverCategory(id = "design", label = "Design", sortOrder = 4)
    private val toolsCategory = DiscoverCategory(id = "tools", label = "Web Tools", sortOrder = 5)
    private val cultureCategory = DiscoverCategory(id = "culture", label = "Culture", sortOrder = 6)

    override suspend fun fetchCategories(): List<DiscoverCategory> = listOf(
        techCategory,
        scienceCategory,
        worldCategory,
        designCategory,
        toolsCategory,
        cultureCategory
    )

    override suspend fun fetchDiscoverItems(): List<DiscoverItem> = listOf(
        DiscoverItem(
            id = "disc_hero_wiki",
            title = "Explore Humanity's Open Knowledge Atlas",
            description = "Dive into curated global encyclopedic articles, historical timelines, and daily featured discoveries compiled by contributors worldwide.",
            thumbnailUrl = null,
            localArtworkRes = R.drawable.img_discover_hero,
            destinationUrl = "https://en.wikipedia.org/wiki/Portal:Current_events",
            category = worldCategory,
            publishedAtMillis = 1775001600000L,
            publishedDateLabel = "Apr 1, 2026",
            sourceName = "Wikipedia",
            isFeatured = true,
            isTrending = true,
            isRecommendedWebsite = true,
            readTimeLabel = "Global Portal"
        ),
        DiscoverItem(
            id = "disc_science_nasa",
            title = "Deep Space Missions, Earth Telemetry & Cosmic Imagery",
            description = "Follow active orbital observatories, climate satellites, planetary rovers, and live astrophysics research briefings.",
            thumbnailUrl = null,
            localArtworkRes = R.drawable.img_discover_science,
            destinationUrl = "https://science.nasa.gov",
            category = scienceCategory,
            publishedAtMillis = 1774915200000L,
            publishedDateLabel = "Mar 31, 2026",
            sourceName = "NASA Science",
            isFeatured = true,
            isRecommendedWebsite = true,
            readTimeLabel = "Science Portal"
        ),
        DiscoverItem(
            id = "disc_tech_mdn",
            title = "Modern Web Platform Standards & Interactive Guides",
            description = "Open reference documentation for CSS Grid, WebGPU, Progressive Web Apps, accessibility semantics, and modern browser APIs.",
            thumbnailUrl = null,
            localArtworkRes = R.drawable.img_discover_tech,
            destinationUrl = "https://developer.mozilla.org/en-US/docs/Web",
            category = techCategory,
            publishedAtMillis = 1774828800000L,
            publishedDateLabel = "Mar 30, 2026",
            sourceName = "MDN Web Docs",
            isFeatured = true,
            isTrending = true,
            isRecommendedWebsite = true,
            readTimeLabel = "Developer Guide"
        ),
        DiscoverItem(
            id = "disc_tech_hn",
            title = "Engineering Discussions & Open-Source Launches",
            description = "Real-time community ranking of computer science essays, systems architecture deep dives, and independent software releases.",
            thumbnailUrl = null,
            localArtworkRes = null,
            destinationUrl = "https://news.ycombinator.com",
            category = techCategory,
            publishedAtMillis = 1774742400000L,
            publishedDateLabel = "Mar 29, 2026",
            sourceName = "Hacker News",
            isTrending = true,
            isRecommendedWebsite = true,
            readTimeLabel = "Community"
        ),
        DiscoverItem(
            id = "disc_world_reuters",
            title = "International Headlines & Global Market Briefings",
            description = "Independent international reporting across technology policy, global trade, energy transitions, and world affairs.",
            thumbnailUrl = null,
            localArtworkRes = null,
            destinationUrl = "https://www.reuters.com",
            category = worldCategory,
            publishedAtMillis = 1774656000000L,
            publishedDateLabel = "Mar 28, 2026",
            sourceName = "Reuters",
            isTrending = true,
            readTimeLabel = "World News"
        ),
        DiscoverItem(
            id = "disc_design_m3",
            title = "Material Design 3 Systems & Adaptive Layout Patterns",
            description = "Explore typography scales, dynamic color tokens, canonical large-screen layouts, and accessible touch ergonomics.",
            thumbnailUrl = null,
            localArtworkRes = null,
            destinationUrl = "https://m3.material.io",
            category = designCategory,
            publishedAtMillis = 1774569600000L,
            publishedDateLabel = "Mar 27, 2026",
            sourceName = "Material Design",
            isRecommendedWebsite = true,
            readTimeLabel = "Design System"
        ),
        DiscoverItem(
            id = "disc_tools_archive",
            title = "Internet Archive — Universal Digital Library",
            description = "Browse millions of free books, historical web snapshots via the Wayback Machine, audio recordings, and open research collections.",
            thumbnailUrl = null,
            localArtworkRes = null,
            destinationUrl = "https://archive.org",
            category = toolsCategory,
            publishedAtMillis = 1774483200000L,
            publishedDateLabel = "Mar 26, 2026",
            sourceName = "Internet Archive",
            isRecommendedWebsite = true,
            readTimeLabel = "Digital Library"
        ),
        DiscoverItem(
            id = "disc_tools_wolfram",
            title = "Computational Knowledge Engine & Unit Explorer",
            description = "Compute mathematical expressions, scientific constants, currency conversions, and structured data visualizations directly on the web.",
            thumbnailUrl = null,
            localArtworkRes = null,
            destinationUrl = "https://www.wolframalpha.com",
            category = toolsCategory,
            publishedAtMillis = 1774396800000L,
            publishedDateLabel = "Mar 25, 2026",
            sourceName = "WolframAlpha",
            isRecommendedWebsite = true,
            readTimeLabel = "Web Utility"
        ),
        DiscoverItem(
            id = "disc_science_arxiv",
            title = "Open-Access Preprints in Physics, Math & Computing",
            description = "Read newly submitted research manuscripts across machine learning, quantum information, astrophysics, and applied mathematics.",
            thumbnailUrl = null,
            localArtworkRes = null,
            destinationUrl = "https://arxiv.org",
            category = scienceCategory,
            publishedAtMillis = 1774310400000L,
            publishedDateLabel = "Mar 24, 2026",
            sourceName = "arXiv",
            isTrending = true,
            readTimeLabel = "Research"
        ),
        DiscoverItem(
            id = "disc_culture_europeana",
            title = "Digitized Artworks, Manuscripts & Cultural Heritage",
            description = "Discover high-resolution museum collections, historical maps, architectural archives, and curated exhibitions across continents.",
            thumbnailUrl = null,
            localArtworkRes = null,
            destinationUrl = "https://www.europeana.eu",
            category = cultureCategory,
            publishedAtMillis = 1774224000000L,
            publishedDateLabel = "Mar 23, 2026",
            sourceName = "Europeana",
            isRecommendedWebsite = true,
            readTimeLabel = "Exhibition"
        )
    )
}

/**
 * Placeholder source reserved for future Admin Panel + Firebase Firestore integration.
 * Intentionally unconfigured in Phase 3 (no Firebase dependency yet).
 */
class RemoteDiscoverContentSource(
    private val endpointHint: String? = null
) : DiscoverContentSource {

    override val sourceName: String = "Remote Admin Feed (Placeholder)"

    val isConfigured: Boolean
        get() = !endpointHint.isNullOrBlank()

    override suspend fun fetchCategories(): List<DiscoverCategory> {
        throw IllegalStateException(
            "Remote Discover source is not connected yet. Firebase and Admin Panel sync will be enabled in a later phase."
        )
    }

    override suspend fun fetchDiscoverItems(): List<DiscoverItem> {
        throw IllegalStateException(
            "Remote Discover source is not connected yet. Firebase and Admin Panel sync will be enabled in a later phase."
        )
    }
}
