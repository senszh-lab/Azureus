package com.example.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.example.domain.model.AudioRouteSummary
import com.example.domain.model.AudioRouteType
import com.example.domain.model.OutputAudioInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Observes Android's AudioManager output routes (wired headphones, USB DAC, Bluetooth headphones,
 * Bluetooth speakers, built-in speaker) and publishes truthful device capability & OS mixer rate
 * information without ever claiming unverified bit-perfect playback.
 */
class AudioOutputMonitor(
    context: Context,
    private val processingPipeline: AudioProcessingPipeline = AudioProcessingPipeline.defaultModular(),
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val _outputInfo = MutableStateFlow(readCurrentOutputInfo())
    val outputInfo: StateFlow<OutputAudioInfo> = _outputInfo.asStateFlow()

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refresh()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refresh()
        }
    }

    private val routeBroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refresh()
        }
    }

    private var registered = false
    private var receiverRegistered = false

    fun start() {
        if (audioManager == null) return
        if (!registered) {
            try {
                audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
                registered = true
            } catch (_: Throwable) {
                // Gracefully keep default info on constrained devices/tests
            }
        }
        if (!receiverRegistered) {
            try {
                val filter = IntentFilter().apply {
                    addAction(AudioManager.ACTION_HEADSET_PLUG)
                    addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    appContext.registerReceiver(routeBroadcastReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    appContext.registerReceiver(routeBroadcastReceiver, filter)
                }
                receiverRegistered = true
            } catch (_: Throwable) {
                // Ignore in restricted environments
            }
        }
        refresh()
    }

    fun stop() {
        if (registered && audioManager != null) {
            try {
                audioManager.unregisterAudioDeviceCallback(callback)
            } catch (_: Throwable) {
                // Ignore
            } finally {
                registered = false
            }
        }
        if (receiverRegistered) {
            try {
                appContext.unregisterReceiver(routeBroadcastReceiver)
            } catch (_: Throwable) {
                // Ignore
            } finally {
                receiverRegistered = false
            }
        }
    }

    fun refresh() {
        _outputInfo.value = readCurrentOutputInfo()
    }

    private fun readCurrentOutputInfo(): OutputAudioInfo {
        val manager = audioManager ?: return OutputAudioInfo(
            processingStatus = processingPipeline.statusLabel,
        )
        val devices = try {
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        } catch (_: Throwable) {
            emptyList()
        }

        val mixerOutputRateHz = readMixerOutputSampleRateHz(manager)
        val activeDevice = selectPrimaryOutputDevice(devices)
            ?: return OutputAudioInfo(
                verifiedOutputSampleRateHz = mixerOutputRateHz,
                processingStatus = processingPipeline.statusLabel,
            )

        val activeRouteType = classifyRouteType(activeDevice.type, activeDevice.productName?.toString())
        val typeLabel = activeRouteType.displayLabel
        val name = activeDevice.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: typeLabel
        val sampleRates = activeDevice.sampleRates?.filter { it > 0 }?.distinct()?.sorted().orEmpty()
        val channels = activeDevice.channelCounts?.filter { it > 0 }?.distinct()?.sorted().orEmpty()
        val supportsFloat = activeDevice.encodings?.contains(AudioFormat.ENCODING_PCM_FLOAT) == true
        val activeChannelLabel = formatChannelConfig(channels)

        val availableRoutes = devices
            .filter { isUserRelevantOutputType(it.type) }
            .distinctBy { "${it.id}_${it.type}" }
            .map { dev ->
                val routeType = classifyRouteType(dev.type, dev.productName?.toString())
                val devName = dev.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: routeType.displayLabel
                AudioRouteSummary(
                    id = "${dev.id}",
                    name = devName,
                    routeType = routeType,
                    typeLabel = formatDetailedType(dev.type, routeType),
                    isActive = dev.id == activeDevice.id,
                )
            }
            .sortedByDescending { it.isActive }

        val note = when (activeRouteType) {
            AudioRouteType.USB_DAC ->
                "USB DAC route detected. Reported output sample rate reflects the Android audio mixer unless exclusive USB audio is active."
            AudioRouteType.BLUETOOTH_HEADPHONES, AudioRouteType.BLUETOOTH_SPEAKER ->
                "Bluetooth output active. Wireless transmission uses Bluetooth codec negotiation and is typically lossy."
            AudioRouteType.WIRED_HEADPHONES ->
                "Wired route active. Android audio mixer may resample source audio to match hardware output rate."
            AudioRouteType.BUILTIN_SPEAKER ->
                "Built-in speaker active. Source sample rate may be resampled by the Android audio mixer."
            AudioRouteType.OTHER ->
                "Android audio mixer may resample output depending on device and route."
        }

        return OutputAudioInfo(
            deviceName = name,
            deviceTypeLabel = formatDetailedType(activeDevice.type, activeRouteType),
            routeType = activeRouteType,
            verifiedOutputSampleRateHz = mixerOutputRateHz,
            activeChannelConfig = activeChannelLabel,
            supportedSampleRatesHz = sampleRates,
            supportedChannelCounts = channels,
            supportsFloatEncoding = supportsFloat,
            processingStatus = processingPipeline.statusLabel,
            availableRoutes = availableRoutes,
            routeNote = note,
        )
    }

    private fun readMixerOutputSampleRateHz(manager: AudioManager): Int? {
        return try {
            val raw = manager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
            raw?.toIntOrNull()?.takeIf { it in 8_000..384_000 }
        } catch (_: Throwable) {
            null
        }
    }

    private fun selectPrimaryOutputDevice(devices: List<AudioDeviceInfo>): AudioDeviceInfo? {
        if (devices.isEmpty()) return null
        val priority = listOf(
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        )
        for (type in priority) {
            devices.firstOrNull { it.type == type }?.let { return it }
        }
        return devices.firstOrNull()
    }

    companion object {
        private val BLUETOOTH_SPEAKER_KEYWORDS = listOf(
            "speaker", "soundbar", "boom", "homepod", "echo", "jbl",
            "soundlink", "marshall", "sonos", "charge", "flip", "xtreme",
            "megaboom", "wonderboom", "partybox", "go 3", "go 4",
        )

        fun classifyRouteType(deviceType: Int, productName: String? = null): AudioRouteType = when (deviceType) {
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> AudioRouteType.USB_DAC

            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> AudioRouteType.WIRED_HEADPHONES

            AudioDeviceInfo.TYPE_BLE_SPEAKER -> AudioRouteType.BLUETOOTH_SPEAKER

            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET -> {
                val lower = productName?.lowercase(Locale.ROOT).orEmpty()
                if (BLUETOOTH_SPEAKER_KEYWORDS.any { lower.contains(it) }) {
                    AudioRouteType.BLUETOOTH_SPEAKER
                } else {
                    AudioRouteType.BLUETOOTH_HEADPHONES
                }
            }

            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> AudioRouteType.BUILTIN_SPEAKER

            else -> AudioRouteType.OTHER
        }

        private fun isUserRelevantOutputType(type: Int): Boolean = type in setOf(
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        )

        private fun formatChannelConfig(channels: List<Int>): String? {
            val maxCh = channels.maxOrNull() ?: return null
            return when (maxCh) {
                1 -> "Mono (1 ch)"
                2 -> "Stereo (2 ch)"
                3 -> "2.1 (3 ch)"
                6 -> "5.1 (6 ch)"
                8 -> "7.1 (8 ch)"
                else -> "$maxCh ch"
            }
        }

        private fun formatDetailedType(deviceType: Int, routeType: AudioRouteType): String = when (deviceType) {
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> "USB DAC"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired Headphones"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headset"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> routeType.displayLabel
            AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth LE Headphones"
            AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth LE Speaker"
            AudioDeviceInfo.TYPE_HDMI -> "HDMI Output"
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Built-in Speaker"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
            else -> routeType.displayLabel
        }
    }
}
