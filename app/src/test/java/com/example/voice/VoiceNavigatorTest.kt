package com.example.voice

import com.example.config.ReleaseFeatureFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceNavigatorTest {

    @Test
    fun everyEnabledDestinationMapsToARegisteredRoute() {
        val routes = VocalDestination.values().mapNotNull { VoiceNavigator.routeFor(it) }.toSet()
        val expected = if (ReleaseFeatureFlags.AI_FEATURES_ENABLED) {
            setOf("dashboard", "leads", "ai", "reports", "settings")
        } else {
            setOf("dashboard", "leads", "reports", "settings")
        }
        assertEquals(expected, routes)
    }

    @Test
    fun aiHistoryAndChatOnlyResolveWhenAiIsEnabled() {
        if (ReleaseFeatureFlags.AI_FEATURES_ENABLED) {
            assertEquals("ai", VoiceNavigator.routeFor(VocalDestination.AI_HISTORY))
            assertEquals("ai", VoiceNavigator.routeFor(VocalDestination.AI_CHAT))
        } else {
            assertNull(VoiceNavigator.routeFor(VocalDestination.AI_HISTORY))
            assertNull(VoiceNavigator.routeFor(VocalDestination.AI_CHAT))
        }
    }

    @Test
    fun onlyLeadsAndDashboardAnnounceCounts() {
        assertTrue(VoiceNavigator.announcesCounts(VocalDestination.LEADS))
        assertTrue(VoiceNavigator.announcesCounts(VocalDestination.DASHBOARD))
        assertFalse(VoiceNavigator.announcesCounts(VocalDestination.REPORTS))
        assertFalse(VoiceNavigator.announcesCounts(VocalDestination.SETTINGS))
        assertFalse(VoiceNavigator.announcesCounts(VocalDestination.AI_CHAT))
    }
}
