package com.dipash.app.core.player

import android.content.Context
import android.media.MediaCodecList
import android.os.Handler
import android.os.Looper
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener
import android.media.MediaCrypto

/**
 * Dolby Vision profile 7 (dual-layer, from UHD Blu-ray remuxes) has no decoder on phones, and Media3 has no
 * fallback for it, so such files played sound only. Its base layer is ordinary HEVC with HDR10, which every
 * HDR phone decodes: this renderer treats profile 7 as HEVC, the same way other Android players show these files.
 * The enhancement layer and Dolby Vision metadata are ignored, so the picture is HDR10.
 */
@UnstableApi
class DolbyVisionFallbackRenderer(
    context: Context,
    selector: MediaCodecSelector,
    joiningMs: Long,
    decoderFallback: Boolean,
    handler: Handler?,
    listener: VideoRendererEventListener?,
) : MediaCodecVideoRenderer(context, selector, joiningMs, decoderFallback, handler, listener, MAX_DROPPED_FRAMES) {

    override fun supportsFormat(selector: MediaCodecSelector, format: Format): Int = super.supportsFormat(selector, asBaseLayer(format))

    override fun getDecoderInfos(selector: MediaCodecSelector, format: Format, requiresSecureDecoder: Boolean): List<MediaCodecInfo> =
        super.getDecoderInfos(selector, asBaseLayer(format), requiresSecureDecoder)

    override fun getMediaCodecConfiguration(
        codecInfo: MediaCodecInfo,
        format: Format,
        crypto: MediaCrypto?,
        codecOperatingRate: Float,
    ) = super.getMediaCodecConfiguration(codecInfo, asBaseLayer(format), crypto, codecOperatingRate)

    companion object {
        private const val MAX_DROPPED_FRAMES = 50
        private val PROFILE_7 = Regex("^(dvhe|dvh1)\\.0?7(\\.|$)")

        fun isProfile7(format: Format) = format.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION && format.codecs?.let { PROFILE_7.containsMatchIn(it) } == true

        /** Profile 7 is presented to the decoder as plain HEVC (its HDR10 base layer); anything else is unchanged. */
        fun asBaseLayer(format: Format): Format =
            if (isProfile7(format)) format.buildUpon().setSampleMimeType(MimeTypes.VIDEO_H265).setCodecs(null).build() else format

        /** Whether this device has any Dolby Vision decoder at all (Samsung phones don't). */
        val deviceSupportsDolbyVision: Boolean by lazy {
            runCatching {
                MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.any { info ->
                    !info.isEncoder && info.supportedTypes.any { it.equals(MimeTypes.VIDEO_DOLBY_VISION, ignoreCase = true) }
                }
            }.getOrDefault(false)
        }
    }
}

/**
 * Default renderers, with the video renderer swapped for [DolbyVisionFallbackRenderer]. The bundled FFmpeg
 * audio decoder is used when the phone has no decoder for a sound format (TrueHD, DTS and others), and
 * [preferSoftware] puts software decoders first (Cinema Tools → Decoder), for files a phone's hardware
 * decoder shows wrongly.
 */
@UnstableApi
class DipashRenderersFactory(
    context: Context,
    private val subtitleDelay: SubtitleDelay = SubtitleDelay(),
    preferSoftware: Boolean = false,
    private val sound: SoundSettings? = null,
    private val look: SubtitleLook? = null,
    private val meter: SpeechMeter? = null,
) : DefaultRenderersFactory(context) {
    init {
        setEnableDecoderFallback(true)
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
        setMediaCodecSelector(if (preferSoftware) withoutDolbyAudio(softwareFirst) else withoutDolbyAudio(MediaCodecSelector.DEFAULT))
    }

    companion object {
        private val dolbyAudio = setOf(MimeTypes.AUDIO_AC3, MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC)

        /**
         * Some phones' Dolby decoders (c2.dolby.*) give Dolby Digital and Dolby Digital Plus with the voices
         * nearly silent while music and effects stay loud. When the built-in FFmpeg decoder handles the format,
         * Dolby audio is decoded by it instead, in software, with the standard channel layout. Passthrough to a
         * TV or receiver over HDMI is not affected: that path never uses a decoder.
         */
        fun withoutDolbyAudio(base: MediaCodecSelector) = MediaCodecSelector { mime, secure, tunneling ->
            val infos = base.getDecoderInfos(mime, secure, tunneling)
            if (mime in dolbyAudio && ffmpegHandles(mime)) infos.filterNot { isVendorDolby(it.name) } else infos
        }

        internal fun isVendorDolby(name: String) = name.contains("dolby", ignoreCase = true)

        private fun ffmpegHandles(mime: String) =
            runCatching { FfmpegLibrary.isAvailable() && FfmpegLibrary.supportsFormat(mime) }.getOrDefault(false)

        /** The phone's decoders, software ones first; hardware stays as a fallback. */
        val softwareFirst = MediaCodecSelector { mime, secure, tunneling ->
            MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling).sortedBy { if (it.softwareOnly) 0 else 1 }
        }
    }

    /** Media3's audio output with Dipash's [SoundProcessor] first in the chain (downmix, Dialogue Focus, night mode). */
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): androidx.media3.exoplayer.audio.AudioSink? {
        val b = androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
        sound?.let { b.setAudioProcessors(arrayOf(SoundProcessor(it, meter))) }
        return b.build()
    }

    override fun buildTextRenderers(context: Context, output: TextOutput, outputLooper: Looper, extensionRendererMode: Int, out: ArrayList<Renderer>) {
        val built = ArrayList<Renderer>()
        super.buildTextRenderers(context, look?.let { LookTextOutput(output, it) } ?: output, outputLooper, extensionRendererMode, built)
        built.forEach { out.add(SubtitleDelayRenderer(it, subtitleDelay)) }
    }

    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>,
    ) {
        out.add(DolbyVisionFallbackRenderer(context, mediaCodecSelector, allowedVideoJoiningTimeMs, enableDecoderFallback, eventHandler, eventListener))
    }
}

/** Subtitle offset set from the player menu; read on the playback thread. Positive shows subtitles later. */
class SubtitleDelay { @Volatile var us: Long = 0 }

/**
 * Shifts the clock a subtitle renderer sees, so cues appear earlier or later than the file says.
 * After changing the delay the player seeks to the current position so cues are picked again.
 */
class SubtitleDelayRenderer(renderer: Renderer, private val delay: SubtitleDelay) : ForwardingRenderer(renderer) {
    override fun render(positionUs: Long, elapsedRealtimeUs: Long) = super.render(positionUs - delay.us, elapsedRealtimeUs)
    override fun resetPosition(positionUs: Long) = super.resetPosition(positionUs - delay.us)
}
