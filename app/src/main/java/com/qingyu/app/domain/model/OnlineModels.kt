package com.qingyu.app.domain.model

enum class AppMode {
    LOCAL,
    ONLINE
}

data class OnlineSettings(
    val mode: AppMode = AppMode.LOCAL,
    val backendBaseUrl: String = "http://10.0.2.2:8000",
    val accessToken: String = "",
    val userId: String = "",
    val username: String = ""
) {
    val isLoggedIn: Boolean
        get() = accessToken.isNotBlank() && userId.isNotBlank()

    val canUseOnline: Boolean
        get() = mode == AppMode.ONLINE && isLoggedIn
}

data class AuthCredentials(
    val username: String,
    val password: String,
    val phone: String = ""
)

data class NetworkError(
    val message: String,
    val cause: Throwable? = null
)

/** Daily recommendation exhaustion state for UI. */
data class DailyFeedState(
    val cards: List<RecommendationCard> = emptyList(),
    val exhausted: Boolean = false,
    val loading: Boolean = false,
    val errorMessage: String? = null
)
