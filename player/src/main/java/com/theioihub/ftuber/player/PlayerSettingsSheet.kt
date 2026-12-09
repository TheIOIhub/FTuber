@file:OptIn(ExperimentalMaterial3Api::class)

package com.theioihub.ftuber.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.player.PlayerSettingsRows.GROUP_IMAGE
import com.theioihub.ftuber.player.PlayerSettingsRows.GROUP_OTHER
import com.theioihub.ftuber.player.PlayerSettingsRows.GROUP_PLAYBACK

/**
 * Per-video player state. It lives in [VideoPlayer], keyed by the current
 * source, so dismissing the settings sheet never resets it; it is never
 * written to [AppSettings] or any repository.
 */
data class PlayerVideoSettings(
    val repeat: Boolean = false,
    val screenMode: Int = 0,
    val brightnessGesture: Boolean = true,
    val volumeGesture: Boolean = true,
    val playbackSpeed: Float = 1f,
    /** null = off, -1 = end of video, otherwise minutes. */
    val sleepTimerMinutes: Int? = null,
    val locked: Boolean = false,
) {
    fun toggleRepeat(): PlayerVideoSettings = copy(repeat = !repeat)

    fun nextScreenMode(): PlayerVideoSettings = copy(screenMode = (screenMode + 1) % 3)

    fun toggleBrightnessGesture(): PlayerVideoSettings = copy(brightnessGesture = !brightnessGesture)

    fun toggleVolumeGesture(): PlayerVideoSettings = copy(volumeGesture = !volumeGesture)

    fun nextPlaybackSpeed(): PlayerVideoSettings {
        val speeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
        val index = speeds.indexOfFirst { kotlin.math.abs(it - playbackSpeed) < 0.01f }.let { if (it < 0) 3 else it }
        return copy(playbackSpeed = speeds[(index + 1) % speeds.size])
    }

    fun nextSleepTimer(): PlayerVideoSettings {
        val options = listOf<Int?>(null, 10, 15, 30, 45, 60, -1)
        val index = options.indexOf(sleepTimerMinutes).let { if (it < 0) 0 else it }
        return copy(sleepTimerMinutes = options[(index + 1) % options.size])
    }

    fun toggleLocked(): PlayerVideoSettings = copy(locked = !locked)
}

/** Pure catalog of the player sheet. Labels are Ukrainian first; the UI resolves the localized resource. */
object PlayerSettingsRows {
    const val GROUP_PLAYBACK = "Відтворення"
    const val GROUP_IMAGE = "Зображення"
    const val GROUP_OTHER = "Інше"

    val ids =
        listOf(
            "quality",
            "audio_track",
            "repeat",
            "screen_mode",
            "brightness_gesture",
            "volume_gesture",
            "lock_screen",
            "speed",
            "timer",
            "sound",
            "original_audio",
            "content_language",
            "cast",
            "browser",
            "subtitles",
        )

    val groups = listOf(GROUP_PLAYBACK, GROUP_IMAGE, GROUP_OTHER)

    /** Rows that cannot work in this build: always rendered disabled with an explicit label. */
    val unavailableIds =
        listOf(
            "sound",
            "content_language",
            "cast",
            "subtitles",
        )

    /** Values that outlive one video; everything else is per-video and stays in local state. */
    val globalIds =
        listOf(
            "max_height",
            "original_audio",
            "hold_hint",
            "new_notifications",
            "popular_videos",
            "quick_search_bar",
        )

    private val groupIds =
        mapOf(
            GROUP_PLAYBACK to
                listOf(
                    "quality",
                    "audio_track",
                    "repeat",
                    "speed",
                    "timer",
                    "sound",
                    "original_audio",
                ),
            GROUP_IMAGE to listOf("screen_mode", "brightness_gesture", "volume_gesture"),
            GROUP_OTHER to listOf("lock_screen", "content_language", "cast", "browser", "subtitles"),
        )

    private data class Copy(
        val text: String,
        val res: Int,
    )

