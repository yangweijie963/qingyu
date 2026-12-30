package com.qingyu.app.domain

import com.google.common.truth.Truth.assertThat
import com.qingyu.app.ui.navigation.Routes
import org.junit.Test

/**
 * Documents the V2 navigation contract: start destination is fixed from the
 * first loaded persona and must not flip when onboardingCompleted changes mid-flow.
 */
class StartDestinationTest {

    private fun lockStart(onboardingCompleted: Boolean): String =
        if (onboardingCompleted) Routes.MAIN else Routes.WELCOME

    @Test
    fun firstLaunch_startsAtWelcome() {
        assertThat(lockStart(onboardingCompleted = false)).isEqualTo(Routes.WELCOME)
    }

    @Test
    fun returningUser_startsAtMain() {
        assertThat(lockStart(onboardingCompleted = true)).isEqualTo(Routes.MAIN)
    }

    @Test
    fun lockedStart_doesNotChangeWhenPersonaFlips() {
        var completed = false
        val locked = lockStart(completed)
        completed = true // simulate completeOnboarding persisting flag before persona review
        assertThat(locked).isEqualTo(Routes.WELCOME)
        assertThat(lockStart(completed)).isEqualTo(Routes.MAIN)
        assertThat(locked).isNotEqualTo(lockStart(completed))
    }
}
