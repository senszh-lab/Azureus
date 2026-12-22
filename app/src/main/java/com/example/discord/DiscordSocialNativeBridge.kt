package com.example.discord

/**
 * Kotlin JNI bridge to the official Discord Social SDK 1.10+ C++ Android library
 * (`libdiscord_partner_sdk.so`) wrapped by Azureus's thin JNI shim
 * (`libazureus_discord_bridge.so`).
 *
 * Neither binary is bundled automatically because Discord distributes the Social SDK
 * exclusively through the Discord Developer Portal. When the developer places the SDK
 * binaries and enables the CMake block documented in `docs/DISCORD_SOCIAL_SDK_SETUP.md`,
 * [ensureLoaded] loads them and routes Rich Presence updates directly through Android's
 * unauthenticated RPC transport.
 *
 * Never uses desktop IPC sockets and never fakes a connected state.
 */
object DiscordSocialNativeBridge {

    const val PARTNER_SDK_LIB = "discord_partner_sdk"
    const val BRIDGE_LIB = "azureus_discord_bridge"

    @Volatile
    private var attemptedLoad = false

    @Volatile
    private var loaded = false

    @Volatile
    private var loadError: String? = null

    val isLoaded: Boolean get() = loaded
    val lastLoadError: String? get() = loadError

    @Synchronized
    fun ensureLoaded(): Boolean {
        if (attemptedLoad) return loaded
        attemptedLoad = true
        return try {
            System.loadLibrary(PARTNER_SDK_LIB)
            System.loadLibrary(BRIDGE_LIB)
            loaded = true
            loadError = null
            true
        } catch (err: UnsatisfiedLinkError) {
            loaded = false
            loadError = "Missing Discord Social SDK native library (${err.message ?: PARTNER_SDK_LIB})."
            false
        } catch (err: SecurityException) {
            loaded = false
            loadError = "Unable to load Discord native library: ${err.message ?: "security restriction"}."
            false
        }
    }

    /**
     * Initializes `discordpp::Client`, configures `SetApplicationId(applicationId)`,
     * and probes Android RPC availability without requiring full OAuth account linking.
     *
     * Return codes match [com.example.domain.model.DiscordErrorCode] ordinals.
     */
    @JvmStatic
    external fun nativeInitialize(applicationId: Long): Int

    /**
     * Calls `discordpp::Client::UpdateRichPresence` with a `discordpp::Activity`
     * targeting `discordpp::ActivityGamePlatforms::Android`.
     */
    @JvmStatic
    external fun nativeUpdateRichPresence(
        activityType: Int,
        applicationName: String,
        details: String,
        state: String,
        largeImageKey: String,
        largeImageText: String,
        smallImageKey: String,
        smallImageText: String,
        startTimestampEpochSec: Long,
        endTimestampEpochSec: Long,
    ): Int

    /** Calls `discordpp::Client::ClearRichPresence`. */
    @JvmStatic
    external fun nativeClearRichPresence(): Int

    /** Pumps `discordpp::RunCallbacks()` to process async RPC completions. */
    @JvmStatic
    external fun nativeRunCallbacks(): Int

    /** Shuts down and releases the native `discordpp::Client` instance. */
    @JvmStatic
    external fun nativeShutdown()
}
