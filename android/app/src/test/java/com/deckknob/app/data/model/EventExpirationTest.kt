package com.deckknob.app.data.model

import com.deckknob.app.data.repository.EventRepository
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class EventExpirationTest {

    @Test
    fun `past date event is expired and visible only to owner`() {
        val pastEvent = EventDto(
            id = "evt-past",
            authorId = "creator-uid",
            title = "Past Gig",
            date = "Jan 10, 2020",
            time = "10:00 PM",
            status = "scheduled"
        )

        assertTrue(pastEvent.isExpired())
        assertTrue(EventRepository.isEventVisibleToUser(pastEvent, currentUid = "creator-uid", includeExpiredForOwner = true))
        assertFalse(EventRepository.isEventVisibleToUser(pastEvent, currentUid = "other-user-uid", includeExpiredForOwner = true))
        assertFalse(EventRepository.isEventVisibleToUser(pastEvent, currentUid = null, includeExpiredForOwner = true))
        assertFalse(EventRepository.isEventVisibleToUser(pastEvent, currentUid = "creator-uid", includeExpiredForOwner = false))
    }

    @Test
    fun `future date event is active and visible to everyone`() {
        val futureCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 14) }
        val sdf = java.text.SimpleDateFormat("MMM dd, yyyy", java.util.Locale.US)
        val futureEvent = EventDto(
            id = "evt-future",
            authorId = "creator-uid",
            title = "Upcoming Gig",
            date = sdf.format(futureCal.time),
            time = "09:00 PM",
            status = "scheduled"
        )

        assertFalse(futureEvent.isExpired())
        assertTrue(EventRepository.isEventVisibleToUser(futureEvent, currentUid = "creator-uid"))
        assertTrue(EventRepository.isEventVisibleToUser(futureEvent, currentUid = "other-user-uid"))
        assertTrue(EventRepository.isEventVisibleToUser(futureEvent, currentUid = null))
    }

    @Test
    fun `trashed event is hidden even from owner`() {
        val trashedEvent = EventDto(
            id = "evt-trashed",
            authorId = "creator-uid",
            title = "Deleted Gig",
            date = "Jan 10, 2020",
            status = "trashed"
        )

        assertTrue(trashedEvent.isExpired())
        assertFalse(EventRepository.isEventVisibleToUser(trashedEvent, currentUid = "creator-uid", includeExpiredForOwner = true))
    }
}
