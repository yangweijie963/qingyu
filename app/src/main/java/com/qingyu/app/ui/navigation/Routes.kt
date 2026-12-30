package com.qingyu.app.ui.navigation

object Routes {
    const val WELCOME = "welcome"
    const val ONBOARDING = "onboarding"
    const val PERSONA_REVIEW = "persona_review"
    const val MAIN = "main"
    const val CHAT = "chat/{matchId}"
    const val EDIT_PERSONA = "edit_persona"
    const val SETTINGS_AI = "settings_ai"
    const val FILTERS = "filters"
    const val ONLINE = "online"
    const val TERMS = "terms"
    const val PRIVACY = "privacy"
    const val ACCOUNT_SECURITY = "account_security"

    fun chat(matchId: String) = "chat/$matchId"
}
