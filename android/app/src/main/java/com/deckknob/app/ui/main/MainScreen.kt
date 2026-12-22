package com.deckknob.app.ui.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.deckknob.app.data.model.update.WhatsNewAnnouncement
import com.deckknob.app.notifications.ActiveScreenTracker
import com.deckknob.app.notifications.NotificationDestination
import com.deckknob.app.notifications.NotificationPayload
import com.deckknob.app.ui.camera.CameraScreen
import com.deckknob.app.ui.chat.ChatConversationScreen
import com.deckknob.app.ui.chat.CreateGroupScreen
import com.deckknob.app.ui.chat.GroupChatScreen
import com.deckknob.app.ui.chat.GroupDetailsScreen
import com.deckknob.app.ui.chat.InboxScreen
import com.deckknob.app.ui.components.ChristmasOverlay
import com.deckknob.app.ui.components.GlassBottomNavigationBar
import com.deckknob.app.ui.components.WhatsNewAnnouncementDialog
import com.deckknob.app.ui.events.EventDetailsScreen
import com.deckknob.app.ui.events.EventsScreen
import com.deckknob.app.ui.feed.FeedScreen
import com.deckknob.app.ui.navigation.Screen
import com.deckknob.app.ui.navigation.bottomNavItems
import com.deckknob.app.ui.post.PostDetailScreen
import com.deckknob.app.ui.profile.ProfileScreen
import com.deckknob.app.ui.reels.ReelsScreen
import com.deckknob.app.ui.search.SearchScreen
import com.deckknob.app.ui.settings.SettingsScreen
import com.deckknob.app.ui.studio.MusicStudioScreen
import com.deckknob.app.ui.settings.UpdateCenterScreen

