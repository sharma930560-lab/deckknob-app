package com.deckknob.app

import com.deckknob.app.data.model.UserDto
import com.deckknob.app.data.remote.FirestoreQuotaMonitor
import com.deckknob.app.notifications.NotificationType
import com.deckknob.app.notifications.SparkNotificationFallbackManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SparkFallbackAndQuotaTest {

    @Test
    fun quotaMonitor_tracksReadsWritesListenersAndResourceExhausted() {
        val monitor = FirestoreQuotaMonitor()
        monitor.recordRead(5)
        monitor.recordWrite(2)
        monitor.onListenerAttached()
        monitor.onListenerAttached()
        monitor.onListenerDetached()

        val snap1 = monitor.telemetry.value
        assertEquals(5L, snap1.reads)
        assertEquals(2L, snap1.writes)
        assertEquals(1, snap1.activeListeners)
        assertFalse(snap1.isQuotaExceeded)

        val quotaException = RuntimeException("RESOURCE_EXHAUSTED: Quota exceeded")
        assertTrue(monitor.reportError(quotaException))
        assertTrue(FirestoreQuotaMonitor.isQuotaExceededError(RuntimeException("Daily quota exceeded")))
        val snap2 = monitor.telemetry.value
        assertTrue(snap2.isQuotaExceeded)
        assertNotNull(snap2.quotaWarningMessage)

        monitor.clearQuotaWarning()
        assertFalse(monitor.telemetry.value.isQuotaExceeded)
        assertNull(monitor.telemetry.value.quotaWarningMessage)
    }

    @Test
    fun quotaMonitor_ignoresNonQuotaErrors() {
        val monitor = FirestoreQuotaMonitor()
        val normalError = RuntimeException("Transient network timeout")
        assertFalse(monitor.reportError(normalError))
        assertFalse(monitor.telemetry.value.isQuotaExceeded)
    }

    @Test
    fun sparkFallback_respectsUserNotificationPreferences() {
        val allDisabled = UserDto(
            uid = "u1",
            notifyPush = false,
            notifyDMs = true,
            notifyEvents = true,
            notifyActivity = true
        )
        assertFalse(SparkNotificationFallbackManager.isPreferenceEnabledForType(allDisabled, NotificationType.DIRECT_MESSAGE))
        assertFalse(SparkNotificationFallbackManager.isPreferenceEnabledForType(allDisabled, NotificationType.EVENT_UPDATE))

        val dmOnly = UserDto(
            uid = "u2",
            notifyPush = true,
            notifyDMs = true,
            notifyEvents = false,
            notifyActivity = false
        )
        assertTrue(SparkNotificationFallbackManager.isPreferenceEnabledForType(dmOnly, NotificationType.DIRECT_MESSAGE))
        assertTrue(SparkNotificationFallbackManager.isPreferenceEnabledForType(dmOnly, NotificationType.GROUP_MESSAGE))
        assertFalse(SparkNotificationFallbackManager.isPreferenceEnabledForType(dmOnly, NotificationType.EVENT_UPDATE))
        assertFalse(SparkNotificationFallbackManager.isPreferenceEnabledForType(dmOnly, NotificationType.POST_LIKE))
        assertFalse(SparkNotificationFallbackManager.isPreferenceEnabledForType(dmOnly, NotificationType.NEW_FOLLOWER))

        assertTrue(SparkNotificationFallbackManager.isPreferenceEnabledForType(null, NotificationType.DIRECT_MESSAGE))
    }
}
