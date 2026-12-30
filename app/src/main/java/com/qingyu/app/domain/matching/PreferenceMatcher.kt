package com.qingyu.app.domain.matching

import com.qingyu.app.domain.model.DemoProfile
import com.qingyu.app.domain.model.Gender
import com.qingyu.app.domain.model.PreferenceFilters
import com.qingyu.app.domain.model.RecommendationCard
import com.qingyu.app.domain.model.UserPersona
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Scores and ranks demo profiles against the user's persona + hard filters.
 * Pure Kotlin — unit-testable without Android framework.
 */
object PreferenceMatcher {

    fun filterProfiles(
        pool: List<DemoProfile>,
        persona: UserPersona,
        filters: PreferenceFilters,
        excludedIds: Set<String> = emptySet()
    ): List<DemoProfile> {
        return pool.filter { profile ->
            if (profile.id in excludedIds) return@filter false
            if (profile.age !in filters.ageMin..filters.ageMax) return@filter false
            if (filters.genderPreference != Gender.ANY &&
                profile.gender != filters.genderPreference
            ) {
                return@filter false
            }
            if (filters.sameCityPreferred &&
                filters.city.isNotBlank() &&
                profile.city != filters.city &&
                persona.city.isNotBlank() &&
                profile.city != persona.city
            ) {
                // Soft filter handled in scoring; hard same-city only when city is set as exclusive.
                // Keep candidates but they will rank lower — do not hard-exclude here.
            }
            true
        }
    }

    fun score(
        profile: DemoProfile,
        persona: UserPersona,
        filters: PreferenceFilters
    ): Float {
        var score = 0f

        // Interest overlap (0..40)
        val userInterests = normalizeTokens(persona.interests + persona.tags)
        val peerInterests = normalizeTokens(profile.interests + profile.tags)
        val overlap = userInterests.intersect(peerInterests)
        val interestScore = when {
            userInterests.isEmpty() -> 18f
            peerInterests.isEmpty() -> 10f
            else -> {
                val ratio = overlap.size.toFloat() / max(1, min(userInterests.size, 5))
                (ratio * 40f).coerceIn(0f, 40f)
            }
        }
        score += interestScore

        // Looking-for / communication style textual affinity (0..25)
        score += textAffinity(
            persona.lookingFor + " " + persona.communicationStyle,
            profile.lookingFor + " " + profile.communicationStyle + " " + profile.bio
        ) * 25f

        // City preference (0..20)
        val preferredCity = filters.city.ifBlank { persona.city }
        score += when {
            preferredCity.isBlank() -> 10f
            profile.city == preferredCity -> 20f
            filters.sameCityPreferred -> 2f
            else -> 8f
        }

        // Age proximity within filter window (0..15)
        val mid = (filters.ageMin + filters.ageMax) / 2f
        val ageDist = abs(profile.age - (if (persona.age > 0) persona.age.toFloat() else mid))
        score += (15f - ageDist.coerceAtMost(15f)).coerceIn(0f, 15f)

        return score.coerceIn(0f, 100f)
    }

    /**
     * Maps a raw 0–100 affinity score into a featured「精选同频」display range (68–96)
     * while preserving relative ranking / spacing.
     */
    fun featuredMatchScore(raw: Float): Float {
        val t = raw.coerceIn(0f, 100f) / 100f
        return (68f + t * 28f).coerceIn(68f, 96f)
    }

    fun rankRecommendations(
        pool: List<DemoProfile>,
        persona: UserPersona,
        filters: PreferenceFilters,
        excludedIds: Set<String> = emptySet(),
        limit: Int = 5
    ): List<RecommendationCard> {
        return filterProfiles(pool, persona, filters, excludedIds)
            .map { profile ->
                val raw = score(profile, persona, filters)
                val featured = featuredMatchScore(raw)
                RecommendationCard(
                    profile = profile,
                    matchScore = featured,
                    matchReason = buildMatchReason(profile, persona, filters, featured),
                    icebreaker = buildIcebreaker(profile, persona)
                )
            }
            .sortedByDescending { it.matchScore }
            .take(limit)
    }

