package com.qingyu.app.data.ai

import com.qingyu.app.domain.matching.PreferenceMatcher
import com.qingyu.app.domain.model.DemoProfile
import com.qingyu.app.domain.model.OnboardingTurn
import com.qingyu.app.domain.model.UserPersona

/**
 * Offline conversational profiling + chat replies for demo mode.
 */
object LocalAiEngine {

    private val onboardingQuestions = listOf(
        "你好呀～我是轻遇的小助手。最近你在忙什么、迷上了什么？随便聊聊就好。",
        "和人聊天时，你更喜欢慢热深入，还是轻松幽默、直球坦诚？",
        "你更想遇见什么样的朋友呢？比如饭搭子、运动伙伴，或是可以深度交流的人。",
        "你现在主要在哪个城市活动？有同城优先的想法吗？",
        "还有什么想补充的吗？比如年龄、称呼习惯，或你特别在意的节奏～说完我帮你整理成「同频名片」。"
    )

    fun onboardingAssistantMessage(turnIndex: Int): String {
        return onboardingQuestions.getOrElse(turnIndex) { onboardingQuestions.last() }
    }

    fun onboardingTotalTurns(): Int = onboardingQuestions.size

    fun buildPersonaFromTurns(
        nickname: String,
        turns: List<OnboardingTurn>,
        existing: UserPersona = UserPersona()
    ): UserPersona {
        val answers = turns.filter { it.role == "user" }.map { it.content }
        return PreferenceMatcher.extractPersonaFromConversation(nickname, answers, existing)
    }

    fun chatReply(
        peer: DemoProfile,
        icebreaker: String,
        history: List<Pair<Boolean, String>>,
        lastUserMessage: String
    ): String {
        val lower = lastUserMessage
        val interestHit = peer.interests.firstOrNull { lower.contains(it) }
        return when {
            history.count { it.first } <= 1 && lower.contains(icebreaker.take(6)) ->
                "哈哈刚好想从这个话题开始～我对「${peer.interests.firstOrNull() ?: "这些"}」也挺有感觉的，你是怎么入坑的？"
            interestHit != null ->
                "说到「$interestHit」，我最近也在琢磨这个。${peer.bio} 你那边有什么推荐吗？"
            lower.contains("在吗") || lower.contains("你好") || lower.contains("嗨") ->
                "在的在的～刚看到你的消息。今天过得怎么样？"
            lower.contains("?") || lower.contains("？") ->
                "好问题。以我的节奏来讲，${shortReply(peer)} 你呢，你怎么看？"
            lower.length < 6 ->
                "收到～多跟我说说也没关系，我不着急。"
            else -> listOf(
                "听起来很有意思。我对「${peer.interests.getOrNull(1) ?: peer.interests.firstOrNull() ?: "这些"}」也有共鸣。",
                "嗯嗯，我觉得我们聊天的感觉挺自然的。你平时周末一般怎么安排？",
                "谢谢分享～${peer.city}这边最近也挺适合出去走走的，有空可以继续聊。",
                "这句话戳到我了。我比较${peer.communicationStyle}，希望没有聊太快～"
            ).random()
        }
    }

    private fun shortReply(peer: DemoProfile): String =
        "我会更偏向${peer.communicationStyle}，也喜欢和同频的人慢慢熟悉"
}
