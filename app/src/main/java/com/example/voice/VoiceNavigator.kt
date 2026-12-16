package com.example.voice

import com.example.config.ReleaseFeatureFlags

/**
 * Maps a [VocalDestination] to a NavHost route, or null for a disabled AI
 * destination. AI history lives inside the AI tab when that tab is enabled.
 */
object VoiceNavigator {

    const val ROUTE_DASHBOARD = "dashboard"
    const val ROUTE_LEADS = "leads"
    const val ROUTE_AI = "ai"
    const val ROUTE_REPORTS = "reports"
    const val ROUTE_SETTINGS = "settings"

    fun routeFor(destination: VocalDestination): String? = when (destination) {
        VocalDestination.DASHBOARD -> ROUTE_DASHBOARD
        VocalDestination.LEADS -> ROUTE_LEADS
        VocalDestination.AI_CHAT, VocalDestination.AI_HISTORY ->
            if (ReleaseFeatureFlags.AI_FEATURES_ENABLED) ROUTE_AI else null
        VocalDestination.REPORTS -> ROUTE_REPORTS
        VocalDestination.SETTINGS -> ROUTE_SETTINGS
    }

    /** True when the destination has live lead counts worth announcing. */
    fun announcesCounts(destination: VocalDestination): Boolean =
        destination == VocalDestination.LEADS || destination == VocalDestination.DASHBOARD
}