    fun buildMatchReason(
        profile: DemoProfile,
        persona: UserPersona,
        filters: PreferenceFilters,
        score: Float
    ): String {
        val userInterests = normalizeTokens(persona.interests + persona.tags)
        val peerInterests = normalizeTokens(profile.interests + profile.tags)
        val shared = userInterests.intersect(peerInterests).take(3)
        val preferredCity = filters.city.ifBlank { persona.city }

        val parts = mutableListOf<String>()
        if (shared.isNotEmpty()) {
            parts += "你们都对「${shared.joinToString("、")}」感兴趣"
        } else if (profile.interests.isNotEmpty()) {
            parts += "ta 最近在聊「${profile.interests.take(2).joinToString("、")}」，和你的节奏很搭"
        }
        if (preferredCity.isNotBlank() && profile.city == preferredCity) {
            parts += "同在${profile.city}，见面聊天更方便"
        }
        if (persona.communicationStyle.isNotBlank()) {
            parts += "沟通风格偏「${shorten(persona.communicationStyle, 12)}」，和 ${profile.nickname} 的表达方式接近"
        } else if (profile.communicationStyle.isNotBlank()) {
            parts += "ta 的交流方式：${shorten(profile.communicationStyle, 18)}"
        }
        if (parts.isEmpty()) {
            parts += "综合兴趣与城市偏好，你们的同频指数约 ${score.toInt()}%"
        }
        return parts.take(2).joinToString("；") + "。"
    }

    fun buildIcebreaker(profile: DemoProfile, persona: UserPersona): String {
        val shared = normalizeTokens(persona.interests + persona.tags)
            .intersect(normalizeTokens(profile.interests + profile.tags))
            .firstOrNull()
        return when {
            shared != null -> "最近关于「$shared」有没有什么新发现？想听听你的看法～"
            profile.interests.isNotEmpty() ->
                "看到你也喜欢「${profile.interests.first()}」，最近有在实践吗？"
            profile.city.isNotBlank() ->
                "同在${profile.city}的话，有没有常去的宝藏角落想分享？"
            else -> "嗨，今天过得怎么样？随便聊聊最近在忙什么～"
        }
    }

    /** Extract a rough persona from free-form onboarding answers (local demo NLP). */
    fun extractPersonaFromConversation(
        nickname: String,
        answers: List<String>,
        existing: UserPersona = UserPersona()
    ): UserPersona {
        val blob = answers.joinToString("\n")
        val extractedInterests = extractInterests(blob)
        // Keep prior interests when the local heuristic finds none, so chips / bio / interests stay in sync.
        val interests = extractedInterests.ifEmpty { existing.interests }
        val city = extractCity(blob) ?: existing.city
        val style = extractCommunicationStyle(blob).ifBlank { existing.communicationStyle }
        val lookingFor = extractLookingFor(blob).ifBlank { existing.lookingFor }
        val age = extractAge(blob) ?: existing.age
        val gender = extractGender(blob) ?: existing.gender
        val bio = buildString {
            if (interests.isNotEmpty()) append("最近在关注：${interests.take(4).joinToString("、")}。")
            if (style.isNotBlank()) {
                if (isNotEmpty()) append(' ')
                append("沟通偏好：$style。")
            }
            if (lookingFor.isNotBlank()) {
                if (isNotEmpty()) append(' ')
                append("希望遇见：$lookingFor。")
            }
        }.ifBlank { existing.bio.ifBlank { "一个愿意慢慢认识新朋友的人。" } }

        return existing.copy(
            nickname = nickname.ifBlank { existing.nickname }.ifBlank { "轻遇旅人" },
            age = age,
            gender = gender,
            city = city,
            interests = interests,
            communicationStyle = style.ifBlank { "真诚、轻松、不端着" },
            lookingFor = lookingFor.ifBlank { "聊得来、节奏合拍的朋友" },
            bio = bio,
            tags = (interests + listOfNotNull(
                city.takeIf { it.isNotBlank() },
                style.takeIf { it.isNotBlank() }?.let { shorten(it, 8) }
            )).distinct().take(8),
            onboardingCompleted = true
        )
    }

