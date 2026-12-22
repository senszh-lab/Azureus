# Discord Social SDK 1.10+ Android Integration Guide

Azureus integrates with the official **Discord Social SDK 1.10+ for Android** using **unauthenticated Android RPC transport** (`discordpp::Client::SetApplicationId`, `UpdateRichPresence`, `ClearRichPresence`, and `RunCallbacks`). No desktop IPC sockets and no fake connections are used.

> **Important:** Discord distributes the Social SDK binaries exclusively through the **Discord Developer Portal** (not Maven Central / Google Maven). Until the binaries listed below are supplied manually, Azureus compiles cleanly and honestly reports **`SDK Binaries Missing`** in **Settings → Discord Rich Presence**.

---

## 1. Official Android SDK Requirements

- **Target SDK Version:** Discord Social SDK **1.10 or newer**
- **Minimum Android Version:** Android 7.0 (API 24+); Azureus targets **API 28+** (`minSdk = 28`)
- **Transport:** Unauthenticated Android RPC directly to the installed `com.discord` Android client (no mandatory OAuth login for Rich Presence)
- **Package Visibility:** Already declared in `app/src/main/AndroidManifest.xml`:
  ```xml
  <queries>
      <package android:name="com.discord" />
  </queries>
  ```
- **NDK / CMake:** Android NDK r26+ (or r27+) and CMake `3.22.1+` with C++17 (`-std=c++17`)
- **Supported ABIs:** `arm64-v8a` (required for modern devices), `armeabi-v7a`, `x86_64` (optional for emulators)

---

## 2. Files That Must Be Supplied Manually

