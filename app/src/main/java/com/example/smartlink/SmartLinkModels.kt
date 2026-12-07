package com.example.smartlink

enum class SmartLinkOpenSource(val wireValue: String) {
    APP_LINK("app_link"),
    INSTALL_REFERRER("install_referrer")
}

enum class SmartLinkResolutionStatus {
    ACTIVE,
    INVALID,
    DISABLED,
    EXPIRED,
    NETWORK_ERROR,
    UNCONFIGURED
}

data class SmartLinkResolutionResult(
    val status: SmartLinkResolutionStatus,
    val linkId: String,
    val originalUrl: String? = null,
    val postTitle: String? = null,
    val thumbnailUrl: String? = null,
    val campaignName: String? = null,
    val category: String? = null,
    val showAd: Boolean = false,
    val errorMessage: String? = null
)

data class ParsedSmartLink(
    val linkId: String,
    val rawUrl: String
)

data class InstallReferrerPayload(
    val rawReferrer: String,
    val smartLinkId: String,
    val campaign: String? = null,
    val clickTimestampSeconds: Long = 0L,
    val installBeginTimestampSeconds: Long = 0L
)

sealed interface InstallReferrerFetchResult {
    data class Available(
        val rawReferrer: String,
        val clickTimestampSeconds: Long,
        val installBeginTimestampSeconds: Long
    ) : InstallReferrerFetchResult

    data class EmptyOrUnsupported(val reason: String) : InstallReferrerFetchResult

    data class TransientError(val reason: String) : InstallReferrerFetchResult
}

data class SmartLinkNotice(
    val linkId: String,
    val title: String,
    val message: String,
    val canRetry: Boolean = false
)
