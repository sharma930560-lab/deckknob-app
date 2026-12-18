package com.deckknob.app.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

object NotificationChannels {
    const val MESSAGES = "messages"
    const val GROUP_MESSAGES = "group_messages"
    const val SOCIAL = "social"
    const val POSTS = "posts"
    const val EVENTS = "events"

    val ALL_CHANNEL_IDS = listOf(MESSAGES, GROUP_MESSAGES, SOCIAL, POSTS, EVENTS)

    fun channelForType(type: NotificationType): String {
        return when (type) {
            NotificationType.DIRECT_MESSAGE -> MESSAGES
            NotificationType.GROUP_MESSAGE -> GROUP_MESSAGES
            NotificationType.NEW_FOLLOWER, NotificationType.STORY_MENTION, NotificationType.STORY_REPLY -> SOCIAL
            NotificationType.POST_LIKE, NotificationType.POST_COMMENT -> POSTS
            NotificationType.EVENT_UPDATE -> EVENTS
            NotificationType.UNKNOWN -> SOCIAL
        }
    }

    fun ensureChannelsCreated(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val channels = listOf(
            NotificationChannel(
                MESSAGES,
                "Direct Messages",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Private 1-on-1 direct messages"
                enableVibration(true)
                setShowBadge(true)
            },
            NotificationChannel(
                GROUP_MESSAGES,
                "Group Chats",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Messages in your DJ crews and group chats"
                enableVibration(true)
                setShowBadge(true)
            },
            NotificationChannel(
                SOCIAL,
                "Followers & Social",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "New followers and artist connections"
                enableVibration(false)
                setShowBadge(true)
            },
            NotificationChannel(
                POSTS,
                "Posts & Comments",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Likes and comments on your posts"
                enableVibration(false)
                setShowBadge(true)
            },
            NotificationChannel(
                EVENTS,
                "Events & Gigs",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Event invitations and lineup updates"
                enableVibration(false)
                setShowBadge(true)
            },
            NotificationChannel(
                "deckknob_alerts",
                "DECKKNOB Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "General community and legacy alerts"
            }
        )

        manager.createNotificationChannels(channels)
    }
}
