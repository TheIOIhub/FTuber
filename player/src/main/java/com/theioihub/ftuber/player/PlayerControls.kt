@file:OptIn(ExperimentalMaterial3Api::class)

package com.theioihub.ftuber.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.theioihub.ftuber.domain.model.AudioTrack
import com.theioihub.ftuber.domain.util.Formatters

internal val AccentGreen = Color(0xFF35D07F)
private val BarBackground = Color.Black.copy(alpha = 0.45f)

/** Pure lookup used both by the selector and by the Media3 source rebuild. */
fun selectAudioTrack(
    tracks: List<AudioTrack>,
    index: Int,
): AudioTrack? = tracks.getOrNull(index)

/**
 * Standalone audio-track picker. Step 3's settings sheet reuses this exact
 * composable, so it does not own a sheet or any player state.
 */
@Composable
@Suppress("FunctionName")
fun AudioTrackSelector(
    tracks: List<AudioTrack>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val languageCodes = stringArrayResource(R.array.player_language_codes)
    val languageNames = stringArrayResource(R.array.player_language_names)
    val localizedNames = languageCodes.zip(languageNames).toMap()
    val unknownLabel = stringResource(R.string.player_unknown_track)
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(
            text = stringResource(R.string.player_audio_track),
            color = Color.White,
            fontSize = 18.sp,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        if (tracks.isEmpty()) {
            Text(
                text = stringResource(R.string.player_audio_tracks_unavailable),
                color = Color.White.copy(alpha = 0.7f),
            )
            return@Column
        }
        tracks.forEachIndexed { index, track ->
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(index) }
                        .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = index == selectedIndex, onClick = { onSelect(index) })
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = Formatters.audioTrackLabel(track, localizedNames, unknownLabel),
                    color = if (index == selectedIndex) AccentGreen else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** One quality entry. `maxHeight == null` is «Авто» — no cap at all. */
internal data class QualityOption(
    val label: String,
    val maxHeight: Int?,
)

/** The exact nine quality labels, shared by the player sheet and Step 3's settings sheet. */
internal val qualityOptions: List<QualityOption> =
    listOf(
        QualityOption("Авто", null),
        QualityOption("144p", 144),
        QualityOption("240p", 240),
        QualityOption("360p", 360),
        QualityOption("480p", 480),
        QualityOption("720p", 720),
        QualityOption("1080p", 1080),
        QualityOption("1440p", 1440),
        QualityOption("2160p", 2160),
    )

/**
 * Standalone quality picker. Step 3's settings sheet reuses this exact
 * composable and [qualityOptions], so there is no second copy of the ladder.
 */
@Composable
@Suppress("FunctionName")
fun QualitySelector(
    selectedMaxHeight: Int?,
    onSelect: (Int?) -> Unit,
    showHigher: Boolean = false,
) {
    // The sheet's catalog decides which rungs exist; the shared ladder remains
    // the single source of their labels and heights.
    val offered = PlayerSettingsRows.qualityOptions(showHigher)
    val visibleOptions =
        qualityOptions.filter { option ->
            option.maxHeight == null || "${option.maxHeight}p" in offered
        }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(
            text = stringResource(R.string.player_quality),
            color = Color.White,
            fontSize = 18.sp,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        visibleOptions.forEach { option ->
            val selected = option.maxHeight == selectedMaxHeight
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(option.maxHeight) }
                        .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = selected,
                    onClick = { onSelect(option.maxHeight) },
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text =
                        if (option.maxHeight == null) {
                            stringResource(R.string.player_quality_auto)
                        } else {
                            option.label
                        },
                    color = if (selected) AccentGreen else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Custom Step 1 controls: top (back, PiP unavailable, audio-track and quality
 * icons), center (±10 s and play/pause), bottom (time, slider, fullscreen).
 * No standard player chrome.
 */
@Composable
@Suppress("FunctionName")
fun PlayerControls(
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    isFullscreen: Boolean,
    onBack: () -> Unit,
    onTogglePlay: () -> Unit,
    onRewind: () -> Unit,
    onForward: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenAudioTracks: () -> Unit,
    onOpenQuality: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        Row(
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(BarBackground)
                    .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.player_back),
                    tint = Color.White,
                )
            }
            Text(
                text = stringResource(R.string.player_pip_unavailable),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onOpenAudioTracks) {
                Icon(
                    Icons.Default.Audiotrack,
                    contentDescription = stringResource(R.string.player_audio_track),
                    tint = Color.White,
                )
            }
            IconButton(onClick = onOpenQuality) {
                Icon(
                    Icons.Default.HighQuality,
                    contentDescription = stringResource(R.string.player_audio_video_quality),
                    tint = Color.White,
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(
                    Icons.Filled.Settings,
                    contentDescription = stringResource(R.string.player_settings_open),
                    tint = Color.White,
                )
            }
        }

        Row(
            modifier = Modifier.align(Alignment.Center).fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.player_rewind),
                color = Color.White,
                fontSize = 16.sp,
                modifier =
                    Modifier.clickable(onClick = onRewind).padding(horizontal = 16.dp, vertical = 12.dp),
            )
            Box(
                modifier =
                    Modifier
                        .clickable(onClick = onTogglePlay)
                        .background(AccentGreen.copy(alpha = 0.25f))
                        .padding(12.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (isPlaying) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier =
                                Modifier
                                    .width(5.dp)
                                    .height(24.dp)
                                    .background(AccentGreen),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier =
                                Modifier
                                    .width(5.dp)
                                    .height(24.dp)
                                    .background(AccentGreen),
                        )
                    }
                } else {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.player_play),
                        tint = AccentGreen,
                        modifier = Modifier.height(28.dp),
                    )
                }
            }
            Text(
                text = stringResource(R.string.player_forward),
                color = Color.White,
                fontSize = 16.sp,
                modifier =
                    Modifier.clickable(onClick = onForward).padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }

        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(BarBackground)
                    .padding(horizontal = 12.dp),
        ) {
            Slider(
                value = positionMs.coerceAtMost(durationMs).toFloat(),
                valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                onValueChange = { onSeekTo(it.toLong()) },
                modifier = Modifier.height(20.dp),
                thumb = {
                    Box(
                        modifier = Modifier.size(10.dp).background(AccentGreen, CircleShape),
                    )
                },
                colors =
                    SliderDefaults.colors(
                        thumbColor = AccentGreen,
                        activeTrackColor = AccentGreen,
                    ),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = Formatters.duration(positionMs), color = Color.White, fontSize = 10.sp)
                Spacer(modifier = Modifier.weight(1f))
                if (durationMs <= 0L) {
                    Text(text = stringResource(R.string.player_live), color = AccentGreen, fontSize = 10.sp)
                    Spacer(modifier = Modifier.width(8.dp))
                } else {
                    Text(text = Formatters.duration(durationMs), color = Color.White, fontSize = 10.sp)
                    Spacer(modifier = Modifier.width(8.dp))
                }
                IconButton(onClick = onToggleFullscreen) {
                    Icon(
                        if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                        contentDescription =
                            stringResource(
                                if (isFullscreen) R.string.player_exit_fullscreen else R.string.player_fullscreen,
                            ),
                        tint = AccentGreen,
                    )
                }
            }
        }
    }
}
