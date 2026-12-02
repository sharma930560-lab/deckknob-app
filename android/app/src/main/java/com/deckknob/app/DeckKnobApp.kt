package com.deckknob.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.deckknob.app.notifications.NotificationChannels
import com.deckknob.app.util.DeckKnobLogger
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class DeckKnobApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        DeckKnobLogger.installGlobalCrashHandler()
        DeckKnobLogger.i(
            DeckKnobLogger.Tag.LIFECYCLE,
            "DeckKnobApp initialized (versionCode=${BuildConfig.VERSION_CODE}, versionName=${BuildConfig.VERSION_NAME})"
        )
        NotificationChannels.ensureChannelsCreated(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(VideoFrameDecoder.Factory())
            }
            .crossfade(true)
            .build()
    }
}
