package com.dipash.app.core.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DolbyAudioTest {
    @Test fun vendorDolbyDecodersAreRecognised() {
        assertTrue(DipashRenderersFactory.isVendorDolby("c2.dolby.eac3.decoder.eac3"))
        assertTrue(DipashRenderersFactory.isVendorDolby("OMX.dolby.ac3.decoder"))
        assertFalse(DipashRenderersFactory.isVendorDolby("c2.android.aac.decoder"))
        assertFalse(DipashRenderersFactory.isVendorDolby("c2.qti.avc.decoder"))
    }
}
