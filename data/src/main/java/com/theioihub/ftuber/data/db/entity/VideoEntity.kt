package com.theioihub.ftuber.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.theioihub.ftuber.domain.model.Video

@Entity(tableName = "videos")
data class VideoEntity(
    @PrimaryKey val id: String,
    val title: String,
    val channelId: String,
    val channelName: String,
    val channelAvatarUrl: String,
    val durationMillis: Long,
    val viewCountText: String,
    val publishedText: String,
    val isLive: Boolean,
    val thumbnailUrl: String,
) {
    fun toDomain(): Video =
        Video(
            id = id,
            title = title,
            channelId = channelId,
            channelName = channelName,
            channelAvatarUrl = channelAvatarUrl,
            durationMillis = durationMillis,
            viewCountText = viewCountText,
            publishedText = publishedText,
            isLive = isLive,
            thumbnailUrl = thumbnailUrl,
        )

    companion object {
        fun from(video: Video): VideoEntity =
            VideoEntity(
                id = video.id,
                title = video.title,
                channelId = video.channelId,
                channelName = video.channelName,
                channelAvatarUrl = video.channelAvatarUrl,
                durationMillis = video.durationMillis,
                viewCountText = video.viewCountText,
                publishedText = video.publishedText,
                isLive = video.isLive,
                thumbnailUrl = video.thumbnailUrl,
            )
    }
}
