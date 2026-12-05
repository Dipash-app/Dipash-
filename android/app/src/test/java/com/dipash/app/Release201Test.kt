package com.dipash.app

import androidx.media3.common.PlaybackException
import com.dipash.app.core.player.PlayerErrors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 2.0.1: a failure while colour is on turns colour off instead of blaming the file. */
@RunWith(RobolectricTestRunner::class)
class Release201Test {
    private fun err(code: Int) = PlaybackException("test", null, code)

    @Test fun decoderAndFrameProcessingErrorsMayBeTheColourPipeline() {
        listOf(
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSOR_INIT_FAILED,
            PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED,
        ).forEach { assertTrue(PlayerErrors.mayBeColourPipeline(err(it))) }
    }

    @Test fun networkAndFileErrorsAreNotTheColourPipeline() {
        listOf(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
        ).forEach { assertFalse(PlayerErrors.mayBeColourPipeline(err(it))) }
    }

    @Test fun withoutColourADecoderErrorStillExplainsItself() {
        assertEquals("This phone can't decode it", PlayerErrors.describe(err(PlaybackException.ERROR_CODE_DECODING_FAILED)).title)
    }
}
