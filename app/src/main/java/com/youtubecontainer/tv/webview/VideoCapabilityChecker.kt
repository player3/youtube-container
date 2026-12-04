package com.youtubecontainer.tv.webview

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import java.util.Locale

/** Supplies the size/rate checks that Chromium ignores in TV-style MIME queries. */
class VideoCapabilityChecker {
    private val decoders by lazy {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }
    }

    // -1 means the MIME query is outside the scope of this compatibility adapter.
    fun check(contentType: String): Int = runCatching {
        val codec = Regex("""codecs\s*=\s*["']?([^;"']+)""", RegexOption.IGNORE_CASE)
            .find(contentType)?.groupValues?.get(1)?.trim()?.lowercase(Locale.ROOT)
            ?: return -1
        val mime = when {
            codec.startsWith("vp9") || codec.startsWith("vp09") -> "video/x-vnd.on2.vp9"
            codec.startsWith("avc1") || codec.startsWith("avc3") -> "video/avc"
            codec.startsWith("av01") -> "video/av01"
            codec.startsWith("hvc1") || codec.startsWith("hev1") -> "video/hevc"
            else -> return -1
        }
        val parameters = Regex(""";\s*(width|height|framerate|bitrate)\s*=\s*["']?([^;"']+)""", RegexOption.IGNORE_CASE)
            .findAll(contentType).associate {
                it.groupValues[1].lowercase(Locale.ROOT) to it.groupValues[2].trim().toDoubleOrNull()
            }
        if (parameters.isEmpty()) return -1
        if (parameters.values.any { it == null || !it.isFinite() || it <= 0 }) return 0
        val width = parameters["width"] ?: 640.0
        val height = parameters["height"] ?: 360.0
        if (width > Int.MAX_VALUE || height > Int.MAX_VALUE || width % 1.0 != 0.0 || height % 1.0 != 0.0) return 0
        val fps = parameters["framerate"]
        val bitrate = parameters["bitrate"]
        val supported = decoders.any { decoder ->
            runCatching {
                if (decoder.supportedTypes.none { it.equals(mime, ignoreCase = true) }) return@runCatching false
                val capabilities = decoder.getCapabilitiesForType(mime)
                // Chromium has already validated the codec string. Keep HDR/10-bit
                // variants constrained by the Android decoder's advertised profiles.
                if (mime == "video/x-vnd.on2.vp9" && (codec.startsWith("vp09.02") || codec.startsWith("vp9.2")) &&
                    capabilities.profileLevels.none { it.profile == MediaCodecInfo.CodecProfileLevel.VP9Profile2 ||
                        it.profile == MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR ||
                        it.profile == MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR10Plus }) return@runCatching false
                val video = capabilities.videoCapabilities ?: return@runCatching false
                val sizeSupported = if (fps == null) video.isSizeSupported(width.toInt(), height.toInt())
                    else video.areSizeAndRateSupported(width.toInt(), height.toInt(), fps)
                sizeSupported && (bitrate == null || (bitrate <= Int.MAX_VALUE && video.bitrateRange.contains(bitrate.toInt())))
            }.getOrDefault(false)
        }
        if (supported) 1 else 0
    }.getOrDefault(-1)
}
