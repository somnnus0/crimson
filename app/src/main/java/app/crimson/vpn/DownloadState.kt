package app.crimson.vpn

import java.io.File

sealed class DownloadState {
    data class Downloading(val progress: Float?) : DownloadState()
    data object Cancelling : DownloadState()
    data object Cancelled : DownloadState()
    data class Finished(val file: File?) : DownloadState()
    data class Error(val message: String) : DownloadState()
}
