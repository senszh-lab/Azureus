package com.example.discord

/**
 * Centralized public configuration for Azureus's Discord Social SDK 1.10+ integration.
 *
 * Only the public Discord Application ID and Rich Presence asset keys belong here.
 * Do NOT add or expose a Discord Client Secret or private API token in client code.
 */
object DiscordConfiguration {
    /** Official Discord Application ID for Azureus (public snowflake identifier). */
    const val DISCORD_APPLICATION_ID: String = "1584536939158315060"

    /** Pre-parsed unsigned 64-bit value passed to `discordpp::Client::SetApplicationId`. */
    const val DISCORD_APPLICATION_ID_LONG: Long = 1584536939158315060L

    /** Sentinel value reserved for detecting legacy unconfigured persisted preferences. */
    const val UNCONFIGURED_PLACEHOLDER: String = "000000000000000000"

    /** Target Discord Social SDK version supporting unauthenticated Android RPC. */
    const val TARGET_SDK_VERSION: String = "1.10+"

    /** Official Discord Android client package name checked via PackageManager. */
    const val DISCORD_PACKAGE_NAME: String = "com.discord"

    /** Application display name shown on Discord Rich Presence. */
    const val APPLICATION_NAME: String = "Azureus"

    /** Rich Presence art asset keys configured in the Discord Developer Portal. */
    const val LARGE_IMAGE_KEY: String = "azureus_sapphire_logo"
    const val LARGE_IMAGE_TEXT: String = "Azureus — Beyond the Sound."
    const val PLAYING_SMALL_IMAGE_KEY: String = "azureus_status_playing"
    const val PAUSED_SMALL_IMAGE_KEY: String = "azureus_status_paused"

    /** Deep link redirect URI format for optional future OAuth flows. */
    const val OAUTH_REDIRECT_URI: String = "discord-$DISCORD_APPLICATION_ID:/authorize/callback"
}