    private val labels =
        mapOf(
            "quality" to Copy("Якість", R.string.player_settings_quality),
            "audio_track" to Copy("Аудіодоріжка", R.string.player_settings_audio_track),
            "repeat" to Copy("Повторювати", R.string.player_settings_repeat),
            "screen_mode" to Copy("Режим екрана", R.string.player_settings_screen_mode),
            "brightness_gesture" to Copy("Жест яскравості", R.string.player_settings_brightness_gesture),
            "volume_gesture" to Copy("Жест гучності", R.string.player_settings_volume_gesture),
            "lock_screen" to Copy("Блокування екрана", R.string.player_settings_lock_screen),
            "speed" to Copy("Швидкість", R.string.player_settings_speed),
            "timer" to Copy("Таймер сну", R.string.player_settings_timer),
            "sound" to Copy("Звук", R.string.player_settings_sound),
            "original_audio" to Copy("Оригінальна аудіодоріжка", R.string.player_settings_original_audio),
            "content_language" to Copy("Мова контента", R.string.player_settings_content_language),
            "cast" to Copy("Трансляція", R.string.player_settings_cast),
            "browser" to Copy("Переглядач", R.string.player_settings_browser),
            "subtitles" to Copy("Субтитри", R.string.player_settings_subtitles),
        )

    fun label(id: String): String = labels[id]?.text ?: id

    fun labelRes(id: String): Int = labels[id]?.res ?: R.string.player_settings_unknown

    fun groupLabelRes(group: String): Int =
        when (group) {
            GROUP_PLAYBACK -> R.string.player_settings_group_playback
            GROUP_IMAGE -> R.string.player_settings_group_image
            GROUP_OTHER -> R.string.player_settings_group_other
            else -> R.string.player_settings_unknown
        }

    fun idsInGroup(group: String): List<String> = groupIds[group].orEmpty()

    /**
     * Quality rungs offered by the picker. 1440/2160 are opt-in; every lower
     * rung (and «Авто`, keyed as `auto`) always stays reachable. Labels are
     * composed from the heights so the ladder has a single source of truth.
     */
    fun qualityOptions(showHigher: Boolean): List<String> =
        listOf("auto") +
            (baseHeights + if (showHigher) higherHeights else emptyList()).map { "${it}p" }

    private val baseHeights = listOf(144, 240, 360, 480, 720, 1080)
    private val higherHeights = listOf(1440, 2160)

    fun isUnavailable(id: String): Boolean = id in unavailableIds

    fun speedLabel(speed: Float): String = if (speed == 1f) "1x" else "${speed.toString().removeSuffix(".0")}x"

    fun timerLabel(minutes: Int?): String =
        when (minutes) {
            null -> "Вимк."
            -1 -> "Кінець відео"
            else -> "$minutes хв"
        }

    /** Only [globalIds] may reach the repository; unknown and per-video ids are no-ops. */
    fun applyGlobalSetting(
        settings: AppSettings,
        id: String,
        value: Any?,
    ): AppSettings =
        when (id) {
            "max_height" -> settings.copy(maxHeight = value as? Int)
            "original_audio" ->
                (value as? Boolean)?.let { settings.copy(preferredOriginalAudio = it) } ?: settings
            "hold_hint" -> (value as? Boolean)?.let { settings.copy(holdHint = it) } ?: settings
            "new_notifications" -> (value as? Boolean)?.let { settings.copy(newNotifications = it) } ?: settings
            "popular_videos" -> (value as? Boolean)?.let { settings.copy(popularVideos = it) } ?: settings
            "quick_search_bar" -> (value as? Boolean)?.let { settings.copy(quickSearchBar = it) } ?: settings
            else -> settings
        }
}

/**
 * GreenTuber-style player sheet. The two selector rows hand off to the existing
 * [AudioTrackSelector] / [QualitySelector] via [onAudioTracks] and [onQuality];
 * no quality ladder or language-name map is duplicated here.
 */
