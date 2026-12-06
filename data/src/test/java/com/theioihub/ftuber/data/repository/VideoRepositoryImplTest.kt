package com.theioihub.ftuber.data.repository

import com.theioihub.ftuber.data.network.InnerTubeClient
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.model.HomeCategory
import com.theioihub.ftuber.domain.model.MediaFormat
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

            val result = VideoRepositoryImpl(client, FakeAccountRepository()).home(HomeCategory.FOR_YOU, null)

            assertTrue(result.isSuccess)
            val page = result.getOrThrow()
            assertEquals(listOf("vid_alpha", "vid_beta"), page.items.map { it.id })
            assertEquals("Перше відео", page.items.first().title)
            assertEquals("NEXT_PAGE_TOKEN", page.continuation)
            assertEquals(listOf("FEwhat_to_watch" to null), client.browseCalls)
            assertTrue(client.searchCalls.isEmpty())
        }

    @Test
    fun home_forYouUsesBrowseFeed() =
        runBlocking {
            val client = FakeClient(browseJson = fixture("browse_mixed.json"))

            val page = VideoRepositoryImpl(client, FakeAccountRepository()).home(HomeCategory.FOR_YOU, "NEXT").getOrThrow()

            assertEquals(listOf("vid_alpha", "vid_beta"), page.items.map { it.id })
            assertEquals(listOf("FEwhat_to_watch" to "NEXT"), client.browseCalls)
            assertTrue(client.searchCalls.isEmpty())
        }

    @Test
    fun home_otherCategoriesUseSearchWithUkrainianQuery() =
        runBlocking {
            val expected =
                mapOf(
                    HomeCategory.MUSIC to "музика",
                    HomeCategory.GAMING to "ігри",
                    HomeCategory.MOVIES to "фільми",
                    HomeCategory.SPORTS to "спорт",
                    HomeCategory.NEWS to "новини",
                    HomeCategory.TECHNOLOGY to "технології",
                )
            val client = FakeClient(searchJson = fixture("browse_mixed.json"))

            expected.forEach { (category, query) ->
                val page = VideoRepositoryImpl(client, FakeAccountRepository()).home(category, "NEXT").getOrThrow()

                assertEquals(listOf("vid_alpha", "vid_beta"), page.items.map { it.id })
            }

            assertEquals(emptyList<Pair<String, String?>>(), client.browseCalls)
            assertEquals(expected.values.map { it to "NEXT" }, client.searchCalls)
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

            val page = VideoRepositoryImpl(client, FakeAccountRepository()).home(HomeCategory.FOR_YOU, null).getOrThrow()

            assertEquals(listOf("dup", "other"), page.items.map { it.id })
            assertEquals("Перше", page.items.first().title)
        }

    @Test
    fun home_returnsFailureOnTransportError() =
        runBlocking {
            val client = FakeClient(browseFailures = 1)

            val result = VideoRepositoryImpl(client, FakeAccountRepository()).home(HomeCategory.FOR_YOU, null)

            assertTrue(result.isFailure)
            assertEquals("HTTP 403", result.exceptionOrNull()?.message)
        }

    @Test
    fun channelRepository_dedupesUploadsAndForwardsContinuation() =
        runBlocking {
            val json =
                JSONObject(
                    """
                    {
                      "contents": {
                        "sectionListRenderer": {
                          "contents": [
                            {"channelHeaderRenderer": {
                              "title": {"simpleText": "Канал"},
                              "navigationEndpoint": {"browseEndpoint": {"browseId": "UC_TEST"}}
                            }},
                            {"videoRenderer": {"videoId": "dup", "title": {"simpleText": "Перше"}}},
                            {"videoRenderer": {"videoId": "dup", "title": {"simpleText": "Друге"}}},
                            {"videoRenderer": {"videoId": "other", "title": {"simpleText": "Інше"}}},
                            {"continuationItemRenderer": {
                              "continuationEndpoint": {"continuationCommand": {"token": "CHANNEL_TOKEN"}}
                            }}
                          ]
                        }
                      }
                    }
                    """.trimIndent(),
                )
            val client = FakeClient(browseJson = json)
            val repository = VideoRepositoryImpl(client, FakeAccountRepository())

            val first = repository.channel("UC_TEST").getOrThrow()
            val next = repository.channel("UC_TEST", first.continuation).getOrThrow()

            assertEquals("UC_TEST", first.info.id)
            assertEquals("Канал", first.info.name)
            assertEquals(listOf("dup", "other"), first.videos.map { it.id })
            assertEquals("Перше", first.videos.first().title)
            assertEquals("CHANNEL_TOKEN", first.continuation)
            assertEquals("CHANNEL_TOKEN", next.continuation)
            assertEquals(listOf("UC_TEST" to null, "UC_TEST" to "CHANNEL_TOKEN"), client.browseCalls)
            assertTrue(client.searchCalls.isEmpty())
        }

    @Test
    fun shorts_mapsFixturesToShortsPage() =
        runBlocking {
            val client = FakeClient(browseJson = fixture("shorts.json"))

            val result = VideoRepositoryImpl(client, FakeAccountRepository()).shorts(null)

            assertTrue(result.isSuccess)
            val page = result.getOrThrow()
            assertEquals(listOf("short_a", "short_b"), page.items.map { it.id })
            assertEquals("Коротке відео А", page.items.first().title)
            assertEquals(45_000L, page.items.first().durationMillis)
            assertEquals("CONTINUE_SHORTS", page.continuation)
            assertEquals(1, client.browseCalls.size)
        }

    @Test
    fun shorts_fallsBackToSearchWhenBrowseFails() =
        runBlocking {
            val client = FakeClient(browseFailures = 1, searchJson = fixture("shorts.json"))
            val repository =
                VideoRepositoryImpl(
                    client,
                    FakeAccountRepository(),
                    shortsQueries = listOf("shorts", "funny shorts", "music shorts"),
                )

            val first = repository.shorts(null).getOrThrow()
            val next = repository.shorts(first.continuation).getOrThrow()

            assertEquals(listOf("short_a", "short_b"), first.items.map { it.id })
            assertEquals(listOf("FEshorts" to null), client.browseCalls)
            assertEquals(
                listOf(
                    "shorts" to null,
                    "funny shorts" to null,
                    "music shorts" to null,
                    "shorts" to null,
                    "funny shorts" to null,
                    "music shorts" to null,
                ),
                client.searchCalls,
            )
            assertEquals("shorts-search-page:0", first.continuation)
            assertEquals("shorts-search-page:0", next.continuation)
            assertTrue(next.items.isEmpty())
        }

    @Test
    fun shorts_filtersAlreadySeenIdsAcrossPages() =
        runBlocking {
            val client =
                FakeClient(
                    browseJson = fixture("shorts.json"),
                    searchJsonByQuery =
                        mapOf(
                            "q1" to shortsJson("short_a"),
                            "q2" to shortsJson("fresh_1"),
                        ),
                )
            val repository =
                VideoRepositoryImpl(
                    client,
                    FakeAccountRepository(),
                    shortsQueries = listOf("q1", "q2"),
                )

            val first = repository.shorts(null).getOrThrow()
            assertEquals(listOf("short_a", "short_b"), first.items.map { it.id })

            val refreshed = repository.shortsRefresh().getOrThrow()
            assertEquals(listOf("fresh_1"), refreshed.items.map { it.id })
        }

    @Test
    fun shortsRefresh_returnsMixedFreshClipsAndSkipsSeen() =
        runBlocking {
            val client =
                FakeClient(
                    browseFailures = 1,
                    searchJson = JSONObject(),
                    searchJsonByQuery =
                        mapOf(
                            "q1" to shortsJson("a"),
                            "q2" to shortsJson("b"),
                            "q3" to shortsJson("c"),
                            "q4" to shortsJson("a"), // already seen
                            "q5" to shortsJson("d"),
                            "q6" to shortsJson("e"),
                        ),
                )
            val repository =
                VideoRepositoryImpl(
                    client,
                    FakeAccountRepository(),
                    shortsQueries = listOf("q1", "q2", "q3", "q4", "q5", "q6"),
                )

            val initial = repository.shorts(null).getOrThrow() // mixed batch q1-q3
            val refresh = repository.shortsRefresh().getOrThrow() // mixed batch q4-q6, skips seen "a"

            assertEquals(listOf("a", "b", "c"), initial.items.map { it.id }.sorted())
            assertEquals(listOf("d", "e"), refresh.items.map { it.id }.sorted())
            assertTrue(client.browseCalls.any { it.first == "FEshorts" })
        }

    @Test
    fun shortsRefresh_skipsBatchesContainingOnlyAlreadyShownClips() =
        runBlocking {
            val client =
                FakeClient(
                    browseFailures = 1,
                    searchJson = JSONObject(),
                    searchJsonByQuery =
                        mapOf(
                            "q1" to shortsJson("seen"),
                            "q2" to shortsJson("seen"),
                            "q3" to shortsJson("seen"),
                            "q4" to shortsJson("fresh"),
                            "q5" to shortsJson("fresh2"),
                            "q6" to shortsJson("fresh3"),
                        ),
                )
            val repository =
                VideoRepositoryImpl(
                    client,
                    FakeAccountRepository(),
                    shortsQueries = listOf("q1", "q2", "q3", "q4", "q5", "q6"),
                )

            repository.shorts(null).getOrThrow() // marks q1-q3 batch ids as seen
            val refresh = repository.shortsRefresh().getOrThrow()

            assertEquals(listOf("fresh", "fresh2", "fresh3"), refresh.items.map { it.id }.sorted())
        }

    @Test
    fun shorts_searchFallbackPaginatesByMixedBatches() =
        runBlocking {
            val client =
                FakeClient(
                    browseFailures = 1,
                    searchJson = JSONObject(),
                    searchJsonByQuery =
                        mapOf(
                            "q1" to shortsJson("a"),
                            "q2" to shortsJson("b"),
                            "q3" to shortsJson("c"),
                            "q4" to shortsJson("d"),
                            "q5" to shortsJson("e"),
                            "q6" to shortsJson("f"),
                        ),
                )
            val repository =
                VideoRepositoryImpl(
                    client,
                    FakeAccountRepository(),
                    shortsQueries = listOf("q1", "q2", "q3", "q4", "q5", "q6"),
                )

            val first = repository.shorts(null).getOrThrow()
            val second = repository.shorts(first.continuation).getOrThrow()

            assertEquals(listOf("a", "b", "c"), first.items.map { it.id }.sorted())
            assertEquals("shorts-search-page:3", first.continuation)
            assertEquals(listOf("d", "e", "f"), second.items.map { it.id }.sorted())
        }

    @Test
    fun videoDetails_refetchesPlayerAfter403() =
        runBlocking {
            val client = FakeClient(playerJson = fixture("player.json"), playerFailures = 1)
            val repository = VideoRepositoryImpl(client, FakeAccountRepository())

            val result = repository.videoDetails("player_video", null)

            assertTrue(result.isSuccess)
            val details = result.getOrThrow()
            assertEquals("player_video", details.video.id)
            assertEquals("Тестове відео", details.video.title)
            assertEquals("Опис тестового відео", details.description)
            assertEquals(listOf("related_one"), details.related.map { it.id })
            assertEquals(listOf("player_video", "player_video"), client.playerIds)
        }

    @Test
    fun videoDetails_returnsFailureAfterSecond403() =
        runBlocking {
            val client = FakeClient(playerJson = fixture("player.json"), playerFailures = 2)
            val repository = VideoRepositoryImpl(client, FakeAccountRepository())

            val result = repository.videoDetails("player_video", null)

            assertTrue(result.isFailure)
            assertEquals("HTTP 403", result.exceptionOrNull()?.message)
            assertEquals(listOf("player_video", "player_video"), client.playerIds)
        }

    @Test
    fun videoDetails_retryReplacesExpiredMediaUrlWithFreshOne() =
        runBlocking {
            val fresh = fixture("player.json")
            fresh.getJSONObject("streamingData").getJSONArray("formats").getJSONObject(0).put(
                "url",
                "https://googlevideo.test/fresh-720",
            )
            val responses =
                mutableListOf<Result<JSONObject>>(
                    Result.failure(IOException("HTTP 403 on expired URL")),
                    Result.success(fresh),
                )
            val client =
                object : InnerTubeClient() {
                    override suspend fun browse(
                        browseId: String,
                        continuation: String?,
                    ): JSONObject = JSONObject()

                    override suspend fun search(
                        query: String,
                        continuation: String?,
                    ): JSONObject = JSONObject()

                    override suspend fun player(videoId: String): JSONObject = responses.removeAt(0).getOrThrow()

                    override suspend fun next(
                        videoId: String,
                        continuation: String?,
                    ): JSONObject = JSONObject()
                }
            val repository = VideoRepositoryImpl(client, FakeAccountRepository())

            val stream = repository.videoDetails("player_video", 720).getOrThrow().streams.singleOrNull()

            assertTrue(stream is PlaybackSource.Progressive)
            assertEquals("https://googlevideo.test/fresh-720", (stream as PlaybackSource.Progressive).url)
            assertTrue(responses.isEmpty())
        }

    @Test
    fun videoDetails_keepsAllParserAudioTracksForMergedSource() =
        runBlocking {
            val player = fixture("player.json")
            player.getJSONObject("streamingData").remove("formats")
            val client = FakeClient(playerJson = player)

            val result = VideoRepositoryImpl(client, FakeAccountRepository()).videoDetails("player_video", null)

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

            val result = VideoRepositoryImpl(client, FakeAccountRepository()).videoDetails("player_video", 360)

            val stream = result.getOrThrow().streams.singleOrNull()
            assertTrue(stream is PlaybackSource.Progressive)
            assertEquals(360, (stream as PlaybackSource.Progressive).height)
        }

    @Test
    fun videoDetails_includesRelatedFromNext() =
        runBlocking {
            val client =
                FakeClient(
                    playerJson = fixture("player.json"),
                    nextJson = fixture("next_related.json"),
                )
            val repository = VideoRepositoryImpl(client, FakeAccountRepository())

            val result = repository.videoDetails("player_video", null)

            assertTrue(result.isSuccess)
            val details = result.getOrThrow()
            assertEquals("player_video", details.video.id)
            assertEquals(
                listOf("related_one", "next_alpha", "next_beta", "next_gamma", "legacy_delta"),
                details.related.map { it.id },
            )
            assertEquals(listOf("player_video"), client.playerIds)
            assertEquals(listOf("player_video"), client.nextIds)
        }

    @Test
    fun videoDetails_withoutRelated_skipsNextRead() =
        runBlocking {
            val client =
                FakeClient(
                    playerJson = fixture("player.json"),
                    nextJson = fixture("next_related.json"),
                )
            val repository = VideoRepositoryImpl(client, FakeAccountRepository())

            val result = repository.videoDetails("player_video", null, AppSettings(), includeRelated = false)

            assertTrue(result.isSuccess)
            val details = result.getOrThrow()
            assertEquals("player_video", details.video.id)
            assertTrue(details.streams.isNotEmpty())
            assertEquals(listOf("player_video"), client.playerIds)
            assertEquals(emptyList<String>(), client.nextIds)
        }

    @Test
    fun videoDetails_succeedsWhenNextFails() =
        runBlocking {
            // The live player payload has no legacy related renderer keys.
            val player = fixture("player.json")
            player.remove("contents")
            val client = FakeClient(playerJson = player, nextFailures = 1)
            val repository = VideoRepositoryImpl(client, FakeAccountRepository())

            val result = repository.videoDetails("player_video", null)

            assertTrue(result.isSuccess)
            val details = result.getOrThrow()
            assertEquals("player_video", details.video.id)
            assertEquals("Тестове відео", details.video.title)
            assertTrue("a failing next read leaves related empty", details.related.isEmpty())
            assertTrue(details.streams.isNotEmpty())
            assertEquals(listOf("player_video"), client.playerIds)
            assertEquals(listOf("player_video"), client.nextIds)
        }

    @Test
    fun searchReturnsFeedFromSearchEndpoint() =
        runBlocking {
            val client = FakeClient(searchJson = fixture("browse_mixed.json"))

            val result = VideoRepositoryImpl(client, FakeAccountRepository()).search("музика", "NEXT")

            assertTrue(result.isSuccess)
            val page = result.getOrThrow()
            assertEquals(listOf("vid_alpha", "vid_beta"), page.items.map { it.id })
            assertEquals("NEXT_PAGE_TOKEN", page.continuation)
            assertEquals(listOf("музика" to "NEXT"), client.searchCalls)
            assertTrue(client.browseCalls.isEmpty())
        }

    @Test
    fun suggestionsReturnsStrings() =
        runBlocking {
            val json =
                JSONObject(
                    """
                    {"contents":{"searchSuggestionsRenderer":{"suggestions":[
                      {"searchSuggestionRenderer":{"suggestion":{"runs":[{"text":"музика"}]}}},
                      {"searchSuggestionRenderer":{"suggestion":{"simpleText":"ігри"}}}
                    ]}}}
                    """.trimIndent(),
                )
            val client = FakeClient(searchJson = json)

            val result = VideoRepositoryImpl(client, FakeAccountRepository()).suggestions("муз")

            assertEquals(listOf("музика", "ігри"), result.getOrThrow())
            assertEquals(listOf("муз" to null), client.searchCalls)
            assertTrue(client.browseCalls.isEmpty())
        }

    @Test
    fun videoDetails_settingsOverloadAppliesFormatPreference() =
        runBlocking {
            val player =
                JSONObject(
                    """
                    {"videoDetails":{"videoId":"formats_video","title":"Формати"},"streamingData":{"formats":[
                      {"mimeType":"video/mp4","url":"https://googlevideo.test/mp4-720","height":720,"qualityLabel":"720p"},
                      {"mimeType":"video/webm","url":"https://googlevideo.test/webm-720","height":720,"qualityLabel":"720p"}
                    ]}}
                    """.trimIndent(),
                )
            val client = FakeClient(playerJson = player)
            val repository = VideoRepositoryImpl(client, FakeAccountRepository())

            val webm =
                repository
                    .videoDetails("formats_video", 720, AppSettings(videoFormat = MediaFormat.WEBM))
                    .getOrThrow()
                    .streams
                    .singleOrNull()
            val mp4 =
                repository
                    .videoDetails("formats_video", 720, AppSettings(videoFormat = MediaFormat.MP4))
                    .getOrThrow()
                    .streams
                    .singleOrNull()
            val legacy = repository.videoDetails("formats_video", 720).getOrThrow().streams.singleOrNull()

            assertTrue(webm is PlaybackSource.Progressive)
            assertEquals("https://googlevideo.test/webm-720", (webm as PlaybackSource.Progressive).url)
            assertTrue(mp4 is PlaybackSource.Progressive)
            assertEquals("https://googlevideo.test/mp4-720", (mp4 as PlaybackSource.Progressive).url)
            assertEquals("https://googlevideo.test/webm-720", (legacy as PlaybackSource.Progressive).url)
            assertEquals(listOf("formats_video", "formats_video", "formats_video"), client.playerIds)
        }

    private fun shortsJson(videoId: String) =
        JSONObject(
            """
            {
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              {
                                "itemSectionRenderer": {
                                  "contents": [
                                    {
                                      "reelItemRenderer": {
                                        "videoId": "$videoId",
                                        "headline": {"simpleText": "Свіже"},
                                        "ownerText": {"simpleText": "Автор"},
                                        "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.test/$videoId/oar.jpg"}]},
                                        "lengthSeconds": "20"
                                      }
                                    }
                                  ]
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        )

    private fun fixture(name: String): JSONObject {
        val resource =
            requireNotNull(javaClass.getResource("/fixtures/$name")) { "Missing fixture $name" }
        return JSONObject(resource.readText())
    }

    private class FakeClient(
        private val browseJson: JSONObject = JSONObject(),
        private val searchJson: JSONObject = JSONObject(),
        private val searchJsonByQuery: Map<String, JSONObject> = emptyMap(),
        private val playerJson: JSONObject = JSONObject(),
        private val nextJson: JSONObject = JSONObject(),
        private val browseFailures: Int = 0,
        private val playerFailures: Int = 0,
        private val nextFailures: Int = 0,
    ) : InnerTubeClient() {
        val browseCalls = mutableListOf<Pair<String, String?>>()
        val searchCalls = mutableListOf<Pair<String, String?>>()
        val playerIds = mutableListOf<String>()
        val nextIds = mutableListOf<String>()

        override suspend fun browse(
            browseId: String,
            continuation: String?,
        ): JSONObject {
            browseCalls += browseId to continuation
            if (browseCalls.size <= browseFailures) throw IOException("HTTP 403")
            return browseJson
        }

        override suspend fun search(
            query: String,
            continuation: String?,
        ): JSONObject {
            searchCalls += query to continuation
            return searchJsonByQuery[query] ?: searchJson
        }

        override suspend fun player(videoId: String): JSONObject {
            playerIds += videoId
            if (playerIds.size <= playerFailures) throw IOException("HTTP 403")
            return playerJson
        }

        override suspend fun next(
            videoId: String,
            continuation: String?,
        ): JSONObject {
            nextIds += videoId
            if (nextIds.size <= nextFailures) throw IOException("HTTP 403")
            return nextJson
        }
    }
}
