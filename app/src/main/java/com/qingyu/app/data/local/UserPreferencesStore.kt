package com.qingyu.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.qingyu.app.domain.model.AppMode
import com.qingyu.app.domain.model.Gender
import com.qingyu.app.domain.model.LlmConfig
import com.qingyu.app.domain.model.OnlineSettings
import com.qingyu.app.domain.model.PreferenceFilters
import com.qingyu.app.domain.model.UserPersona
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("qingyu_prefs")

class UserPreferencesStore(private val context: Context) {

    private object Keys {
        val NICKNAME = stringPreferencesKey("nickname")
        val AGE = intPreferencesKey("age")
        val GENDER = stringPreferencesKey("gender")
        val CITY = stringPreferencesKey("city")
        val INTERESTS = stringPreferencesKey("interests")
        val STYLE = stringPreferencesKey("communication_style")
        val LOOKING_FOR = stringPreferencesKey("looking_for")
        val BIO = stringPreferencesKey("bio")
        val TAGS = stringPreferencesKey("tags")
        val AVATAR_URL = stringPreferencesKey("avatar_url")
        val PHOTOS = stringPreferencesKey("photos")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val CONSENT_ACCEPTED = booleanPreferencesKey("consent_accepted")

        val FILTER_CITY = stringPreferencesKey("filter_city")
        val SAME_CITY = booleanPreferencesKey("same_city")
        val AGE_MIN = intPreferencesKey("age_min")
        val AGE_MAX = intPreferencesKey("age_max")
        val GENDER_PREF = stringPreferencesKey("gender_pref")

        val LLM_BASE = stringPreferencesKey("llm_base")
        val LLM_KEY = stringPreferencesKey("llm_key")
        val LLM_MODEL = stringPreferencesKey("llm_model")

        val DAILY_BATCH_DATE = stringPreferencesKey("daily_batch_date")
        val DAILY_BATCH_IDS = stringPreferencesKey("daily_batch_ids")
        val DAILY_SHOWN_DATE = stringPreferencesKey("daily_shown_date")
        val DAILY_SHOWN_IDS = stringPreferencesKey("daily_shown_ids")
        val DAILY_EXHAUSTED = booleanPreferencesKey("daily_exhausted")

        val APP_MODE = stringPreferencesKey("app_mode")
        val BACKEND_URL = stringPreferencesKey("backend_url")
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val USER_ID = stringPreferencesKey("user_id")
        val USERNAME = stringPreferencesKey("auth_username")
    }

    val personaFlow: Flow<UserPersona> = context.dataStore.data.map { p ->
        UserPersona(
            nickname = p[Keys.NICKNAME].orEmpty(),
            age = p[Keys.AGE] ?: 25,
            gender = Gender.fromLabel(p[Keys.GENDER] ?: Gender.OTHER.name),
            city = p[Keys.CITY].orEmpty(),
            interests = decodeList(p[Keys.INTERESTS]),
            communicationStyle = p[Keys.STYLE].orEmpty(),
            lookingFor = p[Keys.LOOKING_FOR].orEmpty(),
            bio = p[Keys.BIO].orEmpty(),
            tags = decodeList(p[Keys.TAGS]),
            avatarUrl = p[Keys.AVATAR_URL]?.takeIf { it.isNotBlank() },
            photos = decodeList(p[Keys.PHOTOS]),
            onboardingCompleted = p[Keys.ONBOARDING_DONE] ?: false
        )
    }

    val notificationsEnabledFlow: Flow<Boolean> = context.dataStore.data.map { p ->
        p[Keys.NOTIFICATIONS_ENABLED] ?: true
    }

    val consentAcceptedFlow: Flow<Boolean> = context.dataStore.data.map { p ->
        p[Keys.CONSENT_ACCEPTED] ?: false
    }

    val filtersFlow: Flow<PreferenceFilters> = context.dataStore.data.map { p ->
        PreferenceFilters(
            city = p[Keys.FILTER_CITY].orEmpty(),
            sameCityPreferred = p[Keys.SAME_CITY] ?: true,
            ageMin = p[Keys.AGE_MIN] ?: 18,
            ageMax = p[Keys.AGE_MAX] ?: 45,
            genderPreference = Gender.fromLabel(p[Keys.GENDER_PREF] ?: Gender.ANY.name)
        )
    }

