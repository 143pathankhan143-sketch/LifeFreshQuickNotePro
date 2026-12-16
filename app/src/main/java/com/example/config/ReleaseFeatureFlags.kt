package com.example.config

/**
 * Compile-time release policy. Gradle is the single source of truth for the
 * flag; this alias keeps every runtime boundary on the same value. No setting,
 * remote config, account, saved key or test override can turn it on.
 */
object ReleaseFeatureFlags {
    const val AI_FEATURES_ENABLED: Boolean = com.example.BuildConfig.AI_FEATURES_ENABLED
    const val AI_DISABLED_MESSAGE: String = "AI features are disabled in this release."
}
