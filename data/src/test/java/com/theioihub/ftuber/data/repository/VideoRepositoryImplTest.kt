package com.theioihub.ftuber.data.repository

import com.theioihub.ftuber.data.network.InnerTubeClient
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.PlaybackSource
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class VideoRepositoryImplTest {
    @Test
    fun home_mapsFixturesToFeedPage() =
        runBlocking {
            val client = FakeClient(browseJson = fixture("browse_mixed.json"))

            val result = VideoRepositoryImpl(client).home(HomeCategory.FOR_YOU, null)

            assertTrue(result.isSuccess)
            val page = result.getOrThrow()
            assertEquals(listOf("vid_alpha", "vid_beta"), page.items.map { it.id })
            assertEquals("Перше відео", page.items.first().title)
            assertEquals("NEXT_PAGE_TOKEN", page.continuation)
            assertEquals(listOf("FEtrending" to null), client.browseCalls)
        }

    @Test
    fun home_usesMusicBrowseId_andPassesContinuation() =
        runBlocking {
            val client = FakeClient(browseJson = fixture("browse_mixed.json"))

            VideoRepositoryImpl(client).home(HomeCategory.MUSIC, "NEXT")

            assertEquals(listOf("FEmusic_home" to "NEXT"), client.browseCalls)
        }

    @Test
    fun home_dedupesByVideoId() =
        runBlocking {
            val json =
                JSONObject(
                    """
                    {
                      "contents": {
                        "sectionListRenderer": {
                          "contents": [
                            {"videoRenderer": {"videoId": "dup", "title": {"simpleText": "Перше"}}},
                            {"videoRenderer": {"videoId": "dup", "title": {"simpleText": "Друге"}}},
                            {"videoRenderer": {"videoId": "other", "title": {"simpleText": "Інше"}}}
                          ]
                        }
                      }
                    }
                    """.trimIndent(),
                )
            val client = FakeClient(browseJson = json)

            val page = VideoRepositoryImpl(client).home(HomeCategory.FOR_YOU, null).getOrThrow()

            assertEquals(listOf("dup", "other"), page.items.map { it.id })
            assertEquals("Перше", page.items.first().title)
        }

    @Test
    fun home_returnsFailureOnTransportError() =
        runBlocking {
            val client = FakeClient(browseFailures = 1)

            val result = VideoRepositoryImpl(client).home(HomeCategory.FOR_YOU, null)

            assertTrue(result.isFailure)
            assertEquals("HTTP 403", result.exceptionOrNull()?.message)
        }

    @Test
    fun shorts_mapsFixturesToShortsPage() =
        runBlocking {
            val client = FakeClient(browseJson = fixture("shorts.json"))

            val result = VideoRepositoryImpl(client).shorts(null)

            assertTrue(result.isSuccess)
            val page = result.getOrThrow()
            assertEquals(listOf("short_a", "short_b"), page.items.map { it.id })
            assertEquals("Коротке відео А", page.items.first().title)
            assertEquals(45_000L, page.items.first().durationMillis)
            assertEquals("CONTINUE_SHORTS", page.continuation)
            assertEquals(1, client.browseCalls.size)
        }

    @Test
    fun videoDetails_refetchesPlayerAfter403() =
        runBlocking {
            val client = FakeClient(playerJson = fixture("player.json"), playerFailures = 1)
            var invalidations = 0
            val repository =
                VideoRepositoryImpl(
                    client = client,
                    invalidatePlayer = { invalidations += 1 },
                )

            val result = repository.videoDetails("player_video", null)

            assertTrue(result.isSuccess)
            val details = result.getOrThrow()
            assertEquals("player_video", details.video.id)
            assertEquals("Тестове відео", details.video.title)
            assertEquals("Опис тестового відео", details.description)
            assertEquals(listOf("related_one"), details.related.map { it.id })
            assertEquals(listOf("player_video", "player_video"), client.playerIds)
            assertEquals(1, invalidations)
        }

    @Test
    fun videoDetails_returnsFailureAfterSecond403() =
        runBlocking {
            val client = FakeClient(playerJson = fixture("player.json"), playerFailures = 2)
            var invalidations = 0
            val repository =
                VideoRepositoryImpl(
                    client = client,
                    invalidatePlayer = { invalidations += 1 },
                )

            val result = repository.videoDetails("player_video", null)

            assertTrue(result.isFailure)
            assertEquals("HTTP 403", result.exceptionOrNull()?.message)
            assertEquals(listOf("player_video", "player_video"), client.playerIds)
            assertEquals(1, invalidations)
        }

    @Test
    fun videoDetails_keepsAllParserAudioTracksForMergedSource() =
        runBlocking {
            val player = fixture("player.json")
            player.getJSONObject("streamingData").remove("formats")
            val client = FakeClient(playerJson = player)

            val result = VideoRepositoryImpl(client).videoDetails("player_video", null)

            val merged = result.getOrThrow().streams.singleOrNull() as PlaybackSource.Merged
            assertEquals("https://googlevideo.test/video-720", merged.videoUrl)
            assertEquals(listOf("uk", "en", "de"), merged.audioTracks.map { it.languageCode })
            assertEquals(
                listOf("Українська", "Англійська", null),
                merged.audioTracks.map { it.label },
            )
        }

    @Test
    fun videoDetails_passesMaxHeightToParser() =
        runBlocking {
            val client = FakeClient(playerJson = fixture("player.json"))

            val result = VideoRepositoryImpl(client).videoDetails("player_video", 360)

            val stream = result.getOrThrow().streams.singleOrNull()
            assertTrue(stream is PlaybackSource.Progressive)
            assertEquals(360, (stream as PlaybackSource.Progressive).height)
        }

    private fun fixture(name: String): JSONObject {
        val resource =
            requireNotNull(javaClass.getResource("/fixtures/$name")) { "Missing fixture $name" }
        return JSONObject(resource.readText())
    }

    private class FakeClient(
        private val browseJson: JSONObject = JSONObject(),
        private val playerJson: JSONObject = JSONObject(),
        private val browseFailures: Int = 0,
        private val playerFailures: Int = 0,
    ) : InnerTubeClient() {
        val browseCalls = mutableListOf<Pair<String, String?>>()
        val playerIds = mutableListOf<String>()

        override suspend fun browse(
            browseId: String,
            continuation: String?,
        ): JSONObject {
            browseCalls += browseId to continuation
            if (browseCalls.size <= browseFailures) throw IOException("HTTP 403")
            return browseJson
        }

        override suspend fun player(videoId: String): JSONObject {
            playerIds += videoId
            if (playerIds.size <= playerFailures) throw IOException("HTTP 403")
            return playerJson
        }
    }
}