    val llmConfigFlow: Flow<LlmConfig> = context.dataStore.data.map { p ->
        LlmConfig(
            baseUrl = p[Keys.LLM_BASE].orEmpty(),
            apiKey = p[Keys.LLM_KEY].orEmpty(),
            model = p[Keys.LLM_MODEL] ?: "gpt-4o-mini"
        )
    }

    val dailyBatchFlow: Flow<Pair<String, List<String>>> = context.dataStore.data.map { p ->
        (p[Keys.DAILY_BATCH_DATE].orEmpty()) to decodeList(p[Keys.DAILY_BATCH_IDS])
    }

    /** All candidate ids already presented to the user today (across refreshes). */
    val dailyShownFlow: Flow<Triple<String, List<String>, Boolean>> = context.dataStore.data.map { p ->
        Triple(
            p[Keys.DAILY_SHOWN_DATE].orEmpty(),
            decodeList(p[Keys.DAILY_SHOWN_IDS]),
            p[Keys.DAILY_EXHAUSTED] ?: false
        )
    }

    val onlineSettingsFlow: Flow<OnlineSettings> = context.dataStore.data.map { p ->
        OnlineSettings(
            mode = runCatching { AppMode.valueOf(p[Keys.APP_MODE] ?: AppMode.LOCAL.name) }
                .getOrDefault(AppMode.LOCAL),
            backendBaseUrl = p[Keys.BACKEND_URL] ?: "http://10.0.2.2:8000",
            accessToken = p[Keys.ACCESS_TOKEN].orEmpty(),
            userId = p[Keys.USER_ID].orEmpty(),
            username = p[Keys.USERNAME].orEmpty()
        )
    }

    suspend fun savePersona(persona: UserPersona) {
        context.dataStore.edit { p ->
            p[Keys.NICKNAME] = persona.nickname
            p[Keys.AGE] = persona.age
            p[Keys.GENDER] = persona.gender.name
            p[Keys.CITY] = persona.city
            p[Keys.INTERESTS] = encodeList(persona.interests)
            p[Keys.STYLE] = persona.communicationStyle
            p[Keys.LOOKING_FOR] = persona.lookingFor
            p[Keys.BIO] = persona.bio
            p[Keys.TAGS] = encodeList(persona.tags)
            val avatar = persona.avatarUrl?.trim().orEmpty()
            if (avatar.isBlank()) p.remove(Keys.AVATAR_URL) else p[Keys.AVATAR_URL] = avatar
            p[Keys.PHOTOS] = encodeList(persona.photos)
            p[Keys.ONBOARDING_DONE] = persona.onboardingCompleted
        }
    }

