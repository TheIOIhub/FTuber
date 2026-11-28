package com.theioihub.ftuber.domain.model

data class AudioTrack(
    val url: String,
    val languageCode: String?,
    val label: String?,
    val mimeType: String,
    val bitrate: Int?,
)
