package com.qingyu.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.qingyu.app.domain.model.Gender
import com.qingyu.app.domain.model.LlmConfig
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
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")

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
            onboardingCompleted = p[Keys.ONBOARDING_DONE] ?: false
        )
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
            p[Keys.ONBOARDING_DONE] = persona.onboardingCompleted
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
        }
    }

    suspend fun clearDailyBatch() {
        context.dataStore.edit { p ->
            p.remove(Keys.DAILY_BATCH_DATE)
            p.remove(Keys.DAILY_BATCH_IDS)
        }
    }

    private fun encodeList(list: List<String>): String = list.joinToString("\u0001")
    private fun decodeList(raw: String?): List<String> =
        raw?.split("\u0001")?.filter { it.isNotBlank() }.orEmpty()
}
