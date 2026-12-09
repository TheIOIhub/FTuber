package com.theioihub.ftuber.data.parser

import com.theioihub.ftuber.domain.model.MediaFormat
import com.theioihub.ftuber.domain.model.PlaybackSource
import com.theioihub.ftuber.domain.util.Formatters
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RendererParserTest {
    @Test
    fun parseHome_skipsUnknownAndAdRenderers() {
        val page = RendererParser.parseHome(fixture("browse_mixed.json"))

        assertEquals(listOf("vid_alpha", "vid_beta"), page.items.map { it.id })
        assertEquals("Перше відео", page.items.first().title)
        assertEquals("Канал А", page.items.first().channelName)
        assertEquals("UC_A", page.items.first().channelId)
        assertEquals(201_000L, page.items.first().durationMillis)
        assertEquals("NEXT_PAGE_TOKEN", page.continuation)
    }

    @Test
    fun parseHome_readsCompactVideoRenderers() {
        val page = RendererParser.parseHome(fixture("browse_compact.json"))

        assertEquals(listOf("compact_one", "compact_live"), page.items.map { it.id })
        val first = page.items[0]
        assertEquals("Компактне відео", first.title)
        assertEquals("Канал Компакт", first.channelName)
        assertEquals("UC_COMPACT", first.channelId)
        assertEquals("4,9 тисячі переглядів", first.viewCountText)
        assertEquals("2 дні тому", first.publishedText)
        assertEquals(754_000L, first.durationMillis)
        assertEquals("https://i.ytimg.test/compact_one/hqdefault.jpg", first.thumbnailUrl)
        assertEquals("https://i.ytimg.test/UC_COMPACT/avatar.jpg", first.channelAvatarUrl)
        assertFalse(first.isLive)

        val live = page.items[1]
        assertEquals("Прямий ефір", live.title)
        assertEquals("Канал Ефір", live.channelName)
        assertEquals("1 205 переглядів", live.viewCountText)
        assertEquals(0L, live.durationMillis)
        assertTrue(live.isLive)
        assertEquals("COMPACT_NEXT", page.continuation)
    }

    @Test
    fun parseSearch_mapsVideoRenderers() {
        val page = RendererParser.parseSearch(fixture("browse_mixed.json"))

        assertEquals(listOf("vid_alpha", "vid_beta"), page.items.map { it.id })
        assertEquals("Перше відео", page.items.first().title)
        assertEquals("Канал А", page.items.first().channelName)
        assertEquals("NEXT_PAGE_TOKEN", page.continuation)
    }

    @Test
    fun parseChannel_readsHeaderAndUploadsAndContinuation() {
        val details = RendererParser.parseChannel(fixture("channel.json"))

        assertEquals("UC_STEP", details.info.id)
        assertEquals("Канал «Степ»", details.info.name)
        assertEquals("12 тисяч підписників", details.info.subscriberCountText)
        assertEquals("Відео про спорт та природу", details.info.description)
        assertEquals("https://i.ytimg.test/UC_STEP/avatar.jpg", details.info.avatarUrl)
        assertEquals(listOf("channel_one", "channel_two"), details.videos.map { it.id })
        assertEquals("Перше відео каналу", details.videos.first().title)
        assertEquals("https://i.ytimg.test/channel_one/hqdefault.jpg", details.videos.first().thumbnailUrl)
        assertEquals("CHANNEL_NEXT", details.continuation)
    }

    /** ANDROID_VR channel browse uses a c4 header and compact video tiles. */
    @Test
    fun parseChannel_readsC4TabbedHeader() {
        val json =
            JSONObject(
                """
                {
                  "header": {
                    "c4TabbedHeaderRenderer": {
                      "channelId": "UC_C4",
                      "title": "Канал C4",
                      "avatar": {"thumbnails": [
                        {"url": "https://i.ytimg.test/UC_C4/avatar.jpg"}
                      ]},
                      "subscriberCountText": {"runs": [{"text": "1,2 тисячі підписників"}]}
                    }
                  },
                  "contents": {
                    "singleColumnBrowseResultsRenderer": {
                      "tabs": [{"tabRenderer": {"content": {"sectionListRenderer": {
                        "contents": [{"itemSectionRenderer": {"contents": [
                          {"compactVideoRenderer": {
                            "videoId": "c4_video",
                            "title": {"simpleText": "Відео C4"},
                            "authorId": "UC_C4"
                          }}
                        ]}}]
                      }}}}]
                    }
                  }
                }
                """.trimIndent(),
            )

        val details = RendererParser.parseChannel(json)

        assertEquals("UC_C4", details.info.id)
        assertEquals("Канал C4", details.info.name)
        assertEquals("1,2 тисячі підписників", details.info.subscriberCountText)
        assertEquals("https://i.ytimg.test/UC_C4/avatar.jpg", details.info.avatarUrl)
        assertEquals(null, details.info.description)
        assertEquals(listOf("c4_video"), details.videos.map { it.id })
    }

    @Test
    fun parseChannel_prefersVideosTabReloadContinuation() {
        val json =
            JSONObject(
                """
                {"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[
                  {"tabRenderer":{"endpoint":{"browseEndpoint":{"params":"other"}},
                    "content":{"sectionListRenderer":{"continuations":[
                      {"reloadContinuationData":{"continuation":"HOME_RELOAD"}}]}}}},
                  {"tabRenderer":{"endpoint":{"browseEndpoint":{"params":"EgZ2aWRlb3PyBgQKAjoA"}},
                    "content":{"sectionListRenderer":{"continuations":[
                      {"reloadContinuationData":{"continuation":"VIDEOS_RELOAD"}}]}}}}
                ]}}}
                """.trimIndent(),
            )

        assertEquals("VIDEOS_RELOAD", RendererParser.parseChannel(json).continuation)
    }

    @Test
    fun parseChannel_readsNextContinuationFromContinuationPage() {
        val json =
            JSONObject(
                """
                {"contents":{"sectionListRenderer":{"continuations":[
                  {"nextContinuationData":{"continuation":"NEXT_PAGE"}}]}}}
                """.trimIndent(),
            )

        assertEquals("NEXT_PAGE", RendererParser.parseChannel(json).continuation)
    }

    @Test
    fun parseChannel_prefersVideosTabOverUnrelatedContinuation() {
        val json = fixture("channel_competing_continuations.json")

        // The generic token is real and present, but belongs to another shelf.
        assertEquals("FEATURED_SHELF_TOKEN", RendererParser.extractContinuation(json))
        val details = RendererParser.parseChannel(json)
        assertEquals("UC_STEP", details.info.id)
        assertEquals("Канал", details.info.name)
        assertEquals(listOf("upload_one"), details.videos.map { it.id })
        assertEquals("VIDEOS_TAB_TOKEN", details.continuation)
    }

    /** TV browse feeds keep the id in a watch/reel endpoint or `contentId`. */
    @Test
    fun parseAccountFeed_readsObservedRenderers() {
        val page = RendererParser.parseAccountFeed(fixture("account_feed_observed.json"))

        assertEquals(listOf("obs_watch", "obs_reel"), page.items.map { it.id })
        val watch = page.items[0]
        assertEquals("Переглянуте відео", watch.title)
        assertEquals("Канал А", watch.channelName)
        assertEquals(754_000L, watch.durationMillis)
        assertEquals("1 234 перегляди", watch.viewCountText)
        assertEquals("https://i.ytimg.test/obs_watch/hqdefault.jpg", watch.thumbnailUrl)
        assertEquals("Коротке з історії", page.items[1].title)
        assertEquals("OBSERVED_NEXT", page.continuation)
    }

    @Test
    fun parseAccountFeed_skipsNonVideoTiles() {
        val page = RendererParser.parseAccountFeed(fixture("account_feed_non_video_tiles.json"))

        assertEquals(listOf("video_ok", "reel_ok", "endpoint_ok"), page.items.map { it.id })
    }

    /** A menu's contentId belongs to the menu item, not to the video tile. */
    @Test
    fun parseAccountFeed_ignoresMenuOnlyContentId() {
        val page = RendererParser.parseAccountFeed(fixture("account_feed_menu_only_id.json"))

        assertTrue("menu-only contentId must not become a video id", page.items.isEmpty())
    }

    @Test
    fun parseShorts_readsReelItems() {
        val page = RendererParser.parseShorts(fixture("shorts.json"))

        assertEquals(listOf("short_a", "short_b"), page.items.map { it.id })
        assertEquals("Коротке відео А", page.items.first().title)
        assertEquals("Автор А", page.items.first().channelName)
        assertEquals(45_000L, page.items.first().durationMillis)
        assertEquals(95_000L, page.items.last().durationMillis)
        assertEquals("CONTINUE_SHORTS", page.continuation)
    }

    @Test
    fun parseShorts_dropsLiveAndOutOfRangeClips() {
        val json =
            JSONObject(
                """
                {
                  "contents": {
                    "sectionListRenderer": {
                      "contents": [
                        {"reelItemRenderer": {"videoId": "ok", "headline": {"simpleText": "Нормальне"},
                          "approxDurationMs": "1000"}},
                        {"reelItemRenderer": {"videoId": "live", "headline": {"simpleText": "Ефір"},
                          "approxDurationMs": "5000", "badges": [
                            {"metadataBadgeRenderer": {"style": "LIVE", "label": "LIVE"}}
                          ]}},
                        {"reelItemRenderer": {"videoId": "too_long", "headline": {"simpleText": "Довге"},
                          "approxDurationMs": "181000"}},
                        {"reelItemRenderer": {"videoId": "zero", "headline": {"simpleText": "Порожнє"},
                          "approxDurationMs": "0"}}
                      ]
                    }
                  }
                }
                """.trimIndent(),
            )

        assertEquals(listOf("ok"), RendererParser.parseShorts(json).items.map { it.id })
    }

    @Test
    fun parseVideoDetails_mapsPlayerFixture() {
        val details = RendererParser.parseVideoDetails(fixture("player.json"))

        assertEquals("player_video", details.video.id)
        assertEquals("Тестове відео", details.video.title)
        assertEquals("UC_PLAYER", details.video.channelId)
        assertEquals(600_000L, details.video.durationMillis)
        assertEquals("Опис тестового відео", details.description)
        assertTrue(details.streams.firstOrNull() is PlaybackSource.Progressive)
        assertEquals(listOf("related_one"), details.related.map { it.id })
    }

    @Test
    fun parseRelated_readsLockupViewModelShape() {
        val related = RendererParser.parseRelated(fixture("next_related.json"))

        assertEquals(
            listOf("next_alpha", "next_beta", "next_gamma", "legacy_delta"),
            related.map { it.id },
        )
        val first = related[0]
        assertEquals("Синтетичний ролик А", first.title)
        assertEquals("Канал Синт А", first.channelName)
        assertEquals("UC_NEXT_A", first.channelId)
        assertEquals("https://i.ytimg.test/next_alpha/168.jpg", first.thumbnailUrl)
        assertEquals(201_000L, first.durationMillis)

        val second = related[1]
        assertEquals("Синтетичний ролик Б", second.title)
        assertEquals("Канал Синт Б", second.channelName)
        assertEquals("UC_NEXT_B", second.channelId)
        assertEquals("https://i.ytimg.test/next_beta/176.jpg", second.thumbnailUrl)
        assertEquals(754_000L, second.durationMillis)

        // A watch?v= drag-and-drop URL is enough; missing fields stay blank.
        assertEquals("", related[2].title)
        assertEquals("", related[2].thumbnailUrl)
        assertEquals("Легасі відео", related[3].title)
        assertEquals(
            "legacy renderers must keep their thumbnail too",
            "https://i.ytimg.test/legacy_delta/hq.jpg",
            related[3].thumbnailUrl,
        )
        assertTrue(RendererParser.parseRelated(JSONObject()).isEmpty())
    }

    @Test
    fun extractStreams_prefersProgressive_thenMerged_thenHls() {
        val json = fixture("player.json")

        val progressive = RendererParser.extractStreams(json, null).singleOrNull()
        assertTrue(progressive is PlaybackSource.Progressive)
        assertEquals("https://googlevideo.test/progressive-720", (progressive as PlaybackSource.Progressive).url)

        json.getJSONObject("streamingData").remove("formats")
        val merged = RendererParser.extractStreams(json, null).singleOrNull()
        assertTrue(merged is PlaybackSource.Merged)
        assertEquals("https://googlevideo.test/video-720", (merged as PlaybackSource.Merged).videoUrl)

        val audioOnly = JSONArray()
        val adaptive = json.getJSONObject("streamingData").getJSONArray("adaptiveFormats")
        for (index in 0 until adaptive.length()) {
            val format = adaptive.getJSONObject(index)
            if (format.optString("mimeType").startsWith("audio/")) audioOnly.put(format)
        }
        json.getJSONObject("streamingData").put("adaptiveFormats", audioOnly)
        assertEquals(
            PlaybackSource.Hls("https://googlevideo.test/master.m3u8"),
            RendererParser.extractStreams(json, null).singleOrNull(),
        )
        assertTrue(RendererParser.extractStreams(JSONObject(), null).isEmpty())
    }

    @Test
    fun extractStreams_honoursMaxHeight() {
        val cappedProgressive = RendererParser.extractStreams(fixture("player.json"), 360).singleOrNull()
        assertTrue(cappedProgressive is PlaybackSource.Progressive)
        assertEquals(360, (cappedProgressive as PlaybackSource.Progressive).height)
        assertEquals("https://googlevideo.test/progressive-360", cappedProgressive.url)

        val json = fixture("player.json")
        json.getJSONObject("streamingData").remove("formats")
        val cappedMerged = RendererParser.extractStreams(json, 360).singleOrNull()
        assertTrue(cappedMerged is PlaybackSource.Merged)
        assertEquals("https://googlevideo.test/video-360", (cappedMerged as PlaybackSource.Merged).videoUrl)
        assertEquals(360, (cappedMerged as PlaybackSource.Merged).height)

        assertTrue(RendererParser.extractStreams(json, 144).singleOrNull() is PlaybackSource.Hls)
    }

    @Test
    fun extractStreams_capAboveProgressiveCeilingChoosesAdaptive() {
        val json = fixture("player.json")
        // A progressive source is present, but it stops at 720p.
        json.getJSONObject("streamingData").getJSONArray("adaptiveFormats").put(
            JSONObject(
                """
                {"mimeType":"video/mp4","url":"https://googlevideo.test/video-2160",
                 "height":2160,"qualityLabel":"2160p","bitrate":12000000}
                """.trimIndent(),
            ),
        )

        val source = RendererParser.extractStreams(json, 2160).singleOrNull()

        assertTrue("2160p must come from the adaptive array", source is PlaybackSource.Merged)
        val merged = source as PlaybackSource.Merged
        assertEquals("https://googlevideo.test/video-2160", merged.videoUrl)
        assertEquals(2160, merged.height)
        val capped = RendererParser.extractStreams(fixture("player.json"), 720).singleOrNull()
        assertTrue("low caps still use the progressive fallback", capped is PlaybackSource.Progressive)
        assertEquals("https://googlevideo.test/progressive-720", (capped as PlaybackSource.Progressive).url)
        assertEquals(listOf("uk", "en", "de"), merged.audioTracks.map { it.languageCode })
        assertEquals(
            listOf("Українська", "Англійська", "Німецька"),
            merged.audioTracks.map { Formatters.audioTrackLabel(it) },
        )
    }

    @Test
    fun preferredStream_autoPrefersProgressiveWhenAdaptiveTaller() {
        val json =
            JSONObject(
                """
                {"streamingData":{
                  "formats":[
                    {"mimeType":"video/mp4","url":"https://googlevideo.test/progressive-360",
                     "height":360,"qualityLabel":"360p"}
                  ],
                  "adaptiveFormats":[
                    {"mimeType":"video/mp4","url":"https://googlevideo.test/video-1080",
                     "height":1080,"qualityLabel":"1080p"},
                    {"mimeType":"audio/mp4","url":"https://googlevideo.test/audio-uk",
                     "audioTrack":{"languageCode":"uk","name":{"simpleText":"Українська"}}}
                  ]
                }}
                """.trimIndent(),
            )

        val source = RendererParser.extractStreams(json, null).singleOrNull()

        assertTrue("Авто must not fall into the 403-ing adaptive URL", source is PlaybackSource.Progressive)
        val progressive = source as PlaybackSource.Progressive
        assertEquals("https://googlevideo.test/progressive-360", progressive.url)
        assertEquals(360, progressive.height)
    }

    @Test
    fun preferredStream_lowCapPrefersProgressive() {
        val json =
            JSONObject(
                """
                {"streamingData":{
                  "formats":[
                    {"mimeType":"video/mp4","url":"https://googlevideo.test/progressive-360",
                     "height":360,"qualityLabel":"360p"}
                  ],
                  "adaptiveFormats":[
                    {"mimeType":"video/mp4","url":"https://googlevideo.test/video-720",
                     "height":720,"qualityLabel":"720p"},
                    {"mimeType":"audio/mp4","url":"https://googlevideo.test/audio-uk",
                     "audioTrack":{"languageCode":"uk","name":{"simpleText":"Українська"}}}
                  ]
                }}
                """.trimIndent(),
            )

        val source = RendererParser.extractStreams(json, 480).singleOrNull()

        assertTrue("a cap below the adaptive rung must stay on progressive", source is PlaybackSource.Progressive)
        val progressive = source as PlaybackSource.Progressive
        assertEquals("https://googlevideo.test/progressive-360", progressive.url)
        assertEquals(360, progressive.height)
    }

    @Test
    fun extractStreams_collectsAllAudioTracks() {
        val json = fixture("player.json")
        json.getJSONObject("streamingData").remove("formats")
        val merged = RendererParser.extractStreams(json, null).singleOrNull() as PlaybackSource.Merged

        assertEquals(listOf("uk", "en", "de"), merged.audioTracks.map { it.languageCode })
        assertEquals("https://googlevideo.test/audio-uk", merged.audioTracks[0].url)
        assertEquals("Українська", merged.audioTracks[0].label)
        assertEquals("audio/webm; codecs=\"opus\"", merged.audioTracks[0].mimeType)
        assertEquals(160_000, merged.audioTracks[0].bitrate)
        assertEquals("https://googlevideo.test/audio-en", merged.audioTracks[1].url)
        assertEquals("Англійська", merged.audioTracks[1].label)
        assertEquals(70_000, merged.audioTracks[1].bitrate)
        assertEquals("https://googlevideo.test/audio-de", merged.audioTracks[2].url)
        assertEquals(null, merged.audioTracks[2].label)
        assertEquals(48_000, merged.audioTracks[2].bitrate)

        assertEquals(
            listOf("Українська", "Англійська", "Німецька"),
            merged.audioTracks.map { Formatters.audioTrackLabel(it) },
        )
        assertTrue(
            merged.audioTracks
                .mapNotNull { it.label }
                .none { it.contains("Аудіодоріжка", ignoreCase = true) || it.contains("Audio track", ignoreCase = true) },
        )

        val progressive = RendererParser.extractStreams(fixture("player.json"), null).singleOrNull()
        assertTrue(progressive is PlaybackSource.Progressive)
    }

    @Test
    fun extractStreams_liveAudioTrackIdsMapToUkrainianLanguageNames() {
        val json =
            JSONObject(
                """
                {"streamingData":{"adaptiveFormats":[
                  {"mimeType":"video/mp4","url":"https://googlevideo.test/video-240","height":240,"qualityLabel":"240p"},
                  {"mimeType":"audio/mp4","url":"https://googlevideo.test/audio-en","audioTrack":{"id":"en-US.10","displayName":"English (US)"}},
                  {"mimeType":"audio/mp4","url":"https://googlevideo.test/audio-ru","audioTrack":{"id":"ru.4","displayName":"Russian"}}
                ]}}
                """.trimIndent(),
            )

        val merged = RendererParser.extractStreams(json, null).singleOrNull() as PlaybackSource.Merged

        assertEquals(listOf("en", "ru"), merged.audioTracks.map { it.languageCode })
        assertEquals(
            listOf("Англійська", "Російська"),
            merged.audioTracks.map { Formatters.audioTrackLabel(it) },
        )
    }

    @Test
    fun malformedPayloads_returnEmptyPagesAndLists() {
        val malformed = JSONObject("{\"contents\": 42, \"streamingData\": \"broken\"}")

        assertNotNull(RendererParser.parseHome(malformed).items)
        assertTrue(RendererParser.parseHome(malformed).items.isEmpty())
        assertTrue(RendererParser.parseShorts(malformed).items.isEmpty())
        assertTrue(RendererParser.extractStreams(malformed, null).isEmpty())
        assertTrue(RendererParser.extractContinuation(malformed).isNullOrBlank())
    }

    @Test
    fun prefersSelectedVideoFormatAtEqualHeight() {
        val json =
            JSONObject(
                """
                {"streamingData":{"formats":[
                  {"mimeType":"video/mp4; codecs=\"avc1\"","url":"https://googlevideo.test/mp4-720",
                   "height":720,"qualityLabel":"720p"},
                  {"mimeType":"video/webm; codecs=\"vp9\"","url":"https://googlevideo.test/webm-720",
                   "height":720,"qualityLabel":"720p"}
                ]}}
                """.trimIndent(),
            )

        val webm =
            RendererParser
                .playback(json, 720, MediaFormat.WEBM, MediaFormat.WEBM, false)
                .streams
                .singleOrNull()
        assertTrue(webm is PlaybackSource.Progressive)
        assertEquals("https://googlevideo.test/webm-720", (webm as PlaybackSource.Progressive).url)

        val mp4 =
            RendererParser
                .playback(json, 720, MediaFormat.MP4, MediaFormat.MP4, false)
                .streams
                .singleOrNull()
        assertTrue(mp4 is PlaybackSource.Progressive)
        assertEquals("https://googlevideo.test/mp4-720", (mp4 as PlaybackSource.Progressive).url)
    }

    @Test
    fun formatPreferenceKeepsTheOnlyAvailableRung() {
        val json =
            JSONObject(
                """
                {"streamingData":{"formats":[
                  {"mimeType":"video/mp4; codecs=\"avc1\"","url":"https://googlevideo.test/mp4-360",
                   "height":360,"qualityLabel":"360p"}
                ]}}
                """.trimIndent(),
            )

        val source =
            RendererParser
                .playback(json, 360, MediaFormat.WEBM, MediaFormat.WEBM, false)
                .streams
                .singleOrNull()

        assertTrue("a preferred format with no rung must not discard the only playable rung", source is PlaybackSource.Progressive)
        assertEquals("https://googlevideo.test/mp4-360", (source as PlaybackSource.Progressive).url)
    }

    @Test
    fun playback_preferenceDoesNotOverrideProgressive403Workaround() {
        val json =
            JSONObject(
                """
                {"streamingData":{
                  "formats":[{"mimeType":"video/mp4","url":"https://googlevideo.test/progressive-360",
                    "height":360,"qualityLabel":"360p"}],
                  "adaptiveFormats":[
                    {"mimeType":"video/webm","url":"https://googlevideo.test/video-1080",
                     "height":1080,"qualityLabel":"1080p"},
                    {"mimeType":"audio/webm","url":"https://googlevideo.test/audio-uk",
                     "audioTrack":{"languageCode":"uk"}}
                  ]
                }}
                """.trimIndent(),
            )

        val source =
            RendererParser
                .playback(json, null, MediaFormat.WEBM, MediaFormat.WEBM, false)
                .streams
                .singleOrNull()

        assertTrue("auto must still avoid the 403-ing adaptive URL", source is PlaybackSource.Progressive)
        assertEquals("https://googlevideo.test/progressive-360", (source as PlaybackSource.Progressive).url)
    }

    @Test
    fun prefersSelectedAudioFormat() {
        val json =
            JSONObject(
                """
                {"streamingData":{"adaptiveFormats":[
                  {"mimeType":"video/mp4","url":"https://googlevideo.test/video-720","height":720,"qualityLabel":"720p"},
                  {"mimeType":"audio/webm","url":"https://googlevideo.test/audio-webm","bitrate":128000},
                  {"mimeType":"audio/mp4","url":"https://googlevideo.test/audio-mp4","bitrate":128000}
                ]}}
                """.trimIndent(),
            )

        val mp4 =
            RendererParser
                .playback(json, null, MediaFormat.MP4, MediaFormat.MP4, false)
                .streams
                .singleOrNull() as PlaybackSource.Merged
        // Multiple unlabeled tracks collapse to one default to avoid "Unknown track" spam.
        assertEquals("https://googlevideo.test/audio-mp4", mp4.audioTracks.first().url)
        assertEquals(1, mp4.audioTracks.size)

        val webm =
            RendererParser
                .playback(json, null, MediaFormat.MP4, MediaFormat.WEBM, false)
                .streams
                .singleOrNull() as PlaybackSource.Merged
        assertEquals("https://googlevideo.test/audio-webm", webm.audioTracks.first().url)
        assertEquals(1, webm.audioTracks.size)
    }

    @Test
    fun prefersOriginalAudioTrack() {
        val json =
            JSONObject(
                """
                {"streamingData":{"adaptiveFormats":[
                  {"mimeType":"video/mp4","url":"https://googlevideo.test/video-720","height":720,"qualityLabel":"720p"},
                  {"mimeType":"audio/mp4","url":"https://googlevideo.test/audio-dub","bitrate":128000,
                   "audioTrack":{"languageCode":"en","name":{"simpleText":"English"}},"isDubbed":true},
                  {"mimeType":"audio/mp4","url":"https://googlevideo.test/audio-original","bitrate":128000,
                   "audioTrack":{"languageCode":"uk","name":{"simpleText":"Українська"}},"isOriginal":true}
                ]}}
                """.trimIndent(),
            )

        val default =
            RendererParser
                .playback(json, null, MediaFormat.MP4, MediaFormat.MP4, false)
                .streams
                .singleOrNull() as PlaybackSource.Merged
        assertEquals("https://googlevideo.test/audio-dub", default.audioTracks.first().url)

        val original =
            RendererParser
                .playback(json, null, MediaFormat.MP4, MediaFormat.MP4, true)
                .streams
                .singleOrNull() as PlaybackSource.Merged
        assertEquals("https://googlevideo.test/audio-original", original.audioTracks.first().url)
        assertEquals(2, original.audioTracks.size)

        val originalWinsOverMime =
            RendererParser
                .playback(
                    JSONObject(
                        """
                        {"streamingData":{"adaptiveFormats":[
                          {"mimeType":"video/webm","url":"https://googlevideo.test/video-720","height":720,"qualityLabel":"720p"},
                          {"mimeType":"audio/webm","url":"https://googlevideo.test/audio-dub","bitrate":128000},
                          {"mimeType":"audio/mp4","url":"https://googlevideo.test/audio-original","bitrate":128000,"isOriginal":true}
                        ]}}
                        """.trimIndent(),
                    ),
                    null,
                    MediaFormat.WEBM,
                    MediaFormat.WEBM,
                    true,
                ).streams
                .singleOrNull() as PlaybackSource.Merged
        assertEquals("https://googlevideo.test/audio-original", originalWinsOverMime.audioTracks.first().url)
    }

    @Test
    fun marksAgeRestrictedFromPlayabilityStatus() {
        val template =
            """
            {"videoDetails":{"videoId":"age_video","title":"Відео"},"playabilityStatus":%s}
            """.trimIndent()

        fun playback(status: String) =
            RendererParser
                .playback(JSONObject(template.format(status)), null, MediaFormat.WEBM, MediaFormat.WEBM, false)

        assertTrue(playback("""{"status":"AGE_VERIFICATION_REQUIRED"}""").ageRestricted)
        assertTrue(playback("""{"status":"LOGIN_REQUIRED","reason":"Sign in to confirm your age"}""").ageRestricted)
        assertFalse(playback("""{"status":"OK"}""").ageRestricted)
    }

    @Test
    fun parsesSearchFeed() {
        val json =
            JSONObject(
                """
                {"contents":{"twoColumnSearchResultsRenderer":{"primaryContents":{"sectionListRenderer":{
                  "contents":[{"itemSectionRenderer":{"contents":[
                    {"videoRenderer":{"videoId":"search_one","title":{"runs":[{"text":"Пошукове відео"}]},
                     "ownerText":{"runs":[{"text":"Канал Пошук"}]}}},
                    {"channelRenderer":{"channelId":"UC_IGNORE"}}
                  ]}}],
                  "continuations":[{"continuationItemRenderer":{
                    "continuationEndpoint":{"continuationCommand":{"token":"SEARCH_NEXT"}}}}]
                }}}}}
                """.trimIndent(),
            )

        val page = RendererParser.search(json)

        assertEquals(listOf("search_one"), page.items.map { it.id })
        assertEquals("Пошукове відео", page.items.first().title)
        assertEquals("Канал Пошук", page.items.first().channelName)
        assertEquals("SEARCH_NEXT", page.continuation)
    }

    @Test
    fun parsesSearchSuggestions() {
        val json =
            JSONObject(
                """
                {"contents":{"searchSuggestionsRenderer":{"suggestions":[
                  {"searchSuggestionRenderer":{"suggestion":{"runs":[{"text":"музика"}]}}},
                  {"searchSuggestionRenderer":{"suggestion":{"simpleText":"ігри"}}},
                  {"searchSuggestionRenderer":{"suggestion":{"runs":[{"text":"музика"}]}}}
                ]}}}
                """.trimIndent(),
            )

        assertEquals(listOf("музика", "ігри"), RendererParser.suggestions(json))
        assertTrue(RendererParser.suggestions(JSONObject()).isEmpty())
    }

    private fun fixture(name: String): JSONObject {
        val resource =
            requireNotNull(javaClass.getResource("/fixtures/$name")) { "Missing fixture $name" }
        return JSONObject(resource.readText())
    }
}