1. Create or open your application in the [Discord Developer Portal](https://discord.com/developers/applications).
2. Enable **Social SDK** for the application and download the **Discord Social SDK 1.10+ C++ package** (Android).
3. Copy the extracted files into the project:
   - `app/src/main/cpp/include/discordpp.h` (plus any companion C headers shipped with the archive, e.g. `cdiscord.h`)
   - `app/src/main/cpp/libs/arm64-v8a/libdiscord_partner_sdk.so`
   - `app/src/main/cpp/libs/armeabi-v7a/libdiscord_partner_sdk.so` (optional)
   - `app/src/main/cpp/libs/x86_64/libdiscord_partner_sdk.so` (optional)
   - If your SDK archive ships a companion Android `.aar` (for optional mobile helpers), place it in `app/libs/` and add `implementation(files("libs/<archive-name>.aar"))` to `app/build.gradle.kts`.

---

## 3. Kotlin / C++ JNI Bridge

Azureus already provides `com.example.discord.DiscordSocialNativeBridge`. Add these two files once the SDK binaries are in place:

### `app/src/main/cpp/CMakeLists.txt`
```cmake
cmake_minimum_required(VERSION 3.22.1)
project("azureus_discord_bridge")

add_library(discord_partner_sdk SHARED IMPORTED)
set_target_properties(discord_partner_sdk PROPERTIES
    IMPORTED_LOCATION ${CMAKE_CURRENT_SOURCE_DIR}/libs/${ANDROID_ABI}/libdiscord_partner_sdk.so
)

add_library(azureus_discord_bridge SHARED
    discord_bridge.cpp
)

target_include_directories(azureus_discord_bridge PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/include
)

target_link_libraries(azureus_discord_bridge
    discord_partner_sdk
    android
    log
)
```

### `app/src/main/cpp/discord_bridge.cpp`
> Note: The current project keeps `namespace = "com.example"` (`applicationId = "com.aistudio.azureus.mzvqkx"`). JNI symbol names match the Kotlin class package (`com.example.discord.DiscordSocialNativeBridge`). If you later rename the Kotlin package to `com.azureus.music`, update the `Java_...` prefixes accordingly.

```cpp
#include <jni.h>
#include <memory>
#include <mutex>
#include <string>
#include <atomic>

#define DISCORDPP_IMPLEMENTATION
#include "discordpp.h"

namespace {
std::mutex g_mutex;
std::shared_ptr<discordpp::Client> g_client;
std::atomic<int> g_last_result{0}; // 0 = OK, matches DiscordErrorCode ordinals

std::string FromJString(JNIEnv* env, jstring value) {
    if (!value) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    std::string out(chars ? chars : "");
    if (chars) env->ReleaseStringUTFChars(value, chars);
    return out;
}
} // namespace

extern "C" {

JNIEXPORT jint JNICALL
Java_com_example_discord_DiscordSocialNativeBridge_nativeInitialize(
    JNIEnv*, jclass, jlong applicationId) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (applicationId <= 0) return 4; // INVALID_APPLICATION_ID
    try {
        g_client = std::make_shared<discordpp::Client>();
        g_client->SetApplicationId(static_cast<uint64_t>(applicationId));
        g_last_result.store(0);
        return 0; // OK
    } catch (...) {
        g_client.reset();
        return 5; // INIT_FAILED
    }
}

JNIEXPORT jint JNICALL
Java_com_example_discord_DiscordSocialNativeBridge_nativeUpdateRichPresence(
    JNIEnv* env, jclass,
    jint activityType,
    jstring applicationName,
    jstring details,
    jstring state,
    jstring largeImageKey,
    jstring largeImageText,
    jstring smallImageKey,
    jstring smallImageText,
    jlong startTimestampEpochSec,
    jlong endTimestampEpochSec) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_client) return 5; // INIT_FAILED

    discordpp::Activity activity{};
    activity.SetType(static_cast<discordpp::ActivityTypes>(activityType));
    activity.SetName(FromJString(env, applicationName));
    activity.SetDetails(FromJString(env, details));
    activity.SetState(FromJString(env, state));
    activity.SetSupportedPlatforms(discordpp::ActivityGamePlatforms::Android);

    discordpp::ActivityAssets assets{};
    assets.SetLargeImage(FromJString(env, largeImageKey));
    assets.SetLargeText(FromJString(env, largeImageText));
    assets.SetSmallImage(FromJString(env, smallImageKey));
    assets.SetSmallText(FromJString(env, smallImageText));
    activity.SetAssets(assets);

    if (startTimestampEpochSec > 0) {
        discordpp::ActivityTimestamps timestamps{};
        timestamps.SetStart(static_cast<uint64_t>(startTimestampEpochSec));
        if (endTimestampEpochSec > startTimestampEpochSec) {
            timestamps.SetEnd(static_cast<uint64_t>(endTimestampEpochSec));
        }
        activity.SetTimestamps(timestamps);
    }

    g_client->UpdateRichPresence(std::move(activity), [](discordpp::ClientResult result) {
        g_last_result.store(result.Successful() ? 0 : 7); // 7 = CONNECTION_LOST
    });
    return g_last_result.load();
}

JNIEXPORT jint JNICALL
Java_com_example_discord_DiscordSocialNativeBridge_nativeClearRichPresence(
    JNIEnv*, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_client) return 0;
    g_client->ClearRichPresence();
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_example_discord_DiscordSocialNativeBridge_nativeRunCallbacks(
    JNIEnv*, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_client) return 5;
    discordpp::RunCallbacks();
    return g_last_result.load();
}

JNIEXPORT void JNICALL
Java_com_example_discord_DiscordSocialNativeBridge_nativeShutdown(
    JNIEnv*, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_client.reset();
}

} // extern "C"
```

### Enable CMake in `app/build.gradle.kts`
```kotlin
android {
    defaultConfig {
        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++17"
                abiFilters += setOf("arm64-v8a", "armeabi-v7a")
            }
        }
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
}
```

---

## 4. Discord Developer Portal Configuration

1. **Application ID:** Pre-configured in `app/src/main/java/com/example/discord/DiscordConfiguration.kt` as `DISCORD_APPLICATION_ID = "1584536939158315060"` (public numeric snowflake ID matching **General Information → Application ID**). This value is passed automatically when initializing the Discord Social SDK and is editable in **Azureus → Settings → Discord Rich Presence → Discord Application ID** (blank or legacy `000000000000000000` placeholder values resolve to the configured default). **No Client Secret or private credentials are stored in the app.**
2. **Rich Presence Art Assets** (**Rich Presence → Art Assets**):
   - Upload `azureus_sapphire_logo` (Azureus Sapphire Blue `#3D8BFF` artwork)
   - Upload `azureus_status_playing` (optional small badge)
   - Upload `azureus_status_paused` (optional small badge)
   - Local album artwork is intentionally **not** uploaded automatically.
3. **Deep Link Redirect URI** (only needed if you later add OAuth account linking):
   - `discord-1584536939158315060:/authorize/callback`

---

## 5. Limitations & Verification Notes

- Azureus uses **ActivityTypes::Listening (2)** by default; if a specific Discord Android build restricts Listening via RPC to first-party partners, update `DiscordActivityPayload.activityType` to `ACTIVITY_TYPE_PLAYING (0)`.
- `UpdateRichPresence` over Android RPC requires the official Discord Android app installed and signed in on the same device.
- **This integration has NOT yet been tested against a live Discord Android client**, because the proprietary Discord Social SDK 1.10+ binaries are not present in this cloud build environment.

---

## 6. Device Test Procedure (After Supplying SDK Binaries)

1. **Discord not installed:** Uninstall/disable `com.discord`. Enable Rich Presence and tap **Test Connection** → verify status reports **Discord Not Installed** and audio playback continues uninterrupted.
2. **Discord installed & signed in:** Install and sign into Discord Android. Enter your real Application ID, enable Rich Presence, tap **Test Connection** → verify status reports **Connected**.
3. **Enabled vs. Disabled:** Toggle Rich Presence off → verify Discord clears the activity immediately. Toggle back on → verify activity returns.
4. **Playing / Pausing / Resuming:** Start a song → verify title, artist, album (if enabled), `Azureus` Sapphire Blue asset, and advancing elapsed time. Pause → verify elapsed timestamp clears and badge shows Paused. Resume → verify timestamp resumes accurately from current position.
5. **Seeking:** Drag the Now Playing seek bar forward/backward → verify Discord elapsed time jumps immediately to the new offset.
6. **Switching tracks & queue changes:** Skip next/previous and reorder queue → verify Discord updates title/artist/album/duration immediately without spamming redundant updates.
7. **Stopping playback:** Clear the queue or let playback reach the end → verify Discord clears the activity automatically.
8. **Background & screen locked:** Start playback, press Home, and lock the screen. Let a track auto-advance to the next song → verify `AzureusPlaybackService` updates Discord Rich Presence cleanly in the background.