    fun extractInterests(text: String): List<String> {
        val catalog = listOf(
            "徒步", "摄影", "咖啡", "读书", "电影", "音乐", "吉他", "跑步", "健身",
            "美食", "厨艺", "旅行", "露营", "猫", "狗", "桌游", "游戏", "编程",
            "设计", "写作", "播客", "展览", "博物馆", "骑行", "瑜伽", "滑雪",
            "潜水", "绘画", "手工", "花艺", "茶", "羽毛球", "篮球", "网球",
            "剧本杀", "脱口秀", "话剧", "独立电影", "爵士", "古典音乐", "街舞",
            "滑板", "冲浪", "志愿者", "公益", "园艺", "天文", "科幻", "历史"
        )
        val found = catalog.filter { text.contains(it) }.distinct()
        if (found.isNotEmpty()) return found.take(6)

        // Fallback: pull short noun-ish tokens after keywords
        val patterns = listOf(
            Regex("""喜欢(.{1,8}?)(?:[，。、\s]|$)"""),
            Regex("""最近在(.{1,10}?)(?:[，。、\s]|$)"""),
            Regex("""迷上了(.{1,8}?)(?:[，。、\s]|$)""")
        )
        val extras = patterns.flatMap { p ->
            p.findAll(text).map { it.groupValues[1].trim() }.filter { it.length in 2..8 }
        }
        return extras.distinct().take(5)
    }

    fun extractCity(text: String): String? {
        val cities = listOf(
            "北京", "上海", "广州", "深圳", "杭州", "成都", "重庆", "武汉", "西安",
            "南京", "苏州", "天津", "长沙", "郑州", "青岛", "厦门", "福州", "宁波",
            "无锡", "合肥", "济南", "大连", "沈阳", "昆明", "贵阳", "南宁", "海口",
            "三亚", "兰州", "乌鲁木齐", "呼和浩特", "哈尔滨", "长春", "石家庄", "太原"
        )
        return cities.firstOrNull { text.contains(it) }
    }

    private fun extractAge(text: String): Int? {
        val m = Regex("""(\d{2})\s*岁""").find(text)
        return m?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 16..80 }
    }

    private fun extractGender(text: String): Gender? = when {
        text.contains("女生") || text.contains("女性") || Regex("""\b女\b""").containsMatchIn(text) -> Gender.FEMALE
        text.contains("男生") || text.contains("男性") || Regex("""\b男\b""").containsMatchIn(text) -> Gender.MALE
        else -> null
    }

    private fun extractCommunicationStyle(text: String): String {
        val styles = listOf(
            "慢热" to "慢热、先观察再深入",
            "直球" to "直球、坦诚直接",
            "幽默" to "轻松幽默",
            "深度" to "喜欢深度长聊",
            "文字" to "偏爱文字交流",
            "语音" to "喜欢语音聊天",
            "安静" to "安静陪伴型",
            "外向" to "外向活泼"
        )
        return styles.firstOrNull { text.contains(it.first) }?.second.orEmpty()
    }

    private fun extractLookingFor(text: String): String {
        return when {
            text.contains("饭搭子") || text.contains("干饭") -> "一起探索美食的饭搭子"
            text.contains("运动") || text.contains("健身搭子") -> "能互相督促的运动伙伴"
            text.contains("户外") || text.contains("旅伴") ||
                text.contains("旅行") || text.contains("徒步") -> "一起出发的旅伴/户外搭子"
            text.contains("学习") || text.contains("成长") -> "一起成长的学习伙伴"
            text.contains("轻松") || text.contains("不端着") -> "轻松自然、不端着的朋友"
            text.contains("深度") || text.contains("灵魂") -> "可以深度交流的朋友"
            else -> ""
        }
    }

    private fun textAffinity(a: String, b: String): Float {
        if (a.isBlank() || b.isBlank()) return 0.4f
        val ta = normalizeTokens(tokenize(a))
        val tb = normalizeTokens(tokenize(b))
        if (ta.isEmpty() || tb.isEmpty()) return 0.35f
        val inter = ta.intersect(tb).size.toFloat()
        return (inter / max(1, min(ta.size, tb.size))).coerceIn(0f, 1f)
    }

    private fun tokenize(text: String): List<String> {
        return text.split(Regex("""[\s,，。！？、；：""''（）()\[\]【】/|]+"""))
            .map { it.trim() }
            .filter { it.length >= 2 }
    }

    fun normalizeTokens(tokens: List<String>): Set<String> =
        tokens.map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()

    private fun shorten(s: String, max: Int): String =
        if (s.length <= max) s else s.take(max) + "…"
}
