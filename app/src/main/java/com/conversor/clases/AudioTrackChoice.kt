package com.conversor.clases

internal object AudioTrackChoice {
    fun firstAudioIndex(trackCount: Int, mimeAt: (Int) -> String?): Int? =
        (0 until trackCount).firstOrNull { mimeAt(it)?.startsWith("audio/") == true }

    fun canRemux(mime: String?): Boolean = mime == "audio/mp4a-latm"
}