@Composable
fun MainScreen(
    windowSizeClass: WindowSizeClass,
    currentUserId: String? = null,
    pendingNotification: NotificationPayload? = null,
    inAppAlert: NotificationPayload? = null,
    quotaWarningMessage: String? = null,
    whatsNewAnnouncement: WhatsNewAnnouncement? = null,
    showWhatsNewDialog: Boolean = false,
    activeScreenTracker: ActiveScreenTracker? = null,
    onResolveNotificationDestination: (suspend (NotificationPayload, String) -> NotificationDestination)? = null,
    onConsumeNotification: (String) -> Unit = {},
    onOpenInAppAlert: (NotificationPayload) -> Unit = {},
    onDismissInAppAlert: () -> Unit = {},
    onDismissQuotaWarning: () -> Unit = {},
    onDismissWhatsNew: () -> Unit = {},
    onLogout: () -> Unit
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    // Keep ActiveScreenTracker in sync so active chat screens suppress redundant tray alerts
    LaunchedEffect(navBackStackEntry) {
        val route = navBackStackEntry?.destination?.route
        activeScreenTracker?.activeDirectChatPeerUid = if (route == Screen.Chat.route) {
            navBackStackEntry?.arguments?.getString("targetUid")
        } else {
            null
        }
        activeScreenTracker?.activeGroupChatId = if (route == Screen.GroupChat.route) {
            navBackStackEntry?.arguments?.getString("groupId")
        } else {
            null
        }
    }

    // Handle cold-start and warm-start notification deep links once authenticated
    LaunchedEffect(pendingNotification, currentUserId) {
        val payload = pendingNotification ?: return@LaunchedEffect
        val uid = currentUserId ?: return@LaunchedEffect
        val destination = onResolveNotificationDestination?.invoke(payload, uid)
            ?: NotificationDestination.FallbackFeed

        when (destination) {
            is NotificationDestination.DirectChat -> {
                navController.navigate(Screen.Chat.createRoute(destination.targetUid)) {
                    launchSingleTop = true
                }
            }
            is NotificationDestination.GroupChat -> {
                navController.navigate(Screen.GroupChat.createRoute(destination.groupId)) {
                    launchSingleTop = true
                }
            }
            is NotificationDestination.UserProfile -> {
                navController.navigate(Screen.UserProfile.createRoute(destination.uid)) {
                    launchSingleTop = true
                }
            }
            is NotificationDestination.EventDetails -> {
                navController.navigate(Screen.EventDetails.createRoute(destination.eventId)) {
                    launchSingleTop = true
                }
            }
            is NotificationDestination.PostContext -> {
                navController.navigate(Screen.PostDetail.createRoute(destination.postId)) {
                    launchSingleTop = true
                }
            }
            is NotificationDestination.StoryDetails -> {
                navController.navigate(Screen.Feed.route) {
                    launchSingleTop = true
                }
            }
            NotificationDestination.FallbackFeed -> {
                navController.navigate(Screen.Feed.route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
        onConsumeNotification(payload.notificationId)
    }

    val bottomNavRoutes = remember {
        setOf(
            Screen.Feed.route,
            Screen.Reels.route,
            Screen.Events.route,
            Screen.Profile.route
        )
    }

    val currentRoute = currentDestination?.route
    val shouldShowBottomBar = currentRoute in bottomNavRoutes
    var feedReselectCount by remember { mutableIntStateOf(0) }

    Box(modifier = Modifier.fillMaxSize()) {
        // Strictly BACKGROUND-ONLY festive winter aurora & snowfall (never obscures posts/media)
        ChristmasOverlay(enabled = true)

        NavHost(
            navController = navController,
            startDestination = Screen.Feed.route,
            enterTransition = {
                fadeIn(animationSpec = tween(260, easing = FastOutSlowInEasing)) +
                    slideInHorizontally(animationSpec = tween(280, easing = FastOutSlowInEasing)) { it / 12 } +
                    scaleIn(initialScale = 0.985f, animationSpec = tween(260, easing = FastOutSlowInEasing))
            },
            exitTransition = {
                fadeOut(animationSpec = tween(200, easing = FastOutSlowInEasing)) +
                    slideOutHorizontally(animationSpec = tween(240, easing = FastOutSlowInEasing)) { -it / 16 } +
                    scaleOut(targetScale = 0.985f, animationSpec = tween(220, easing = FastOutSlowInEasing))
            },
            popEnterTransition = {
                fadeIn(animationSpec = tween(260, easing = FastOutSlowInEasing)) +
                    slideInHorizontally(animationSpec = tween(280, easing = FastOutSlowInEasing)) { -it / 12 } +
                    scaleIn(initialScale = 0.985f, animationSpec = tween(260, easing = FastOutSlowInEasing))
            },
            popExitTransition = {
                fadeOut(animationSpec = tween(200, easing = FastOutSlowInEasing)) +
                    slideOutHorizontally(animationSpec = tween(240, easing = FastOutSlowInEasing)) { it / 12 } +
                    scaleOut(targetScale = 0.985f, animationSpec = tween(220, easing = FastOutSlowInEasing))
            },
            modifier = Modifier.fillMaxSize()
        ) {
            composable(Screen.Feed.route) {
                FeedScreen(
                    reselectTrigger = feedReselectCount,
                    onOpenCamera = { navController.navigate(Screen.Camera.route) },
                    onOpenUserProfile = { uid -> navController.navigate(Screen.UserProfile.createRoute(uid)) },
                    onOpenEventDetails = { eventId -> navController.navigate(Screen.EventDetails.createRoute(eventId)) },
                    onNavigateToEvents = { navController.navigate(Screen.Events.route) },
                    onOpenMessages = { navController.navigate(Screen.Messages.route) },
                    onOpenSearch = { navController.navigate(Screen.Search.route) },
                    onOpenMusicStudio = { navController.navigate(Screen.MusicStudio.route) }
                )
            }

            composable(Screen.Reels.route) {
                ReelsScreen(
                    onOpenUserProfile = { uid -> navController.navigate(Screen.UserProfile.createRoute(uid)) }
                )
            }

            composable(Screen.Events.route) {
                EventsScreen(
                    onOpenEventDetails = { eventId -> navController.navigate(Screen.EventDetails.createRoute(eventId)) }
                )
            }

            composable(
                route = Screen.EventDetails.route,
                arguments = listOf(navArgument("eventId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = ""
                })
            ) { backStackEntry ->
                val eventId = backStackEntry.arguments?.getString("eventId").orEmpty()
                EventDetailsScreen(
                    eventId = eventId,
                    onBack = {
                        if (navController.previousBackStackEntry != null) {
                            navController.popBackStack()
                        }
                    },
                    onOpenUserProfile = { uid ->
                        navController.navigate(Screen.UserProfile.createRoute(uid))
                    }
                )
            }

            composable(Screen.Profile.route) {
                ProfileScreen(
                    onSettingsClick = { navController.navigate(Screen.Settings.route) },
                    onOpenChat = { targetUid ->
                        navController.navigate(Screen.Chat.createRoute(targetUid))
                    },
                    onOpenUserProfile = { uid ->
                        navController.navigate(Screen.UserProfile.createRoute(uid))
                    },
                    onOpenPostDetail = { postId ->
                        navController.navigate(Screen.PostDetail.createRoute(postId)) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(
                route = Screen.Chat.route,
                arguments = listOf(navArgument("targetUid") {
                    type = NavType.StringType
                    nullable = false
                    defaultValue = ""
                })
            ) { backStackEntry ->
                val targetUid = backStackEntry.arguments?.getString("targetUid").orEmpty()
                ChatConversationScreen(
                    targetUid = targetUid,
                    onBack = {
                        if (navController.previousBackStackEntry != null) {
                            navController.popBackStack()
                        }
                    },
                    onOpenUserProfile = { uid ->
                        navController.navigate(Screen.UserProfile.createRoute(uid))
                    }
                )
            }

            composable(Screen.Messages.route) {
                InboxScreen(
                    onBack = { navController.popBackStack() },
                    onOpenChat = { targetUid ->
                        navController.navigate(Screen.Chat.createRoute(targetUid))
                    },
                    onOpenGroupChat = { groupId ->
                        navController.navigate(Screen.GroupChat.createRoute(groupId))
                    },
                    onOpenCreateGroup = {
                        navController.navigate(Screen.CreateGroup.route)
                    },
                    onOpenSearch = {
                        navController.navigate(Screen.Search.route)
                    }
                )
            }

            composable(Screen.CreateGroup.route) {
                CreateGroupScreen(
                    onBack = { navController.popBackStack() },
                    onGroupCreated = { newGroupId ->
                        navController.navigate(Screen.GroupChat.createRoute(newGroupId)) {
                            popUpTo(Screen.Messages.route)
                        }
                    }
                )
            }

            composable(
                route = Screen.GroupChat.route,
                arguments = listOf(navArgument("groupId") {
                    type = NavType.StringType
                    nullable = false
                    defaultValue = ""
                })
            ) { backStackEntry ->
                val groupId = backStackEntry.arguments?.getString("groupId").orEmpty()
                GroupChatScreen(
                    groupId = groupId,
                    onBack = {
                        if (navController.previousBackStackEntry != null) {
                            navController.popBackStack()
                        }
                    },
                    onOpenGroupDetails = { gId ->
                        navController.navigate(Screen.GroupDetails.createRoute(gId))
                    },
                    onOpenUserProfile = { uid ->
                        navController.navigate(Screen.UserProfile.createRoute(uid))
                    }
                )
            }

            composable(
                route = Screen.GroupDetails.route,
                arguments = listOf(navArgument("groupId") {
                    type = NavType.StringType
                    nullable = false
                    defaultValue = ""
                })
            ) { backStackEntry ->
                val groupId = backStackEntry.arguments?.getString("groupId").orEmpty()
                GroupDetailsScreen(
                    groupId = groupId,
                    onBack = {
                        if (navController.previousBackStackEntry != null) {
                            navController.popBackStack()
                        }
                    },
                    onGroupExited = {
                        navController.popBackStack(Screen.Messages.route, inclusive = false)
                    },
                    onOpenUserProfile = { uid ->
                        navController.navigate(Screen.UserProfile.createRoute(uid))
                    }
                )
            }

            composable(Screen.Settings.route) {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                    onLogout = onLogout,
                    onNavigateToUpdates = { navController.navigate(Screen.UpdateCenter.route) }
                )
            }

            composable(Screen.UpdateCenter.route) {
                UpdateCenterScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.MusicStudio.route) {
                MusicStudioScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.Search.route) {
                SearchScreen(
                    onBack = { navController.popBackStack() },
                    onOpenUserProfile = { uid -> navController.navigate(Screen.UserProfile.createRoute(uid)) }
                )
            }

            composable(Screen.Camera.route) {
                CameraScreen(
                    onClose = { navController.popBackStack() },
                    onMediaPublished = { navController.popBackStack() },
                    onNavigateToEvents = { navController.navigate(Screen.Events.route) }
                )
            }

            composable(
                route = Screen.UserProfile.route,
                arguments = listOf(navArgument("uid") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = ""
                })
            ) { backStackEntry ->
                val uid = backStackEntry.arguments?.getString("uid").orEmpty()
                ProfileScreen(
                    targetUid = uid.ifBlank { null },
                    onBack = {
                        if (navController.previousBackStackEntry != null) {
                            navController.popBackStack()
                        }
                    },
                    onSettingsClick = { navController.navigate(Screen.Settings.route) },
                    onOpenChat = { targetUid ->
                        navController.navigate(Screen.Chat.createRoute(targetUid))
                    },
                    onOpenUserProfile = { targetUid ->
                        navController.navigate(Screen.UserProfile.createRoute(targetUid))
                    },
                    onOpenPostDetail = { postId ->
                        navController.navigate(Screen.PostDetail.createRoute(postId)) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(
                route = Screen.PostDetail.route,
                arguments = listOf(navArgument("postId") {
                    type = NavType.StringType
                    nullable = false
                    defaultValue = ""
                })
            ) { backStackEntry ->
                val postId = backStackEntry.arguments?.getString("postId").orEmpty()
                PostDetailScreen(
                    postId = postId,
                    onBack = {
                        if (navController.previousBackStackEntry != null) {
                            navController.popBackStack()
                        }
                    },
                    onOpenUserProfile = { uid ->
                        navController.navigate(Screen.UserProfile.createRoute(uid)) {
                            launchSingleTop = true
                        }
                    }
                )
            }
        }
        if (shouldShowBottomBar) {
            GlassBottomNavigationBar(
                items = bottomNavItems,
                isItemSelected = { screen ->
                    currentDestination?.hierarchy?.any { it.route == screen.route } == true
                },
                onItemClick = { screen ->
                    if (screen == Screen.Feed && currentRoute == Screen.Feed.route) {
                        feedReselectCount++
                    } else {
                        navController.navigate(screen.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                },
                onCreateClick = {
                    navController.navigate(Screen.Camera.route) {
                        launchSingleTop = true
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(
                visible = !quotaWarningMessage.isNullOrBlank(),
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF2B2108),
                    border = BorderStroke(1.dp, Color(0xFFFFD60A).copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = "Quota Warning",
                            tint = Color(0xFFFFD60A),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = quotaWarningMessage.orEmpty(),
                            color = Color.White,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(onClick = onDismissQuotaWarning, modifier = Modifier.size(28.dp)) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss",
                                tint = Color.White.copy(alpha = 0.7f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = inAppAlert != null,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut()
            ) {
                val alert = inAppAlert
                if (alert != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF16161B),
                        border = BorderStroke(1.dp, Color(0xFFFFD60A).copy(alpha = 0.45f)),
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenInAppAlert(alert) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = "Notification",
                                tint = Color(0xFFFFD60A),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = alert.title,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = alert.body,
                                    color = Color(0xFFB0B0BA),
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = onDismissInAppAlert, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss Alert",
                                    tint = Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showWhatsNewDialog && whatsNewAnnouncement != null) {
            WhatsNewAnnouncementDialog(
                announcement = whatsNewAnnouncement,
                onDismiss = onDismissWhatsNew
            )
        }
    }
}
