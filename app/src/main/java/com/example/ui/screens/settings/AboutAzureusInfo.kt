package com.example.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.ImportExport
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.BuildConfig

/**
 * Central configuration for optional external links displayed on the About Azureus page.
 * Leave any entry null or blank to keep it hidden — never populate with placeholder URLs.
 */
object AboutLinksConfig {
    val OFFICIAL_WEBSITE_URL: String? = null
    val GITHUB_REPOSITORY_URL: String? = null
    val PRIVACY_POLICY_URL: String? = null
    val CONTACT_EMAIL_OR_URL: String? = null
}

data class AboutExternalLink(
    val id: String,
    val label: String,
    val value: String,
    val uri: String,
    val icon: ImageVector,
)

data class AboutFeatureItem(
    val title: String,
    val icon: ImageVector,
    val comingSoon: Boolean = false,
)

data class AboutTechnologyItem(
    val name: String,
    val version: String,
    val role: String,
)

data class ThirdPartyLicenseEntry(
    val libraryName: String,
    val copyrightHolder: String,
    val licenseName: String,
    val summary: String,
)

data class AzureusProjectMetadata(
    val versionName: String,
    val buildNumber: Long,
    val packageName: String,
    val minAndroidLabel: String,
)

internal fun loadAzureusProjectMetadata(context: Context): AzureusProjectMetadata {
    val packageName = context.packageName.ifBlank { BuildConfig.APPLICATION_ID }
    val packageInfo = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                packageName,
                PackageManager.PackageInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(packageName, 0)
        }
    } catch (_: Exception) {
        null
    }

    val versionName = packageInfo?.versionName?.takeIf { it.isNotBlank() }
        ?: BuildConfig.VERSION_NAME
    val buildNumber = packageInfo?.let {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            it.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            it.versionCode.toLong()
        }
    } ?: BuildConfig.VERSION_CODE.toLong()

    val minSdk = try {
        context.applicationInfo.minSdkVersion
    } catch (_: Exception) {
        Build.VERSION_CODES.P
    }

    return AzureusProjectMetadata(
        versionName = versionName,
        buildNumber = buildNumber,
        packageName = packageName,
        minAndroidLabel = formatAndroidVersion(minSdk),
    )
}

internal fun formatAndroidVersion(apiLevel: Int): String {
    val release = when (apiLevel) {
        26 -> "8.0"
        27 -> "8.1"
        28 -> "9.0"
        29 -> "10"
        30 -> "11"
        31 -> "12"
        32 -> "12L"
        33 -> "13"
        34 -> "14"
        35 -> "15"
        36 -> "16"
        else -> null
    }
    return if (release != null) {
        "Android $release (API $apiLevel)"
    } else {
        "API $apiLevel"
    }
}

internal fun configuredAboutLinks(): List<AboutExternalLink> {
    val entries = mutableListOf<AboutExternalLink>()
    AboutLinksConfig.OFFICIAL_WEBSITE_URL?.takeIf { isValidExternalUri(it) }?.let { url ->
        entries += AboutExternalLink(
            id = "website",
            label = "Official Website",
            value = formatDisplayUri(url),
            uri = url.trim(),
            icon = Icons.Outlined.Language,
        )
    }
    AboutLinksConfig.GITHUB_REPOSITORY_URL?.takeIf { isValidExternalUri(it) }?.let { url ->
        entries += AboutExternalLink(
            id = "github",
            label = "GitHub Repository",
            value = formatDisplayUri(url),
            uri = url.trim(),
            icon = Icons.Outlined.CloudQueue,
        )
    }
    AboutLinksConfig.PRIVACY_POLICY_URL?.takeIf { isValidExternalUri(it) }?.let { url ->
        entries += AboutExternalLink(
            id = "privacy",
            label = "Privacy Policy",
            value = formatDisplayUri(url),
            uri = url.trim(),
            icon = Icons.Outlined.PrivacyTip,
        )
    }
    AboutLinksConfig.CONTACT_EMAIL_OR_URL?.takeIf { it.isNotBlank() }?.let { raw ->
        val trimmed = raw.trim()
        val uri = if (trimmed.contains("@") && !trimmed.startsWith("mailto:", ignoreCase = true) && !trimmed.contains("://")) {
            "mailto:$trimmed"
        } else {
            trimmed
        }
        if (isValidExternalUri(uri)) {
            entries += AboutExternalLink(
                id = "contact",
                label = "Contact",
                value = trimmed.removePrefix("mailto:"),
                uri = uri,
                icon = Icons.Outlined.Email,
            )
        }
    }
    return entries
}

internal fun isValidExternalUri(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return false
    val scheme = Uri.parse(trimmed).scheme?.lowercase() ?: return false
    return scheme == "https" || scheme == "http" || scheme == "mailto"
}

