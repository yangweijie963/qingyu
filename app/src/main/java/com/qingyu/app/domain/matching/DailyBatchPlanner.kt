package com.qingyu.app.domain.matching

import com.qingyu.app.domain.model.DemoProfile
import com.qingyu.app.domain.model.PreferenceFilters
import com.qingyu.app.domain.model.RecommendationCard
import com.qingyu.app.domain.model.UserPersona

/**
 * Pure daily-batch selection: one batch of 3–5 cards; manual refresh prefers unseen ids.
 */
object DailyBatchPlanner {

    data class PlanResult(
        val cards: List<RecommendationCard>,
        val exhausted: Boolean
    )

    fun resolveExistingBatch(
        storedIds: List<String>,
        poolById: (String) -> DemoProfile?,
        excludedIds: Set<String>,
        persona: UserPersona,
        filters: PreferenceFilters
    ): PlanResult {
        val remaining = storedIds
            .mapNotNull(poolById)
            .filter { it.id !in excludedIds }
            .map { profile ->
                val raw = PreferenceMatcher.score(profile, persona, filters)
                val featured = PreferenceMatcher.featuredMatchScore(raw)
                RecommendationCard(
                    profile = profile,
                    matchScore = featured,
                    matchReason = PreferenceMatcher.buildMatchReason(profile, persona, filters, featured),
                    icebreaker = PreferenceMatcher.buildIcebreaker(profile, persona)
                )
            }
        return if (remaining.isEmpty()) {
            PlanResult(emptyList(), exhausted = true)
        } else {
            PlanResult(remaining, exhausted = false)
        }
    }

    fun createBatch(
        pool: List<DemoProfile>,
        persona: UserPersona,
        filters: PreferenceFilters,
        excludedIds: Set<String>,
        alreadyShownToday: Set<String>,
        preferUnseen: Boolean,
        limit: Int = 5
    ): PlanResult {
        val size = limit.coerceIn(3, 5)
        val primaryExcluded = if (preferUnseen) excludedIds + alreadyShownToday else excludedIds
        var ranked = PreferenceMatcher.rankRecommendations(
            pool = pool,
            persona = persona,
            filters = filters,
            excludedIds = primaryExcluded,
            limit = size
        )
        if (ranked.isEmpty() && preferUnseen) {
            ranked = PreferenceMatcher.rankRecommendations(
                pool = pool,
                persona = persona,
                filters = filters,
                excludedIds = excludedIds,
                limit = size
            )
        }
        return if (ranked.isEmpty()) {
            PlanResult(emptyList(), exhausted = true)
        } else {
            PlanResult(ranked, exhausted = false)
        }
    }
}