    suspend fun saveNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { p ->
            p[Keys.NOTIFICATIONS_ENABLED] = enabled
        }
    }

    suspend fun saveConsentAccepted(accepted: Boolean) {
        context.dataStore.edit { p ->
            p[Keys.CONSENT_ACCEPTED] = accepted
        }
    }

    suspend fun saveFilters(filters: PreferenceFilters) {
        context.dataStore.edit { p ->
            p[Keys.FILTER_CITY] = filters.city
            p[Keys.SAME_CITY] = filters.sameCityPreferred
            p[Keys.AGE_MIN] = filters.ageMin
            p[Keys.AGE_MAX] = filters.ageMax
            p[Keys.GENDER_PREF] = filters.genderPreference.name
        }
    }

    suspend fun saveLlmConfig(config: LlmConfig) {
        context.dataStore.edit { p ->
            p[Keys.LLM_BASE] = config.baseUrl
            p[Keys.LLM_KEY] = config.apiKey
            p[Keys.LLM_MODEL] = config.model
        }
    }

    suspend fun saveDailyBatch(date: String, ids: List<String>) {
        context.dataStore.edit { p ->
            p[Keys.DAILY_BATCH_DATE] = date
            p[Keys.DAILY_BATCH_IDS] = encodeList(ids)
            p[Keys.DAILY_EXHAUSTED] = false
        }
    }

    suspend fun clearDailyBatch() {
        context.dataStore.edit { p ->
            p.remove(Keys.DAILY_BATCH_DATE)
            p.remove(Keys.DAILY_BATCH_IDS)
            p[Keys.DAILY_EXHAUSTED] = false
        }
    }

    suspend fun markDailyExhausted(exhausted: Boolean) {
        context.dataStore.edit { p ->
            p[Keys.DAILY_EXHAUSTED] = exhausted
        }
    }

    suspend fun appendDailyShown(date: String, ids: List<String>) {
        context.dataStore.edit { p ->
            val currentDate = p[Keys.DAILY_SHOWN_DATE].orEmpty()
            val existing = if (currentDate == date) decodeList(p[Keys.DAILY_SHOWN_IDS]) else emptyList()
            p[Keys.DAILY_SHOWN_DATE] = date
            p[Keys.DAILY_SHOWN_IDS] = encodeList((existing + ids).distinct())
        }
    }

    suspend fun clearDailyShown() {
        context.dataStore.edit { p ->
            p.remove(Keys.DAILY_SHOWN_DATE)
            p.remove(Keys.DAILY_SHOWN_IDS)
            p[Keys.DAILY_EXHAUSTED] = false
        }
    }

    suspend fun saveOnlineSettings(settings: OnlineSettings) {
        context.dataStore.edit { p ->
            p[Keys.APP_MODE] = settings.mode.name
            p[Keys.BACKEND_URL] = settings.backendBaseUrl
            p[Keys.ACCESS_TOKEN] = settings.accessToken
            p[Keys.USER_ID] = settings.userId
            p[Keys.USERNAME] = settings.username
        }
    }

    suspend fun clearAuthSession() {
        context.dataStore.edit { p ->
            p.remove(Keys.ACCESS_TOKEN)
            p.remove(Keys.USER_ID)
            p.remove(Keys.USERNAME)
        }
    }

    suspend fun clearPersona() {
        context.dataStore.edit { p ->
            p.remove(Keys.NICKNAME)
            p.remove(Keys.AGE)
            p.remove(Keys.GENDER)
            p.remove(Keys.CITY)
            p.remove(Keys.INTERESTS)
            p.remove(Keys.STYLE)
            p.remove(Keys.LOOKING_FOR)
            p.remove(Keys.BIO)
            p.remove(Keys.TAGS)
            p.remove(Keys.AVATAR_URL)
            p.remove(Keys.PHOTOS)
            p.remove(Keys.ONBOARDING_DONE)
        }
    }

    /** Wipe local account data after logout / account deletion. Keeps device settings. */
    suspend fun clearAllLocalData() {
        context.dataStore.edit { p ->
            p.remove(Keys.NICKNAME)
            p.remove(Keys.AGE)
            p.remove(Keys.GENDER)
            p.remove(Keys.CITY)
            p.remove(Keys.INTERESTS)
            p.remove(Keys.STYLE)
            p.remove(Keys.LOOKING_FOR)
            p.remove(Keys.BIO)
            p.remove(Keys.TAGS)
            p.remove(Keys.AVATAR_URL)
            p.remove(Keys.PHOTOS)
            p.remove(Keys.ONBOARDING_DONE)
            p.remove(Keys.FILTER_CITY)
            p.remove(Keys.SAME_CITY)
            p.remove(Keys.AGE_MIN)
            p.remove(Keys.AGE_MAX)
            p.remove(Keys.GENDER_PREF)
            p.remove(Keys.DAILY_BATCH_DATE)
            p.remove(Keys.DAILY_BATCH_IDS)
            p.remove(Keys.DAILY_SHOWN_DATE)
            p.remove(Keys.DAILY_SHOWN_IDS)
            p.remove(Keys.DAILY_EXHAUSTED)
            p.remove(Keys.ACCESS_TOKEN)
            p.remove(Keys.USER_ID)
            p.remove(Keys.USERNAME)
            p.remove(Keys.CONSENT_ACCEPTED)
        }
    }

    private fun encodeList(list: List<String>): String = list.joinToString("\u0001")
    private fun decodeList(raw: String?): List<String> =
        raw?.split("\u0001")?.filter { it.isNotBlank() }.orEmpty()
}
