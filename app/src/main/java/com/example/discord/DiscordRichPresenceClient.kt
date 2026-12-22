package com.example.discord

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.domain.model.DiscordActivityPayload
import com.example.domain.model.DiscordConfig
import com.example.domain.model.DiscordErrorCode

data class DiscordEnvironmentCheck(
    val discordInstalled: Boolean,
    val discordVersionName: String? = null,
    val nativeSdkLoaded: Boolean = false,
    val nativeSdkMessage: String? = null,
)

/**
 * Abstraction over the native Discord Social SDK 1.10+ Android RPC transport.
 * Keeps [DiscordPresenceManager] cleanly unit-testable without mocking JNI statics.
 */
interface DiscordRpcTransport {
    fun inspectEnvironment(): DiscordEnvironmentCheck
    fun initialize(applicationId: Long = DiscordConfiguration.DISCORD_APPLICATION_ID_LONG): DiscordErrorCode
    fun updateRichPresence(activity: DiscordActivityPayload): DiscordErrorCode
    fun clearRichPresence(): DiscordErrorCode
    fun runCallbacks(): DiscordErrorCode
    fun shutdown()
}

/**
 * Production transport backed by [DiscordSocialNativeBridge] (Discord Social SDK 1.10+
 * unauthenticated Android RPC). Never simulates connections or opens desktop IPC sockets.
 */
class DiscordSocialSdkClient(
    private val context: Context,
) : DiscordRpcTransport {

    @Volatile
    private var initializedAppId: Long? = null

    /** The validated Discord Application ID currently bound to the native SDK client. */
    val configuredApplicationId: Long? get() = initializedAppId

    override fun inspectEnvironment(): DiscordEnvironmentCheck {
        val (installed, version) = queryDiscordPackage()
        val nativeLoaded = DiscordSocialNativeBridge.ensureLoaded()
        return DiscordEnvironmentCheck(
            discordInstalled = installed,
            discordVersionName = version,
            nativeSdkLoaded = nativeLoaded,
            nativeSdkMessage = DiscordSocialNativeBridge.lastLoadError,
        )
    }

    override fun initialize(applicationId: Long): DiscordErrorCode {
        if (!DiscordConfig.isValidApplicationId(applicationId.toString())) {
            return DiscordErrorCode.INVALID_APPLICATION_ID
        }
        val env = inspectEnvironment()
        if (!env.discordInstalled) {
            return DiscordErrorCode.DISCORD_NOT_INSTALLED
        }
        if (!env.nativeSdkLoaded) {
            return DiscordErrorCode.NATIVE_LIBRARY_MISSING
        }
        return try {
            val code = DiscordErrorCode.fromNativeCode(
                DiscordSocialNativeBridge.nativeInitialize(applicationId)
            )
            if (code == DiscordErrorCode.OK) {
                initializedAppId = applicationId
            }
            code
        } catch (_: UnsatisfiedLinkError) {
            DiscordErrorCode.NATIVE_LIBRARY_MISSING
        } catch (_: Throwable) {
            DiscordErrorCode.INIT_FAILED
        }
    }

    override fun updateRichPresence(activity: DiscordActivityPayload): DiscordErrorCode {
        if (!DiscordSocialNativeBridge.isLoaded) {
            return DiscordErrorCode.NATIVE_LIBRARY_MISSING
        }
        return try {
            DiscordErrorCode.fromNativeCode(
                DiscordSocialNativeBridge.nativeUpdateRichPresence(
                    activityType = activity.activityType,
                    applicationName = activity.applicationName,
                    details = activity.details,
                    state = activity.state,
                    largeImageKey = activity.largeImageKey,
                    largeImageText = activity.largeImageText,
                    smallImageKey = activity.smallImageKey,
                    smallImageText = activity.smallImageText,
                    startTimestampEpochSec = activity.startTimestampEpochSec ?: 0L,
                    endTimestampEpochSec = activity.endTimestampEpochSec ?: 0L,
                )
            )
        } catch (_: UnsatisfiedLinkError) {
            DiscordErrorCode.NATIVE_LIBRARY_MISSING
        } catch (_: Throwable) {
            DiscordErrorCode.CONNECTION_LOST
        }
    }

    override fun clearRichPresence(): DiscordErrorCode {
        if (!DiscordSocialNativeBridge.isLoaded) {
            return DiscordErrorCode.NATIVE_LIBRARY_MISSING
        }
        return try {
            DiscordErrorCode.fromNativeCode(DiscordSocialNativeBridge.nativeClearRichPresence())
        } catch (_: UnsatisfiedLinkError) {
            DiscordErrorCode.NATIVE_LIBRARY_MISSING
        } catch (_: Throwable) {
            DiscordErrorCode.CONNECTION_LOST
        }
    }

    override fun runCallbacks(): DiscordErrorCode {
        if (!DiscordSocialNativeBridge.isLoaded || initializedAppId == null) {
            return DiscordErrorCode.NATIVE_LIBRARY_MISSING
        }
        return try {
            DiscordErrorCode.fromNativeCode(DiscordSocialNativeBridge.nativeRunCallbacks())
        } catch (_: UnsatisfiedLinkError) {
            DiscordErrorCode.NATIVE_LIBRARY_MISSING
        } catch (_: Throwable) {
            DiscordErrorCode.CONNECTION_LOST
        }
    }

    override fun shutdown() {
        initializedAppId = null
        if (!DiscordSocialNativeBridge.isLoaded) return
        try {
            DiscordSocialNativeBridge.nativeShutdown()
        } catch (_: Throwable) {
            // Safe shutdown
        }
    }

    private fun queryDiscordPackage(): Pair<Boolean, String?> {
        return try {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    DiscordConfig.DISCORD_PACKAGE_NAME,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(DiscordConfig.DISCORD_PACKAGE_NAME, 0)
            }
            true to info.versionName
        } catch (_: PackageManager.NameNotFoundException) {
            false to null
        } catch (_: Throwable) {
            false to null
        }
    }
}
