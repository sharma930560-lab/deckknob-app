package com.deckknob.app.data.remote

import com.deckknob.app.util.DeckKnobLogger
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

data class QuotaTelemetry(
    val reads: Long = 0L,
    val writes: Long = 0L,
    val activeListeners: Int = 0,
    val isQuotaExceeded: Boolean = false,
    val quotaWarningMessage: String? = null
)

/**
 * Tracks session Firestore operation volume and detects Spark quota-exceeded
 * (`RESOURCE_EXHAUSTED`) errors so the UI can degrade gracefully to cached data.
 */
@Singleton
class FirestoreQuotaMonitor @Inject constructor() {

    private val _telemetry = MutableStateFlow(QuotaTelemetry())
    val telemetry: StateFlow<QuotaTelemetry> = _telemetry.asStateFlow()

    fun recordRead(count: Int = 1) {
        if (count <= 0) return
        _telemetry.update { it.copy(reads = it.reads + count) }
    }

    fun recordWrite(count: Int = 1) {
        if (count <= 0) return
        _telemetry.update { it.copy(writes = it.writes + count) }
    }

    fun onListenerAttached() {
        _telemetry.update { it.copy(activeListeners = it.activeListeners + 1) }
    }

    fun onListenerDetached() {
        _telemetry.update { it.copy(activeListeners = (it.activeListeners - 1).coerceAtLeast(0)) }
    }

    fun reportError(error: Throwable?): Boolean {
        if (error == null) return false
        val isQuota = isQuotaExceededError(error)
        if (isQuota) {
            runCatching {
                DeckKnobLogger.w(
                    DeckKnobLogger.Tag.FIRESTORE,
                    "Firestore quota exceeded (RESOURCE_EXHAUSTED); degrading gracefully to cached data"
                )
            }
            _telemetry.update {
                it.copy(
                    isQuotaExceeded = true,
                    quotaWarningMessage = "Server quota limit reached. Showing cached data."
                )
            }
        }
        return isQuota
    }

    fun clearQuotaWarning() {
        _telemetry.update {
            it.copy(isQuotaExceeded = false, quotaWarningMessage = null)
        }
    }

    companion object {
        fun isQuotaExceededError(error: Throwable): Boolean {
            if (error is FirebaseFirestoreException &&
                error.code == FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED
            ) {
                return true
            }
            val msg = error.message.orEmpty()
            return msg.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                msg.contains("quota exceeded", ignoreCase = true)
        }
    }
}
