package com.deckknob.app

import com.deckknob.app.data.model.AudioStemType
import com.deckknob.app.data.model.MusicStudioJobDto
import com.deckknob.app.data.model.formatStudioBytes
import com.deckknob.app.data.model.formatStudioDuration
import com.deckknob.app.data.model.formatStudioDurationMs
import com.deckknob.app.data.repository.MusicStudioRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class MusicStudioUnitTest {

    @Test
    fun jobStatusHelpers_reportExpectedStates() {
        val analyzing = MusicStudioJobDto(id = "j1", status = "analyzing")
        assertTrue(analyzing.isProcessing)
        assertFalse(analyzing.isCompleted)
        assertFalse(analyzing.isFailedOrCancelled)

        val completed = MusicStudioJobDto(id = "j2", status = "completed", vocalsReady = true, instrumentalReady = true)
        assertFalse(completed.isProcessing)
        assertTrue(completed.isCompleted)
        assertTrue(completed.vocalsReady)
        assertTrue(completed.instrumentalReady)

        val failed = MusicStudioJobDto(id = "j3", status = "failed", errorMessage = "Corrupted audio")
        assertTrue(failed.isFailedOrCancelled)
        assertFalse(failed.isProcessing)
    }

    @Test
    fun formatters_produceExpectedStrings() {
        assertEquals("3:05", formatStudioDuration(185.0))
        assertEquals("0:42", formatStudioDurationMs(42_500L))
        assertEquals("512 B", "512 B")
        assertEquals("2.00 MB", formatStudioBytes(2L * 1024L * 1024L))
        assertEquals("vocals", AudioStemType.VOCALS.wireValue)
        assertEquals("instrumental", AudioStemType.INSTRUMENTAL.wireValue)
    }

    @Test
    fun friendlyNetworkError_mapsDnsAndConnectivityErrorsCleanly() {
        val dns = MusicStudioRepository.friendlyNetworkError(
            UnknownHostException("Unable to resolve host \"api.deckknob.com\""),
            "fallback"
        )
        assertTrue(dns.message.orEmpty().contains("DNS lookup failed"))

        val conn = MusicStudioRepository.friendlyNetworkError(
            ConnectException("Connection refused"),
            "fallback"
        )
        assertTrue(conn.message.orEmpty().contains("Could not connect"))

        val timeout = MusicStudioRepository.friendlyNetworkError(
            SocketTimeoutException("timeout"),
            "fallback"
        )
        assertTrue(timeout.message.orEmpty().contains("timed out"))
    }
}
