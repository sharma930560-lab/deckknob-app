package com.deckknob.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.deckknob.app.ui.components.IntroSplashOverlay
import androidx.core.content.ContextCompat
import com.deckknob.app.notifications.ActiveScreenTracker
import com.deckknob.app.notifications.NotificationDeepLinkHolder
import com.deckknob.app.notifications.NotificationRouter
import com.deckknob.app.ui.navigation.AppNavigation
import com.deckknob.app.ui.theme.DeckKnobTheme
import com.deckknob.app.util.DeckKnobLogger
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var deepLinkHolder: NotificationDeepLinkHolder

    @Inject
    lateinit var activeScreenTracker: ActiveScreenTracker

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        DeckKnobLogger.d(DeckKnobLogger.Tag.LIFECYCLE, "MainActivity onCreate called (hasSavedInstanceState=${savedInstanceState != null})")
        handleNotificationIntent(intent)

        // Warm up Render Free backend silently so Music Studio is ready when opened
        Thread {
            runCatching {
                val conn = java.net.URL("${BuildConfig.BASE_URL}api/health/").openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 45_000
                conn.readTimeout = 45_000
                conn.requestMethod = "GET"
                conn.responseCode
                conn.disconnect()
            }
        }.start()

        // Sync FCM token to Firestore on activity startup for notification reliability
        com.google.firebase.messaging.FirebaseMessaging.getInstance().token
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val token = task.result
                    val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
                    if (!uid.isNullOrBlank() && !token.isNullOrBlank()) {
                        com.google.firebase.firestore.FirebaseFirestore.getInstance()
                            .collection("users")
                            .document(uid)
                            .update(
                                mapOf(
                                    "fcmToken" to token,
                                    "fcm_token" to token,
                                    "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                                )
                            )
                        DeckKnobLogger.d(DeckKnobLogger.Tag.PUSH, "FCM token synced on startup")
                    }
                }
            }

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { isGranted ->
                    DeckKnobLogger.i(DeckKnobLogger.Tag.PUSH, "POST_NOTIFICATIONS permission result: granted=$isGranted")
                }

                LaunchedEffect(Unit) {
                    val granted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        val prefs = getSharedPreferences("deckknob_prefs", MODE_PRIVATE)
                        val alreadyPrompted = prefs.getBoolean("notif_permission_prompted", false)
                        if (!alreadyPrompted) {
                            prefs.edit().putBoolean("notif_permission_prompted", true).apply()
                            DeckKnobLogger.d(DeckKnobLogger.Tag.PUSH, "Requesting POST_NOTIFICATIONS permission")
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            DeckKnobLogger.d(DeckKnobLogger.Tag.PUSH, "POST_NOTIFICATIONS denied previously; skipping repeated prompt")
                        }
                    } else {
                        DeckKnobLogger.d(DeckKnobLogger.Tag.PUSH, "POST_NOTIFICATIONS permission already granted")
                    }
                }
            }

            DeckKnobTheme {
                var showIntro by rememberSaveable { mutableStateOf(true) }
                Box(modifier = Modifier.fillMaxSize()) {
                    AppNavigation(windowSizeClass)
                    IntroSplashOverlay(
                        visible = showIntro,
                        onFinished = { showIntro = false }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        val payload = NotificationRouter.fromIntent(intent) ?: return
        DeckKnobLogger.i(DeckKnobLogger.Tag.PUSH, "Notification tap received: type=${payload.type.wireValue}")
        deepLinkHolder.enqueue(payload)
    }

    override fun onStart() {
        super.onStart()
        DeckKnobLogger.d(DeckKnobLogger.Tag.LIFECYCLE, "MainActivity onStart")
    }

    override fun onResume() {
        super.onResume()
        activeScreenTracker.isAppInForeground = true
        DeckKnobLogger.d(DeckKnobLogger.Tag.LIFECYCLE, "MainActivity onResume")
    }

    override fun onPause() {
        activeScreenTracker.isAppInForeground = false
        super.onPause()
        DeckKnobLogger.d(DeckKnobLogger.Tag.LIFECYCLE, "MainActivity onPause")
    }

    override fun onStop() {
        super.onStop()
        DeckKnobLogger.d(DeckKnobLogger.Tag.LIFECYCLE, "MainActivity onStop")
    }

    override fun onDestroy() {
        super.onDestroy()
        DeckKnobLogger.d(DeckKnobLogger.Tag.LIFECYCLE, "MainActivity onDestroy")
    }
}