@Composable
@Suppress("FunctionName")
fun PlayerSettingsSheet(
    settings: AppSettings,
    onSetting: (String, Any) -> Unit,
    onAudioTracks: () -> Unit,
    onQuality: () -> Unit,
    onDismiss: () -> Unit,
    videoSettings: PlayerVideoSettings = PlayerVideoSettings(),
    onVideoSettings: (PlayerVideoSettings) -> Unit = {},
    appliedMaxHeight: Int? = settings.maxHeight,
    onOpenInBrowser: () -> Unit = {},
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { PlayerSheetDragHandle() },
    ) {
        AnimatedSheetContent {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 32.dp),
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                PlayerSettingsRows.groups.forEach { group ->
                    Text(
                        text = stringResource(PlayerSettingsRows.groupLabelRes(group)),
                        style = MaterialTheme.typography.titleMedium,
                        color = AccentGreen,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                    PlayerSettingsRows.idsInGroup(group).forEach { id ->
                        val unavailable = PlayerSettingsRows.isUnavailable(id)
                        val value =
                            when (id) {
                                "quality" ->
                                    when (appliedMaxHeight) {
                                        null -> stringResource(R.string.player_quality_auto)
                                        else ->
                                            qualityOptions
                                                .firstOrNull { it.maxHeight == appliedMaxHeight }
                                                ?.label ?: "${appliedMaxHeight}p"
                                    }
                                "audio_track" -> null
                                "repeat" -> stringResource(booleanLabel(videoSettings.repeat))
                                "screen_mode" -> stringResource(screenModeLabel(videoSettings.screenMode))
                                "brightness_gesture" -> stringResource(booleanLabel(videoSettings.brightnessGesture))
                                "volume_gesture" -> stringResource(booleanLabel(videoSettings.volumeGesture))
                                "original_audio" -> stringResource(booleanLabel(settings.preferredOriginalAudio))
                                else -> null
                            }
                        PlayerSettingsRow(
                            label = stringResource(PlayerSettingsRows.labelRes(id)),
                            value = value,
                            unavailable = unavailable,
                            onClick = {
                                when (id) {
                                    "quality" -> onQuality()
                                    "audio_track" -> onAudioTracks()
                                    "repeat" -> {
                                        val next = videoSettings.toggleRepeat()
                                        onVideoSettings(next)
                                        onSetting(id, next.repeat)
                                    }
                                    "screen_mode" -> {
                                        val next = videoSettings.nextScreenMode()
                                        onVideoSettings(next)
                                        onSetting(id, screenModeValue(next.screenMode))
                                    }
                                    "brightness_gesture" -> {
                                        val next = videoSettings.toggleBrightnessGesture()
                                        onVideoSettings(next)
                                        onSetting(id, next.brightnessGesture)
                                    }
                                    "volume_gesture" -> {
                                        val next = videoSettings.toggleVolumeGesture()
                                        onVideoSettings(next)
                                        onSetting(id, next.volumeGesture)
                                    }
                                    "original_audio" -> onSetting(id, !settings.preferredOriginalAudio)
                                    else -> Unit
                                }
                            },
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}

private fun booleanLabel(enabled: Boolean): Int = if (enabled) R.string.player_settings_on else R.string.player_settings_off

private fun screenModeLabel(mode: Int): Int =
    when (mode) {
        1 -> R.string.player_settings_screen_fill
        2 -> R.string.player_settings_screen_zoom
        else -> R.string.player_settings_screen_fit
    }

private fun screenModeValue(mode: Int): String =
    when (mode) {
        1 -> "fill"
        2 -> "zoom"
        else -> "fit"
    }

@Composable
@Suppress("FunctionName")
private fun PlayerSettingsRow(
    label: String,
    value: String?,
    unavailable: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(enabled = !unavailable, onClick = onClick)
                .alpha(if (unavailable) 0.6f else 1f)
                .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = Color.White,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        if (unavailable) {
            Text(
                text = stringResource(R.string.player_settings_unavailable),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 12.sp,
            )
        } else if (value != null) {
            Text(text = value, color = AccentGreen, fontSize = 14.sp)
        }
    }
}
