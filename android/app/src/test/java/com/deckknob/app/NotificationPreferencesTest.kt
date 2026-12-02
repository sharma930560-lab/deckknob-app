package com.deckknob.app

import com.deckknob.app.data.model.UserDto
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class NotificationPreferencesTest {

    @Test
    fun testUserDtoNotificationPreferencesDefaultToTrueForBackwardCompatibility() {
        val freshUser = UserDto(uid = "u1", username = "dj_legacy")
        assertTrue(freshUser.notifyPush)
        assertTrue(freshUser.notifyDMs)
        assertTrue(freshUser.notifyEvents)
        assertTrue(freshUser.notifyActivity)

        // Legacy JSON without preference keys deserializes cleanly with defaults
        val legacyJson = """{"uid":"u_old","username":"legacy_dj","role":"dj"}"""
        val parsed = Gson().fromJson(legacyJson, UserDto::class.java)
        assertEquals("u_old", parsed.uid)
        assertEquals("dj", parsed.role)
        assertTrue(parsed.notifyPush)
        assertTrue(parsed.notifyDMs)
        assertTrue(parsed.notifyEvents)
        assertTrue(parsed.notifyActivity)
    }

    @Test
    fun testUserDtoPersistedPreferencesRoundTripWithoutMutatingRole() {
        val updated = UserDto(
            uid = "u2",
            username = "artist_b",
            role = "fan",
            notifyPush = true,
            notifyDMs = false,
            notifyEvents = true,
            notifyActivity = false
        )
        val json = Gson().toJson(updated)
        val restored = Gson().fromJson(json, UserDto::class.java)

        assertTrue(restored.notifyPush)
        assertFalse(restored.notifyDMs)
        assertTrue(restored.notifyEvents)
        assertFalse(restored.notifyActivity)
        assertEquals("fan", restored.role)
    }
}
