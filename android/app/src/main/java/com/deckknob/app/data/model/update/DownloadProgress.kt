package com.deckknob.app.data.model.update

import java.io.File

enum class DownloadState {
    IDLE,
    DOWNLOADING,
    VERIFYING,
    READY_TO_INSTALL,
    FAILED
}

data class DownloadProgress(
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val percentage: Int = 0,
    val state: DownloadState = DownloadState.IDLE,
    val downloadedFile: File? = null,
    val errorMessage: String? = null
)
