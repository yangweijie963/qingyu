package com.qingyu.app.domain

import com.google.common.truth.Truth.assertThat
import com.qingyu.app.data.demo.DemoProfiles
import com.qingyu.app.domain.matching.DailyBatchPlanner
import com.qingyu.app.domain.model.Gender
import com.qingyu.app.domain.model.PreferenceFilters
import com.qingyu.app.domain.model.UserPersona
import org.junit.Test

class DailyBatchPlannerTest {

    private val persona = UserPersona(
        nickname = "测试",
        age = 27,
        gender = Gender.FEMALE,
        city = "杭州",
        interests = listOf("咖啡", "读书"),
        onboardingCompleted = true
    )
    private val filters = PreferenceFilters(city = "杭州", sameCityPreferred = true)

    @Test
    fun resolveExistingBatch_emptyWhenAllExcluded_marksExhausted() {
        val ids = listOf("p01", "p02", "p03")
        val result = DailyBatchPlanner.resolveExistingBatch(
            storedIds = ids,
            poolById = { DemoProfiles.byId(it) },
            excludedIds = ids.toSet(),
            persona = persona,
            filters = filters
        )
        assertThat(result.cards).isEmpty()
        assertThat(result.exhausted).isTrue()
    }

    @Test
    fun resolveExistingBatch_keepsRemainingCards() {
        val ids = listOf("p01", "p02", "p03")
        val result = DailyBatchPlanner.resolveExistingBatch(
            storedIds = ids,
            poolById = { DemoProfiles.byId(it) },
            excludedIds = setOf("p01"),
            persona = persona,
            filters = filters
        )
        assertThat(result.cards.map { it.profile.id }).containsExactly("p02", "p03").inOrder()
        assertThat(result.exhausted).isFalse()
    }

    @Test
    fun createBatch_sizeBetween3And5() {
        val result = DailyBatchPlanner.createBatch(
            pool = DemoProfiles.all,
            persona = persona,
            filters = filters,
            excludedIds = emptySet(),
            alreadyShownToday = emptySet(),
            preferUnseen = false,
            limit = 5
        )
        assertThat(result.cards.size).isAtLeast(3)
        assertThat(result.cards.size).isAtMost(5)
        assertThat(result.exhausted).isFalse()
    }

    @Test
    fun createBatch_preferUnseen_avoidsAlreadyShownFirst() {
        val shown = DemoProfiles.all.take(8).map { it.id }.toSet()
        val result = DailyBatchPlanner.createBatch(
            pool = DemoProfiles.all,
            persona = persona,
            filters = PreferenceFilters(sameCityPreferred = false),
            excludedIds = emptySet(),
            alreadyShownToday = shown,
            preferUnseen = true,
            limit = 5
        )
        assertThat(result.cards).isNotEmpty()
        result.cards.forEach { card ->
            assertThat(shown).doesNotContain(card.profile.id)
        }
    }

    @Test
    fun createBatch_fallsBackWhenOnlyShownRemain() {
        val allIds = DemoProfiles.all.map { it.id }.toSet()
        val result = DailyBatchPlanner.createBatch(
            pool = DemoProfiles.all,
            persona = persona,
            filters = PreferenceFilters(sameCityPreferred = false),
            excludedIds = emptySet(),
            alreadyShownToday = allIds,
            preferUnseen = true,
            limit = 4
        )
        assertThat(result.cards).isNotEmpty()
        assertThat(result.exhausted).isFalse()
    }
}