private fun formatDisplayUri(raw: String): String =
    raw.trim()
        .removePrefix("https://")
        .removePrefix("http://")
        .removeSuffix("/")

internal fun openExternalUri(context: Context, rawUri: String): Boolean {
    if (!isValidExternalUri(rawUri)) return false
    return try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUri.trim())).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }
}

internal val AZUREUS_CORE_FEATURES: List<AboutFeatureItem> = listOf(
    AboutFeatureItem("High-Quality Audio Playback", Icons.Outlined.GraphicEq),
    AboutFeatureItem("Local Music Library", Icons.Outlined.LibraryMusic),
    AboutFeatureItem("Advanced 10-Band Equalizer", Icons.Outlined.Equalizer),
    AboutFeatureItem("Parametric Equalizer", Icons.Outlined.Tune),
    AboutFeatureItem("Custom EQ Presets", Icons.Outlined.Bookmarks),
    AboutFeatureItem("EQ Import & Export", Icons.Outlined.ImportExport),
    AboutFeatureItem("Background Playback", Icons.Outlined.Headphones),
    AboutFeatureItem("Discord Rich Presence", Icons.Outlined.SportsEsports),
    AboutFeatureItem("Music Repository Integration", Icons.Outlined.CloudQueue, comingSoon = true),
)

internal val AZUREUS_TECHNOLOGIES: List<AboutTechnologyItem> = listOf(
    AboutTechnologyItem("Kotlin", "2.4.21", "Language"),
    AboutTechnologyItem("Jetpack Compose", "BOM 2026.06.01", "Declarative UI"),
    AboutTechnologyItem("Material 3 & Icons", "Compose BOM", "Design System"),
    AboutTechnologyItem("AndroidX Media3", "1.9.1", "ExoPlayer & MediaSession"),
    AboutTechnologyItem("Room Database", "2.7.0", "Local Library Index"),
    AboutTechnologyItem("Jetpack DataStore", "1.1.7", "Preferences Storage"),
    AboutTechnologyItem("Kotlin Coroutines", "1.10.2", "Asynchronous Execution"),
    AboutTechnologyItem("Coil", "2.7.0", "Artwork Loading & Cache"),
    AboutTechnologyItem("AndroidX Core & Lifecycle", "1.18.0 / 2.8.7", "Platform Integration"),
    AboutTechnologyItem("Discord Social SDK Bridge", "1.10+ (Optional)", "Native Android RPC Interface"),
)

internal val AZUREUS_THIRD_PARTY_LICENSES: List<ThirdPartyLicenseEntry> = listOf(
    ThirdPartyLicenseEntry(
        libraryName = "Kotlin & Kotlinx Coroutines",
        copyrightHolder = "JetBrains s.r.o. and contributors",
        licenseName = "Apache License 2.0",
        summary = "Licensed under the Apache License, Version 2.0. You may obtain a copy at https://www.apache.org/licenses/LICENSE-2.0.",
    ),
    ThirdPartyLicenseEntry(
        libraryName = "Jetpack Compose, Material 3 & Material Icons",
        copyrightHolder = "The Android Open Source Project",
        licenseName = "Apache License 2.0",
        summary = "Licensed under the Apache License, Version 2.0. Provided on an \"AS IS\" basis without warranties or conditions of any kind.",
    ),
    ThirdPartyLicenseEntry(
        libraryName = "AndroidX Media3 (ExoPlayer, Session, Extractor)",
        copyrightHolder = "The Android Open Source Project",
        licenseName = "Apache License 2.0",
        summary = "Media playback, container extraction, and MediaSession infrastructure licensed under the Apache License, Version 2.0.",
    ),
    ThirdPartyLicenseEntry(
        libraryName = "AndroidX Room, DataStore, Core & Lifecycle",
        copyrightHolder = "The Android Open Source Project",
        licenseName = "Apache License 2.0",
        summary = "Local persistence, lifecycle awareness, and Android platform support libraries licensed under the Apache License, Version 2.0.",
    ),
    ThirdPartyLicenseEntry(
        libraryName = "Coil",
        copyrightHolder = "Coil Contributors",
        licenseName = "Apache License 2.0",
        summary = "Coroutine-backed image loading library for Android licensed under the Apache License, Version 2.0.",
    ),
    ThirdPartyLicenseEntry(
        libraryName = "Discord Social SDK (Optional External Binaries)",
        copyrightHolder = "Discord Inc.",
        licenseName = "Proprietary / Discord Developer Terms",
        summary = "Azureus includes only an open Kotlin interface bridge. Proprietary Discord Social SDK binaries are not bundled and, when supplied separately, are governed by Discord's developer license terms.",
    ),
)

internal const val APACHE_2_SHORT_TEXT =
    "Licensed under the Apache License, Version 2.0 (the \"License\"); you may not use these components except in compliance with the License. " +
        "Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on an \"AS IS\" BASIS, " +
        "WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied."
