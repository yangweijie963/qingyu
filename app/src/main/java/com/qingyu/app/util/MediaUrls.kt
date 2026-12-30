package com.qingyu.app.util

object MediaUrls {
    fun resolve(baseUrl: String, avatarUrl: String?): String? {
        val raw = avatarUrl?.trim().orEmpty()
        if (raw.isEmpty()) return null
        if (raw.startsWith("http://") || raw.startsWith("https://") ||
            raw.startsWith("file:") || raw.startsWith("content:")
        ) {
            return raw
        }
        val base = baseUrl.trimEnd('/')
        return if (raw.startsWith("/")) "$base$raw" else "$base/$raw"
    }
}
