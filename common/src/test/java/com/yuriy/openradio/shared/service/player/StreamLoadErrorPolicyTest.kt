package com.yuriy.openradio.shared.service.player

import android.net.Uri
import androidx.media3.common.ParserException
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class StreamLoadErrorPolicyTest {

    @Test
    fun playlistPageIsNotRetried() {
        assertTrue(StreamLoadErrorPolicy.isRetryUseless(UnrecognizedInputFormatException("asx", Uri.EMPTY)))
    }

    @Test
    fun networkAndBrokenStreamErrorsAreStillRetried() {
        assertFalse(StreamLoadErrorPolicy.isRetryUseless(IOException("connection reset")))
        assertFalse(StreamLoadErrorPolicy.isRetryUseless(ParserException.createForMalformedContainer("bad frame", null)))
    }
}
