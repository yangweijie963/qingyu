package com.qingyu.app.domain

import com.google.common.truth.Truth.assertThat
import com.qingyu.app.data.demo.DemoProfiles
import com.qingyu.app.domain.matching.PreferenceMatcher
import com.qingyu.app.domain.model.Gender
import com.qingyu.app.domain.model.PreferenceFilters
import com.qingyu.app.domain.model.UserPersona
import org.junit.Test

class PreferenceMatcherTest {

    private val persona = UserPersona(
        nickname = "测试用户",
        age = 27,
        gender = Gender.FEMALE,
        city = "杭州",
        interests = listOf("咖啡", "读书", "徒步"),
        communicationStyle = "慢热、喜欢深度长聊",
        lookingFor = "可以深度交流的朋友",
        tags = listOf("咖啡", "读书"),
        onboardingCompleted = true
    )

    private val filters = PreferenceFilters(
        city = "杭州",
        sameCityPreferred = true,
        ageMin = 20,
        ageMax = 35,
        genderPreference = Gender.ANY
    )

    @Test
    fun rankRecommendations_prefersSharedInterestsAndCity() {
        val ranked = PreferenceMatcher.rankRecommendations(
            pool = DemoProfiles.all,
            persona = persona,
            filters = filters,
            limit = 5
        )
        assertThat(ranked).isNotEmpty()
        assertThat(ranked.size).isAtMost(5)
        // Featured display scores live in the「精选同频」band
        assertThat(ranked.first().matchScore).isAtLeast(68f)
        assertThat(ranked.first().matchScore).isAtMost(96f)
        ranked.forEach { card ->
            assertThat(card.matchScore).isAtLeast(68f)
            assertThat(card.matchScore).isAtMost(96f)
            assertThat(card.matchReason).isNotEmpty()
            assertThat(card.icebreaker).isNotEmpty()
        }
        // Hangzhou coffee/reading profiles should appear near top
        val topCities = ranked.take(3).map { it.profile.city }
        assertThat(topCities).contains("杭州")
    }

    @Test
    fun featuredMatchScore_mapsIntoFeaturedBandAndPreservesOrder() {
        val low = PreferenceMatcher.featuredMatchScore(10f)
        val mid = PreferenceMatcher.featuredMatchScore(50f)
        val high = PreferenceMatcher.featuredMatchScore(90f)
        assertThat(low).isAtLeast(68f)
        assertThat(high).isAtMost(96f)
        assertThat(mid).isGreaterThan(low)
        assertThat(high).isGreaterThan(mid)
        assertThat(PreferenceMatcher.featuredMatchScore(0f)).isEqualTo(68f)
        assertThat(PreferenceMatcher.featuredMatchScore(100f)).isEqualTo(96f)
    }

    @Test
    fun extractPersonaFromConversation_keepsInterestsWhenHeuristicFindsNone() {
        val existing = persona.copy(
            interests = listOf("咖啡", "徒步"),
            tags = listOf("咖啡", "徒步"),
            bio = "最近在关注：咖啡、徒步。"
        )
        val extracted = PreferenceMatcher.extractPersonaFromConversation(
            nickname = "阿柚",
            answers = listOf("今天天气不错，随便聊聊"),
            existing = existing
        )
        assertThat(extracted.interests).containsExactly("咖啡", "徒步").inOrder()
        assertThat(extracted.tags).containsAtLeast("咖啡", "徒步")
        assertThat(extracted.bio).contains("咖啡")
        assertThat(extracted.bio).contains("徒步")
    }

    @Test
    fun filterProfiles_respectsAgeAndGender() {
        val strict = filters.copy(ageMin = 30, ageMax = 34, genderPreference = Gender.MALE)
        val filtered = PreferenceMatcher.filterProfiles(DemoProfiles.all, persona, strict)
        assertThat(filtered).isNotEmpty()
        filtered.forEach {
            assertThat(it.age).isAtLeast(30)
            assertThat(it.age).isAtMost(34)
            assertThat(it.gender).isEqualTo(Gender.MALE)
        }
    }

    @Test
    fun filterProfiles_excludesIds() {
        val excluded = setOf("p01", "p09")
        val filtered = PreferenceMatcher.filterProfiles(
            DemoProfiles.all, persona, filters, excludedIds = excluded
        )
        assertThat(filtered.map { it.id }).containsNoneIn(excluded)
    }

    @Test
    fun extractPersonaFromConversation_pullsInterestsAndCity() {
        val answers = listOf(
            "最近迷上了徒步和摄影，也爱喝咖啡",
            "我比较慢热，喜欢深度一点的聊天",
            "想找一起出发的户外搭子",
            "我在杭州，同城优先吧",
            "我是女生，27岁"
        )
        val extracted = PreferenceMatcher.extractPersonaFromConversation("阿柚", answers)
        assertThat(extracted.nickname).isEqualTo("阿柚")
        assertThat(extracted.city).isEqualTo("杭州")
        assertThat(extracted.interests).containsAtLeast("徒步", "摄影", "咖啡")
        assertThat(extracted.onboardingCompleted).isTrue()
        assertThat(extracted.bio).isNotEmpty()
        assertThat(extracted.lookingFor).contains("户外")
    }

    @Test
    fun extractInterests_fromCatalog() {
        val interests = PreferenceMatcher.extractInterests("周末爱看电影和打羽毛球，偶尔听播客")
        assertThat(interests).containsAtLeast("电影", "羽毛球", "播客")
    }

    @Test
    fun extractCity_findsKnownCity() {
        assertThat(PreferenceMatcher.extractCity("我住在成都高新区")).isEqualTo("成都")
        assertThat(PreferenceMatcher.extractCity("没有城市信息")).isNull()
    }

    @Test
    fun score_sameCityBeatsDifferentCityWhenPreferred() {
        val hangzhou = DemoProfiles.byId("p01")!!
        val shanghai = DemoProfiles.byId("p03")!!
        val s1 = PreferenceMatcher.score(hangzhou, persona, filters)
        val s2 = PreferenceMatcher.score(shanghai, persona, filters)
        assertThat(s1).isGreaterThan(s2)
    }
}
