package com.qingyu.app.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MediaUrlsTest {
    @Test
    fun resolve_nullOrBlank_returnsNull() {
        assertThat(MediaUrls.resolve("http://host", null)).isNull()
        assertThat(MediaUrls.resolve("http://host", "  ")).isNull()
    }

    @Test
    fun resolve_absolute_kept() {
        assertThat(MediaUrls.resolve("http://host", "https://cdn/a.webp"))
            .isEqualTo("https://cdn/a.webp")
        assertThat(MediaUrls.resolve("http://host", "file:///data/avatars/me.jpg"))
            .isEqualTo("file:///data/avatars/me.jpg")
    }

    @Test
    fun resolve_relative_joinsBase() {
        assertThat(MediaUrls.resolve("http://10.0.2.2:8000/", "/uploads/avatars/1.webp"))
            .isEqualTo("http://10.0.2.2:8000/uploads/avatars/1.webp")
        assertThat(MediaUrls.resolve("https://meet.example.com", "uploads/avatars/1.webp"))
            .isEqualTo("https://meet.example.com/uploads/avatars/1.webp")
    }
}
