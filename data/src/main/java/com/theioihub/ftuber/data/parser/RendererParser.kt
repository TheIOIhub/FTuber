package com.theioihub.ftuber.data.parser

import com.theioihub.ftuber.domain.model.AudioTrack
import com.theioihub.ftuber.domain.model.ChannelDetails
import com.theioihub.ftuber.domain.model.ChannelInfo
import com.theioihub.ftuber.domain.model.Comment
import com.theioihub.ftuber.domain.model.CommentsPage
import com.theioihub.ftuber.domain.model.FeedPage
import com.theioihub.ftuber.domain.model.MediaFormat
import com.theioihub.ftuber.domain.model.PlaybackSource
import com.theioihub.ftuber.domain.model.Short
import com.theioihub.ftuber.domain.model.ShortEngagement
import com.theioihub.ftuber.domain.model.ShortsPage
import com.theioihub.ftuber.domain.model.Video
import com.theioihub.ftuber.domain.model.VideoDetails
import org.json.JSONArray
import org.json.JSONObject

object RendererParser {
    private val feedRenderers =
        setOf("videoRenderer", "compactVideoRenderer", "reelItemRenderer", "tileRenderer")
    private val relatedRenderers = feedRenderers + "compactVideoRenderer"
    private val notificationRenderers = setOf("notificationRenderer")
    private val relatedNodeKeys =
        setOf("elementRenderer", "lockupViewModel", "videoRenderer", "compactVideoRenderer")
    private val watchUrlVideoId = Regex("""[?&]v=([A-Za-z0-9_-]+)""")
    private val channelHeaderKeys =
        setOf(
            "c4TabbedHeaderRenderer",
            "channelHeaderRenderer",
            "channelHeaderViewModel",
            "channelNameRenderer",
        )
    private val heightLabel = Regex("""(\d+)[pP]""")

    /** Age gates say "confirm your age" / "підтвердьте свій вік" in different locales. */
    private val ageReason = Regex("""(?i)\bage\b|age[- ]restricted|вік|повнолітт|old enough""")
    private const val MIN_SHORT_MILLIS = 1_000L
    private const val MAX_SHORT_MILLIS = 180_000L
    private const val RELATED_THUMBNAIL_MAX_WIDTH = 176

    /** ANDROID_VR marks the channel's Videos tab with this browse params prefix. */
    private const val VIDEOS_TAB_PARAMS = "EgZ2aWRlb3"

    fun parseHome(json: JSONObject): FeedPage =
        runCatching {
            val items = collectRenderers(json, feedRenderers).mapNotNull { videoFrom(it) }
            FeedPage(items = items, continuation = extractContinuation(json))
        }.getOrElse { FeedPage(emptyList(), null) }

    /** Search responses use the same renderer shape as browse feeds. */
    fun parseSearch(json: JSONObject): FeedPage = parseHome(json)

    /** Named alias for the search read; the tolerant walk is shared with browse feeds. */
    fun search(json: JSONObject): FeedPage = parseSearch(json)

    /**
     * Suggestions ride on the already-allowed `search` response, so no extra
     * endpoint is needed. Unknown shapes contribute nothing and duplicates are
     * removed while preserving the server's order.
     */
    fun suggestions(json: JSONObject): List<String> =
        runCatching {
            val found = mutableListOf<String>()
            visit(json) { key, value ->
                if (key == "searchSuggestionsRenderer" && value is JSONObject) collectSuggestions(value, found)
            }
            if (found.isEmpty()) {
                visit(json) { key, value ->
                    if (key in suggestionRendererKeys && value is JSONObject) {
                        addSuggestion(textContent(value, "suggestion", "text", "title", "query"), found)
                    }
                }
            }
            found
        }.getOrDefault(emptyList())

    private val suggestionRendererKeys =
        setOf("searchSuggestionRenderer", "suggestionRenderer", "suggestionViewModel")

    private fun collectSuggestions(
        renderer: JSONObject,
        into: MutableList<String>,
    ) {
        val items = renderer.optJSONArray("suggestions") ?: return
        for (index in 0 until items.length()) {
            when (val item = items.opt(index)) {
                is JSONObject -> {
                    val text =
                        textContent(item, "suggestion", "text", "title", "query")
                            .ifBlank { textContent(item.optJSONObject("searchSuggestionRenderer"), "suggestion", "text") }
                            .ifBlank { textContent(item.optJSONObject("suggestionRenderer"), "suggestion", "text") }
                    addSuggestion(text, into)
                }
                is String -> addSuggestion(item, into)
            }
        }
    }

    private fun addSuggestion(
        text: String,
        into: MutableList<String>,
    ) {
        val value = text.trim()
        if (value.isNotBlank() && value !in into) into += value
    }

    /** History and subscriptions browse feeds reuse the same tolerant renderer walk. */
    fun parseAccountFeed(json: JSONObject): FeedPage = parseHome(json)

    /**
     * Public channel browse pages: the header is read from whatever header
     * renderer the payload carries, uploads use the same tolerant renderer walk,
     * and a missing field stays null/blank instead of being invented.
     */
    fun parseChannel(json: JSONObject): ChannelDetails =
        runCatching {
            val header = findFirst(json, channelHeaderKeys) ?: JSONObject()
            val avatar =
                thumbnailsFrom(header.optJSONObject("thumbnail"))
                    .firstOrNull()
                    .orEmpty()
                    .ifBlank { avatarFrom(header) }
                    .ifBlank { avatarFrom(findFirst(json, setOf("channelThumbnailSupportedRenderers")) ?: JSONObject()) }
            val info =
                ChannelInfo(
                    id =
                        header.optString("channelId")
                            .ifBlank { header.optString("externalId") }
                            .ifBlank {
                                header
                                    .optJSONObject("navigationEndpoint")
                                    ?.optJSONObject("browseEndpoint")
                                    ?.optString("browseId")
                                    .orEmpty()
                            }
                            .ifBlank { channelIdFromNavigation(header) },
                    name = textFrom(header, "title", "name"),
                    subscriberCountText =
                        textFrom(header, "subscriberCountText", "subscriberCount", "subscribersCountText")
                            .takeIf { it.isNotBlank() },
                    description =
                        textFrom(header, "description", "descriptionText", "descriptionBodyText")
                            .takeIf { it.isNotBlank() },
                    avatarUrl = avatar.takeIf { it.isNotBlank() },
                )
            ChannelDetails(
                info = info,
                videos = collectRenderers(json, feedRenderers).mapNotNull { videoFrom(it) },
                continuation = channelContinuation(json),
            )
        }.getOrElse { ChannelDetails(ChannelInfo("", "", null, null, null), emptyList(), null) }

    /** Notifications put the video id inline and use message runs as text. */
    fun parseNotifications(json: JSONObject): List<Video> =
        runCatching {
            collectRenderers(json, notificationRenderers).mapNotNull { renderer ->
                videoFrom(renderer)?.let { video ->
                    video.copy(
                        title =
                            textFrom(renderer, "shortMessage", "title", "headline")
                                .ifBlank { video.title },
                        channelName =
                            textFrom(renderer, "notification", "ownerText", "longBylineText")
                                .ifBlank { video.channelName },
                    )
                }
            }
        }.getOrElse { emptyList() }

    fun parseShorts(json: JSONObject): ShortsPage =
        runCatching {
            val items =
                collectRenderers(json, feedRenderers).mapNotNull { renderer ->
                    if (isLive(renderer)) return@mapNotNull null
                    shortFrom(renderer)?.takeIf { it.durationMillis in MIN_SHORT_MILLIS..MAX_SHORT_MILLIS }
                }
            ShortsPage(items = items, continuation = extractContinuation(json))
        }.getOrElse { ShortsPage(emptyList(), null) }

    /** Settings-aware entry point used by the repository's three-argument read. */
    fun playback(
        json: JSONObject,
        cap: Int?,
        videoFormat: MediaFormat,
        audioFormat: MediaFormat,
        preferOriginalAudio: Boolean,
    ): VideoDetails = details(json, cap, videoFormat, audioFormat, preferOriginalAudio)

    fun parseVideoDetails(
        json: JSONObject,
        maxHeight: Int? = null,
    ): VideoDetails = details(json, maxHeight, null, null, false)

    private fun details(
        json: JSONObject,
        maxHeight: Int?,
        videoFormat: MediaFormat?,
        audioFormat: MediaFormat?,
        preferOriginalAudio: Boolean,
    ): VideoDetails =
        runCatching {
            val details = json.optJSONObject("videoDetails") ?: JSONObject()
            val microformat = details.optJSONObject("microformat")?.optJSONObject("playerMicroformatRenderer")
            val thumbnailUrl = thumbnailsFrom(details.optJSONObject("thumbnail")).lastOrNull().orEmpty()
            val video =
                Video(
                    id = details.optString("videoId").ifBlank { microformat?.optString("videoId").orEmpty() },
                    title = details.optString("title"),
                    channelId = details.optString("channelId").ifBlank { details.optString("authorId") },
                    channelName = details.optString("author"),
                    channelAvatarUrl = avatarFrom(details),
                    durationMillis = durationFrom(details),
                    viewCountText =
                        microformat
                            ?.optString("viewCount")
                            .orEmpty()
                            .ifBlank { details.optString("viewCount") },
                    publishedText = microformat?.optString("publishDate").orEmpty(),
                    isLive = isLive(details),
                    thumbnailUrl = thumbnailUrl,
                )
            val description =
                details
                    .optString("shortDescription")
                    .ifBlank { textFrom(microformat, "description") }
            VideoDetails(
                video = video,
                description = description,
                streams = extractStreams(json, maxHeight, videoFormat, audioFormat, preferOriginalAudio),
                related = collectRenderers(json, relatedRenderers).mapNotNull { videoFrom(it) },
                ageRestricted = ageRestricted(json),
            )
        }.getOrElse { VideoDetails(emptyVideo, "", emptyList(), emptyList()) }

    /**
     * Only an explicit verification requirement or an age-worded login wall is
     * an age gate; an ordinary sign-in prompt must not hide the player.
     */
    private fun ageRestricted(json: JSONObject): Boolean {
        val status = json.optJSONObject("playabilityStatus") ?: return false
        val code = status.optString("status")
        if (code.equals("AGE_VERIFICATION_REQUIRED", ignoreCase = true)) return true
        if (!code.equals("LOGIN_REQUIRED", ignoreCase = true)) return false
        val errorMessage = status.optJSONObject("errorScreen")?.optJSONObject("playerErrorMessageRenderer")
        val reason =
            status
                .optString("reason")
                .ifBlank { status.optString("reasonText") }
                .ifBlank { errorMessage?.let { textFrom(it, "reason", "subreason") }.orEmpty() }
        return ageReason.containsMatchIn(reason)
    }

    /**
     * Watch-page related videos moved from the player's `videoRenderer` keys to
     * `elementRenderer`/`lockupViewModel` nodes in the `next` response. The walk
     * is tolerant: unknown shapes contribute nothing, a node without an id is
     * skipped, duplicates are removed, and absent fields stay blank.
     */
    fun parseRelated(json: JSONObject): List<Video> =
        runCatching {
            val nodes = mutableListOf<JSONObject>()
            visit(json) { key, value ->
                if (key in relatedNodeKeys && value is JSONObject) nodes += value
            }
            nodes.mapNotNull(::relatedFrom).distinctBy { it.id }
        }.getOrDefault(emptyList())

    /**
     * Shorts engagement is split across two responses: the player's reel action
     * bar and metapanel carry the counts and action params, while the watch
     * `next` response carries the like/dislike state. Unknown shapes contribute
     * nothing, and absent fields stay blank/false instead of being invented.
     */
    fun parseEngagement(
        playerJson: JSONObject,
        nextJson: JSONObject = JSONObject(),
    ): ShortEngagement =
        runCatching {
            val actionBar =
                playerJson
                    .optJSONObject("playerOverlay")
                    ?.optJSONObject("reelPlayerOverlayViewModel")
                    ?.optJSONObject("actionBar")
                    ?.optJSONObject("reelActionBarViewModel")
                    ?: JSONObject()
            val playerActions = engagementActions(actionBar)
            var likeCountText = ""
            var commentCountText = ""
            val buttons = actionBar.optJSONArray("buttonViewModels")
            if (buttons != null) {
                for (index in 0 until buttons.length()) {
                    val button = buttons.optJSONObject(index) ?: continue
                    val text = engagementText(button)
                    if (text.isBlank()) continue
                    if (likeCountText.isBlank() && hasAnyKey(button, likeButtonKeys)) likeCountText = text
                    if (commentCountText.isBlank() && hasAnyKey(button, commentButtonKeys)) {
                        commentCountText = text
                    }
                }
            }

            val metapanel =
                findFirst(playerJson, setOf("reelMetapanelViewModel", "reelMetaPanelViewModel")) ?: JSONObject()
            var channelId = ""
            visit(metapanel) { key, value ->
                if (channelId.isBlank() && key == "browseEndpoint" && value is JSONObject) {
                    channelId = value.optString("browseId").takeIf { it.startsWith("UC") }.orEmpty()
                }
            }
            val channelAvatarUrl =
                avatarFrom(metapanel)
                    .ifBlank { thumbnailsFrom(metapanel.optJSONObject("thumbnail")).firstOrNull().orEmpty() }
            val subscribed = isToggled(findFirst(metapanel, subscribeButtonKeys))

            val primaryInfo =
                nextJson
                    .optJSONObject("contents")
                    ?.optJSONObject("twoColumnWatchNextResults")
                    ?.optJSONObject("results")
                    ?.optJSONObject("results")
                    ?.optJSONArray("contents")
                    ?.optJSONObject(0)
                    ?.optJSONObject("videoPrimaryInfoRenderer")
                    ?: findFirst(nextJson, setOf("videoPrimaryInfoRenderer"))
                    ?: JSONObject()
            val nextActions = engagementActions(primaryInfo)
            var nextCommentCount = ""
            val topLevelButtons =
                primaryInfo
                    .optJSONObject("videoActions")
                    ?.optJSONObject("menuRenderer")
                    ?.optJSONArray("topLevelButtons")
            if (topLevelButtons != null) {
                for (index in 0 until topLevelButtons.length()) {
                    val button = topLevelButtons.optJSONObject(index) ?: continue
                    if (hasAnyKey(button, commentEndpointKeys + commentButtonKeys + setOf("commentButton"))) {
                        nextCommentCount = nextCommentCount.ifBlank { engagementText(button) }
                    }
                }
            }
            val segmented = findFirst(primaryInfo, segmentedLikeDislikeKeys)
            val nextLikeCount =
                engagementText(findFirst(primaryInfo, setOf("likeCountEntity"))).ifBlank { engagementText(segmented) }
            val status = likeStatus(primaryInfo)
            val liked = isToggled(findFirst(primaryInfo, likeButtonKeys)) || status.equals("LIKE", ignoreCase = true)
            val disliked =
                isToggled(findFirst(primaryInfo, dislikeButtonKeys)) || status.equals("DISLIKE", ignoreCase = true)
            val (playerLikeParams, playerRemoveLikeParams) = likeParamsOf(playerActions)
            val (nextLikeParams, nextRemoveLikeParams) = likeParamsOf(nextActions)
            val (playerSubscribeParams, playerUnsubscribeParams) = subscriptionParams(playerJson)
            val (nextSubscribeParams, nextUnsubscribeParams) = subscriptionParams(nextJson)

            ShortEngagement(
                likeCountText = likeCountText.ifBlank { nextLikeCount },
                commentCountText = commentCountText.ifBlank { nextCommentCount },
                liked = liked,
                disliked = disliked && !liked,
                subscribed = subscribed,
                likeParams = playerLikeParams.ifBlank { nextLikeParams },
                removeLikeParams = playerRemoveLikeParams.ifBlank { nextRemoveLikeParams },
                dislikeParams =
                    playerActions.dislikes
                        .firstOrNull()
                        .orEmpty()
                        .ifBlank { nextActions.dislikes.firstOrNull().orEmpty() },
                commentParams =
                    playerActions.comments
                        .firstOrNull()
                        .orEmpty()
                        .ifBlank { nextActions.comments.firstOrNull().orEmpty() },
                subscribeParams = playerSubscribeParams.ifBlank { nextSubscribeParams },
                unsubscribeParams = playerUnsubscribeParams.ifBlank { nextUnsubscribeParams },
                channelId = channelId,
                channelAvatarUrl = channelAvatarUrl,
            )
        }.getOrDefault(ShortEngagement())

    private val likeButtonKeys = setOf("likeButtonViewModel", "likeButton", "likeButtonRenderer")
    private val dislikeButtonKeys = setOf("dislikeButtonViewModel", "dislikeButton", "dislikeButtonRenderer")
    private val subscribeButtonKeys = setOf("subscribeButtonViewModel", "subscribeButtonRenderer", "subscribeButton")
    private val segmentedLikeDislikeKeys =
        setOf("segmentedLikeDislikeButtonRenderer", "segmentedLikeDislikeButtonViewModel")
    private val commentButtonKeys = setOf("commentButtonViewModel", "commentButtonRenderer")
    private val commentEndpointKeys =
        setOf("showCommentPanelEndpoint", "showCommentsEndpoint", "commentEndpoint", "continueCommentEndpoint")
    private val engagementTextKeys =
        listOf("likeCountText", "title", "content", "simpleText", "likeCount", "text")
    private val toggledKeys = setOf("isToggled", "subscribed", "isSubscribed")

    private data class EngagementActions(
        val likes: List<String> = emptyList(),
        val removeLike: String = "",
        val dislikes: List<String> = emptyList(),
        val comments: List<String> = emptyList(),
    )

    /** Action params can sit on the renderer or inside an endpoint command. */
    private fun engagementActions(root: JSONObject?): EngagementActions {
        if (root == null) return EngagementActions()
        val likes = mutableListOf<String>()
        val dislikes = mutableListOf<String>()
        val comments = mutableListOf<String>()
        var removeLike = ""
        visit(root) { key, value ->
            when (value) {
                is String ->
                    when (key) {
                        "likeParams" -> addParam(likes, value)
                        "removeLikeParams" -> if (removeLike.isBlank()) removeLike = value.trim()
                        "dislikeParams" -> addParam(dislikes, value)
                    }
                is JSONObject ->
                    when (key) {
                        "likeEndpoint" -> {
                            addParam(likes, value.optString("likeParams"))
                            addParam(likes, value.optString("params"))
                        }
                        "dislikeEndpoint" -> {
                            addParam(dislikes, value.optString("dislikeParams"))
                            addParam(dislikes, value.optString("params"))
                        }
                        in commentEndpointKeys -> addParam(comments, value.optString("params"))
                    }
            }
        }
        return EngagementActions(likes, removeLike, dislikes, comments)
    }

    private fun addParam(
        into: MutableList<String>,
        value: String,
    ) {
        val param = value.trim()
        if (param.isNotBlank() && param !in into) into += param
    }

    private fun likeParamsOf(actions: EngagementActions): Pair<String, String> {
        val like = actions.likes.firstOrNull().orEmpty()
        return like to actions.removeLike.ifBlank { actions.likes.firstOrNull { it != like }.orEmpty() }
    }

    /**
     * Subscribe/unsubscribe tokens sit on the button's tap commands. The modern
     * view-model paths and the legacy `*Endpoints` arrays are both found by key,
     * so an unknown wrapper still yields a token; absent shapes stay blank.
     */
    private fun subscriptionParams(root: JSONObject): Pair<String, String> {
        var subscribe = ""
        var unsubscribe = ""
        visit(root) { key, value ->
            when (key) {
                "subscribeEndpoint" ->
                    if (subscribe.isBlank() && value is JSONObject) subscribe = value.optString("params").trim()
                "unsubscribeEndpoint" ->
                    if (unsubscribe.isBlank() && value is JSONObject) unsubscribe = value.optString("params").trim()
                "onSubscribeEndpoints" -> if (subscribe.isBlank()) subscribe = firstParam(value)
                "onUnsubscribeEndpoints" -> if (unsubscribe.isBlank()) unsubscribe = firstParam(value)
            }
        }
        return subscribe to unsubscribe
    }

    /** First usable `params` token below an endpoint array, tolerant of wrappers. */
    private fun firstParam(value: Any?): String {
        var found = ""
        visit(value) { key, child ->
            if (found.isBlank() && key == "params" && child is String) found = child.trim()
        }
        return found
    }

    /** Counts/titles are wrapped differently per renderer, so take the first usable text. */
    private fun engagementText(root: JSONObject?): String {
        if (root == null) return ""
        val texts = mutableMapOf<String, String>()
        visit(root) { key, value ->
            if (key !in engagementTextKeys || texts.containsKey(key)) return@visit
            val text =
                when (value) {
                    is String -> value
                    is Number -> value.toString()
                    is JSONObject -> textContent(value, "content", "simpleText", "text")
                    else -> ""
                }
            if (text.isNotBlank()) texts[key] = text.trim()
        }
        return engagementTextKeys.firstNotNullOfOrNull { texts[it] }.orEmpty()
    }

    private fun hasAnyKey(
        root: JSONObject,
        keys: Set<String>,
    ): Boolean {
        var found = false
        visit(root) { key, _ -> if (key in keys) found = true }
        return found
    }

    private fun isToggled(root: JSONObject?): Boolean {
        if (root == null) return false
        var toggled = false
        visit(root) { key, value ->
            if (key in toggledKeys && value == true) toggled = true
        }
        return toggled
    }

    private fun likeStatus(root: JSONObject?): String {
        if (root == null) return ""
        var status = ""
        visit(root) { key, value ->
            if (status.isBlank() && key == "likeStatusEntity" && value is JSONObject) {
                status =
                    value
                        .optString("likeStatus")
                        .ifBlank { value.optJSONObject("likeStatusEntity")?.optString("likeStatus").orEmpty() }
            }
        }
        return status
    }

    /**
     * Comment pages arrive as classic `commentRenderer` items, newer
     * `commentViewModel` nodes (often wrapped in an engagement panel), or both.
     * The tolerant walk ignores unknown shapes, dedupes by comment id, keeps
     * absent fields blank and never throws.
     */
    fun parseComments(json: JSONObject): CommentsPage =
        runCatching {
            if (isCommentsDisabled(json)) return CommentsPage(emptyList(), null)
            val nodes = mutableListOf<JSONObject>()
            visit(json) { key, value ->
                if (key in commentNodeKeys && value is JSONObject) nodes += value
            }
            CommentsPage(
                items = nodes.mapNotNull(::commentFrom).distinctBy { it.id },
                continuation = extractContinuation(json),
            )
        }.getOrElse { CommentsPage(emptyList(), null) }

    /**
     * The watch `next` response advertises a comment panel but not the comments
     * themselves. Its continuation token is what opens the thread on a second
     * `next` read — the public equivalent of the clip's `commentParams`.
     */
    fun parseCommentsContinuation(json: JSONObject): String? =
        runCatching {
            var token: String? = null
            visit(json) { key, value ->
                if (token == null && key == "engagementPanelSectionListRenderer" && value is JSONObject) {
                    val id = value.optString("panelIdentifier")
                    if (id.contains("comment", ignoreCase = true)) {
                        visit(value) { innerKey, innerValue ->
                            if (token == null && innerKey == "continuation" && innerValue is String && innerValue.isNotBlank()) {
                                token = innerValue
                            }
                        }
                    }
                }
            }
            token
        }.getOrNull()

    private val commentNodeKeys = setOf("commentRenderer", "commentViewModel")
    private val replyActionEndpointKeys = setOf("createCommentReplyEndpoint", "createReplyEndpoint")

    private fun isCommentsDisabled(json: JSONObject): Boolean {
        var disabled = false
        visit(json) { key, value ->
            if (key == "commentsDisabled" && (value == true || value == "true")) disabled = true
        }
        return disabled
    }

    private fun commentFrom(node: JSONObject): Comment? {
        // Newer payloads wrap the fields in a second `commentViewModel` object.
        val root = node.optJSONObject("commentViewModel") ?: node
        val id = root.optString("commentId").ifBlank { root.optString("id") }
        if (id.isBlank()) return null
        return Comment(
            id = id,
            author = textContent(root, "authorText", "author", "authorName"),
            authorAvatarUrl = commentAvatar(root),
            text = textContent(root, "contentText", "content", "text"),
            publishedText = textContent(root, "publishedTimeText", "publishedTime"),
            likeCountText = textContent(root, "likeCountText", "likeCount"),
            replyCount = commentReplyCount(root),
            replyContinuation = replyContinuationFrom(root),
            createReplyParams = replyActionParamsFrom(root),
        )
    }

    private fun commentAvatar(root: JSONObject): String {
        val legacy = thumbnailsFrom(root.optJSONObject("authorThumbnail")).firstOrNull().orEmpty()
        if (legacy.isNotBlank()) return legacy
        val avatar = root.optJSONObject("avatar") ?: return ""
        val sources =
            avatar.optJSONObject("image")?.optJSONArray("sources")
                ?: avatar.optJSONArray("sources")
                ?: return ""
        return (0 until sources.length()).firstNotNullOfOrNull { index ->
            sources.optJSONObject(index)?.optString("url")?.takeIf { it.isNotBlank() }
        }.orEmpty()
    }

    private fun commentReplyCount(root: JSONObject): Int {
        val direct = root.optInt("replyCount", 0)
        if (direct > 0) return direct
        return textContent(root, "replyCountText", "replyCount").toIntOrNull() ?: 0
    }

    /** A reply continuation is an ordinary `continuationCommand` inside a comment. */
    private fun replyContinuationFrom(root: JSONObject): String? {
        var token: String? = null
        visit(root) { key, value ->
            if (token == null && key == "continuationCommand" && value is JSONObject) {
                token = value.optString("token").takeIf { it.isNotBlank() }
            }
        }
        return token
    }

    /**
     * The reply button's create endpoint carries the action param for
     * `comment/create_comment_reply`. It is distinct from the read token above.
     */
    private fun replyActionParamsFrom(root: JSONObject): String? {
        var params: String? = null
        visit(root) { key, value ->
            if (params == null && key in replyActionEndpointKeys && value is JSONObject) {
                params = value.optString("params").takeIf { it.isNotBlank() }
            }
        }
        return params
    }

    private fun relatedFrom(node: JSONObject): Video? {
        val id = relatedVideoIdFrom(node)
        if (id.isBlank()) return null
        val metadata = findFirst(node, setOf("lockupMetadataViewModel")) ?: node
        val contentMetadata = findFirst(node, setOf("contentMetadataViewModel"))
        return Video(
            id = id,
            title = textContent(metadata, "title").ifBlank { textFrom(node, "title", "headline") },
            channelId = channelIdFromRelated(node, contentMetadata),
            channelName =
                channelFromRows(contentMetadata)
                    .ifBlank {
                        textFrom(node, "ownerText", "longBylineText", "shortBylineText", "headline", "channelName")
                    },
            channelAvatarUrl = avatarFrom(node),
            durationMillis = relatedDuration(node),
            viewCountText = textFrom(node, "viewCountText", "shortViewCountText", "viewCount"),
            publishedText = textFrom(node, "publishedTimeText", "dateText"),
            isLive = isLive(node),
            thumbnailUrl =
                thumbnailUrlFrom(findFirst(node, setOf("thumbnailViewModel")))
                    .ifBlank { thumbnailsFrom(node.optJSONObject("thumbnail")).lastOrNull().orEmpty() },
        )
    }

    private fun relatedVideoIdFrom(node: JSONObject): String {
        // Legacy renderers keep the id on the renderer itself.
        val direct = videoIdFrom(node)
        if (direct.isNotBlank()) return direct
        var id = ""
        visit(node) { key, value ->
            if (id.isBlank() && key == "watchEndpoint" && value is JSONObject) {
                id = value.optString("videoId").ifBlank { id }
            }
            if (id.isBlank() && key == "dragAndDropUrl" && value is String) {
                id = watchUrlVideoId.find(value)?.groupValues?.get(1).orEmpty().ifBlank { id }
            }
        }
        return id
    }

    private fun channelFromRows(contentMetadata: JSONObject?): String {
        val rows = contentMetadata?.optJSONArray("metadataRows") ?: return ""
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val parts = row.optJSONArray("metadataParts")
            if (parts == null) {
                val text = textContent(row, "text")
                if (text.isNotBlank()) return text
                continue
            }
            for (partIndex in 0 until parts.length()) {
                val text = textContent(parts.optJSONObject(partIndex), "text", "content")
                if (text.isNotBlank()) return text
            }
        }
        return ""
    }

    private fun channelIdFromRelated(
        node: JSONObject,
        contentMetadata: JSONObject?,
    ): String {
        val ids = mutableListOf<String>()

        fun collect(root: JSONObject?) {
            if (root == null) return
            visit(root) { key, value ->
                if (key == "browseEndpoint" && value is JSONObject) {
                    val id = value.optString("browseId")
                    if (id.isNotBlank()) ids += id
                }
            }
        }
        collect(contentMetadata)
        collect(node)
        return ids.firstOrNull { it.startsWith("UC") } ?: ids.firstOrNull().orEmpty()
    }

    private fun thumbnailUrlFrom(viewModel: JSONObject?): String {
        val sources =
            viewModel?.optJSONObject("image")?.optJSONArray("sources")
                ?: viewModel?.optJSONArray("sources")
                ?: return ""
        val candidates =
            (0 until sources.length()).mapNotNull { index ->
                val source = sources.optJSONObject(index) ?: return@mapNotNull null
                val url = source.optString("url").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                Triple(url, source.optInt("width", 0), source.optInt("height", 0))
            }
        if (candidates.isEmpty()) return ""
        val bounded =
            candidates.filter { (_, width, height) ->
                width in 1..RELATED_THUMBNAIL_MAX_WIDTH && height in 1..RELATED_THUMBNAIL_MAX_WIDTH
            }
        return bounded
            .maxByOrNull { (_, width, height) -> maxOf(width, height) }
            ?.first
            ?: candidates.minByOrNull { (_, width, height) -> maxOf(width, height) }?.first.orEmpty()
    }

    private fun relatedDuration(node: JSONObject): Long {
        var overlayText = ""
        visit(node) { key, value ->
            if (overlayText.isBlank() &&
                (key == "thumbnailOverlayTimeStatusRenderer" || key == "thumbnailOverlayTimeStatusViewModel") &&
                value is JSONObject
            ) {
                overlayText = textContent(value, "text").ifBlank { textFrom(value, "text") }
            }
        }
        return parseClock(overlayText).takeIf { it > 0L } ?: durationFrom(node)
    }

    private fun textContent(
        obj: JSONObject?,
        vararg keys: String,
    ): String {
        if (obj == null) return ""
        for (key in keys) {
            val value = obj.opt(key) ?: continue
            val text =
                when (value) {
                    is JSONObject ->
                        value
                            .optString("content")
                            .ifBlank { value.optString("simpleText") }
                            .ifBlank {
                                val runs = value.optJSONArray("runs") ?: return@ifBlank ""
                                (0 until runs.length()).joinToString("") { index ->
                                    runs.optJSONObject(index)?.optString("text").orEmpty()
                                }
                            }
                    is String -> value
                    is Number -> value.toString()
                    else -> ""
                }
            if (text.isNotBlank()) return text
        }
        return ""
    }

    fun extractContinuation(json: JSONObject): String? =
        runCatching {
            var token: String? = null
            visit(json) { key, value ->
                if (token == null && key == "continuationItemRenderer" && value is JSONObject) {
                    val command = value.optJSONObject("continuationEndpoint")?.optJSONObject("continuationCommand")
                    val candidate =
                        command
                            ?.optString("token")
                            .orEmpty()
                            .ifBlank { value.optJSONObject("continuationCommand")?.optString("token").orEmpty() }
                    if (candidate.isNotBlank()) token = candidate
                }
            }
            token
        }.getOrNull()

    /**
     * Channel uploads are paginated three ways in the wild: a standard
     * `continuationItemRenderer`, the ANDROID_VR Videos-tab reload token, or a
     * `nextContinuationData` token on a continuation response. The Videos tab is
     * preferred over the other reload tokens (Home/Playlists/About) so load-more
     * never silently re-fetches the first page. A generic `continuationItemRenderer`
     * token is only the final fallback: an unrelated shelf's token must never win
     * over the uploads token found on the Videos tab.
     */
    private fun channelContinuation(json: JSONObject): String? {
        var videosTab: String? = null
        var nextPage: String? = null
        var firstReload: String? = null
        visit(json) { key, value ->
            if (value !is JSONObject) return@visit
            when (key) {
                "nextContinuationData" ->
                    if (nextPage == null) {
                        nextPage = value.optString("continuation").takeIf { it.isNotBlank() }
                    }
                "reloadContinuationData" ->
                    if (firstReload == null) {
                        firstReload = value.optString("continuation").takeIf { it.isNotBlank() }
                    }
                "tabRenderer" -> {
                    val params =
                        value.optJSONObject("endpoint")
                            ?.optJSONObject("browseEndpoint")
                            ?.optString("params")
                            .orEmpty()
                    if (params.contains(VIDEOS_TAB_PARAMS, ignoreCase = true)) {
                        val token =
                            value.optJSONObject("content")
                                ?.optJSONObject("sectionListRenderer")
                                ?.optJSONArray("continuations")
                                ?.optJSONObject(0)
                                ?.optJSONObject("reloadContinuationData")
                                ?.optString("continuation")
                                .orEmpty()
                        if (token.isNotBlank()) videosTab = token
                    }
                }
            }
        }
        return videosTab
            ?: nextPage
            ?: firstReload
            ?: extractContinuation(json)?.takeIf { it.isNotBlank() }
    }

    fun extractStreams(
        json: JSONObject,
        maxHeight: Int?,
    ): List<PlaybackSource> = extractStreams(json, maxHeight, null, null, false)

    private fun extractStreams(
        json: JSONObject,
        maxHeight: Int?,
        videoFormat: MediaFormat?,
        audioFormat: MediaFormat?,
        preferOriginalAudio: Boolean,
    ): List<PlaybackSource> =
        runCatching { preferredStream(json, maxHeight, videoFormat, audioFormat, preferOriginalAudio) }
            .getOrNull()
            ?.let { listOf(it) }
            ?: emptyList()

    private fun preferredStream(
        json: JSONObject,
        maxHeight: Int?,
        videoFormat: MediaFormat?,
        audioFormat: MediaFormat?,
        preferOriginalAudio: Boolean,
    ): PlaybackSource? {
        val streaming = json.optJSONObject("streamingData") ?: return null
        val cap = maxHeight?.takeIf { it > 0 }

        val progressive = bestFormat(streaming.optJSONArray("formats"), cap, videoFormat)
        val progressiveUrl = progressive?.optString("url")?.takeIf { it.isNotBlank() }
        val progressiveHeight = progressive?.let(::heightOf) ?: 0
        val adaptive = streaming.optJSONArray("adaptiveFormats")
        val adaptiveVideo = bestFormat(adaptive, cap, videoFormat)
        val adaptiveUrl = adaptiveVideo?.optString("url")?.takeIf { it.isNotBlank() }
        val adaptiveHeight = adaptiveVideo?.let(::heightOf)
        val merged: PlaybackSource.Merged? =
            if (adaptiveUrl != null && adaptiveHeight != null) {
                PlaybackSource.Merged(
                    videoUrl = adaptiveUrl,
                    audioTracks = audioTracks(adaptive, audioFormat, preferOriginalAudio),
                    height = adaptiveHeight,
                )
            } else {
                null
            }

        // Adaptive googlevideo URLs return 403 on some devices. In Auto (no cap)
        // and whenever the cap is at or below the best progressive rung, the
        // progressive source must win. Only an explicit higher cap opts into the
        // adaptive stream so 1080p/1440p/2160p and their language-named audio
        // tracks stay reachable; with no adaptive URL, progressive is the fallback.
        if (cap != null && cap > progressiveHeight && merged != null) return merged

        if (progressive != null && progressiveUrl != null) {
            return PlaybackSource.Progressive(
                url = progressiveUrl,
                mimeType = progressive.optString("mimeType"),
                height = progressiveHeight,
            )
        }

        // No progressive URL: adaptive is the last video fallback (live sources
        // land here too), then HLS for payloads without a direct media URL.
        if (merged != null) return merged

        val hls =
            streaming
                .optString("hlsManifestUrl")
                .ifBlank { json.optJSONObject("videoDetails")?.optString("hlsManifestUrl").orEmpty() }
        return if (hls.isNotBlank()) PlaybackSource.Hls(hls) else null
    }

    private val emptyVideo =
        Video(
            id = "",
            title = "",
            channelId = "",
            channelName = "",
            channelAvatarUrl = "",
            durationMillis = 0L,
            viewCountText = "",
            publishedText = "",
            isLive = false,
            thumbnailUrl = "",
        )

    private fun collectRenderers(
        root: JSONObject,
        keys: Set<String>,
    ): List<JSONObject> {
        val found = mutableListOf<JSONObject>()
        visit(root) { key, value ->
            if (key in keys && value is JSONObject && videoIdFrom(value).isNotBlank()) {
                found += value
            }
        }
        return found
    }

    /** First object stored under any of [keys], found through the renderer walk. */
    private fun findFirst(
        root: JSONObject,
        keys: Set<String>,
    ): JSONObject? {
        var found: JSONObject? = null
        visit(root) { key, value ->
            if (found == null && key in keys && value is JSONObject) found = value
        }
        return found
    }

    private fun visit(
        value: Any?,
        onKey: (String, Any?) -> Unit,
    ) {
        when (value) {
            is JSONObject ->
                for (key in value.keys()) {
                    val child = value.opt(key)
                    onKey(key, child)
                    visit(child, onKey)
                }
            is JSONArray ->
                for (index in 0 until value.length()) {
                    visit(value.opt(index), onKey)
                }
        }
    }

    /**
     * TV browse feeds no longer put `videoId` on the renderer itself. An explicit
     * watch/reel endpoint is authoritative; a tile's `contentId` is only a video
     * id when the tile is a VIDEO/REEL. Menu items can navigate to unrelated
     * videos, so they are never used as an id source.
     */
    private fun videoIdFrom(renderer: JSONObject): String {
        val direct = renderer.optString("videoId")
        if (direct.isNotBlank()) return direct
        val select = renderer.optJSONObject("onSelectCommand")
        val endpointId =
            listOf(
                select?.optJSONObject("watchEndpoint")?.optString("videoId").orEmpty(),
                select?.optJSONObject("reelWatchEndpoint")?.optString("videoId").orEmpty(),
            ).firstOrNull { it.isNotBlank() }.orEmpty()
        if (endpointId.isNotBlank()) return endpointId
        val contentType = renderer.optString("contentType")
        if (!contentType.equals("VIDEO", ignoreCase = true) &&
            !contentType.equals("REEL", ignoreCase = true)
        ) {
            return ""
        }
        return renderer.optString("contentId")
    }

    private fun videoFrom(renderer: JSONObject): Video? {
        val id = videoIdFrom(renderer)
        if (id.isBlank()) return null
        val tile = renderer.optJSONObject("metadata")?.optJSONObject("tileMetadataRenderer")
        val header = renderer.optJSONObject("header")?.optJSONObject("tileHeaderRenderer")
        val select = renderer.optJSONObject("onSelectCommand")
        val menuCommand = renderer.optJSONObject("onLongPressCommand")?.optJSONObject("showMenuCommand")
        val thumbnail =
            header?.optJSONObject("thumbnail")
                ?: select?.optJSONObject("reelWatchEndpoint")?.optJSONObject("thumbnail")
                ?: select?.optJSONObject("watchEndpoint")?.optJSONObject("thumbnail")
                ?: renderer.optJSONObject("thumbnail")
        val thumbnailUrl = thumbnailsFrom(thumbnail).lastOrNull().orEmpty()
        return Video(
            id = id,
            title = textFrom(tile, "title").ifBlank { textFrom(renderer, "title") },
            channelId =
                renderer
                    .optString("authorId")
                    .ifBlank { renderer.optString("channelId") }
                    .ifBlank { channelIdFromNavigation(renderer) },
            channelName =
                textFrom(renderer, "ownerText", "longBylineText", "shortBylineText", "headline", "channelName")
                    .ifBlank { textFrom(menuCommand, "subtitle") }
                    .ifBlank { tileLine(tile, 1) }
                    .ifBlank { renderer.optString("author") },
            channelAvatarUrl = avatarFrom(renderer),
            durationMillis =
                durationFrom(renderer).takeIf { it > 0 } ?: overlayDuration(header),
            viewCountText =
                textFrom(renderer, "viewCountText", "shortViewCountText", "viewCount")
                    .ifBlank { renderer.optString("viewCount") }
                    .ifBlank { tileLine(tile, 2) },
            publishedText =
                textFrom(renderer, "publishedTimeText", "dateText", "relativeTimeText")
                    .ifBlank { tileLine(tile, 3) },
            isLive = isLive(renderer),
            thumbnailUrl = thumbnailUrl,
        )
    }

    private fun tileLine(
        tile: JSONObject?,
        index: Int,
    ): String {
        val lines = tile?.optJSONArray("lines") ?: return ""
        val line =
            lines
                .optJSONObject(index)
                ?.optJSONObject("lineRenderer")
                ?.optJSONArray("items")
                ?.optJSONObject(0)
                ?: return ""
        val item =
            line.optJSONObject("lineItemRenderer")
                ?: line.optJSONObject("text")?.let { JSONObject().put("text", it) }
                ?: return ""
        return textFrom(item, "text")
    }

    private fun overlayDuration(header: JSONObject?): Long {
        val overlays = header?.optJSONArray("thumbnailOverlays") ?: return 0L
        for (index in 0 until overlays.length()) {
            val status =
                overlays.optJSONObject(index)?.optJSONObject("thumbnailOverlayTimeStatusRenderer") ?: continue
            val parsed = parseClock(textFrom(status, "text"))
            if (parsed > 0L) return parsed
        }
        return 0L
    }

    private fun shortFrom(renderer: JSONObject): Short? {
        val id = videoIdFrom(renderer)
        if (id.isBlank()) return null
        return Short(
            id = id,
            title = textFrom(renderer, "headline", "title"),
            channelName =
                textFrom(renderer, "ownerText", "longBylineText", "shortBylineText", "channelName")
                    .ifBlank { renderer.optString("author") },
            thumbnailUrl = thumbnailsFrom(renderer.optJSONObject("thumbnail")).lastOrNull().orEmpty(),
            durationMillis = durationFrom(renderer),
        )
    }

    private fun channelIdFromNavigation(renderer: JSONObject): String =
        listOf("ownerText", "longBylineText", "shortBylineText")
            .firstNotNullOfOrNull { key ->
                val runs = renderer.optJSONObject(key)?.optJSONArray("runs") ?: return@firstNotNullOfOrNull null
                (0 until runs.length()).firstNotNullOfOrNull { index ->
                    runs
                        .optJSONObject(index)
                        ?.optJSONObject("navigationEndpoint")
                        ?.optJSONObject("browseEndpoint")
                        ?.optString("browseId")
                        ?.takeIf { it.isNotBlank() }
                }
            }.orEmpty()

    private fun avatarFrom(renderer: JSONObject): String {
        val thumbnail =
            renderer
                .optJSONObject("channelThumbnailSupportedRenderers")
                ?.optJSONObject("channelThumbnailWithLinkRenderer")
                ?.optJSONObject("thumbnail")
                ?: renderer.optJSONObject("channelThumbnail")
                ?: renderer.optJSONObject("avatar")
        return thumbnailsFrom(thumbnail).firstOrNull().orEmpty()
    }

    private fun thumbnailsFrom(container: JSONObject?): List<String> {
        val thumbnails = container?.optJSONArray("thumbnails") ?: return emptyList()
        return (0 until thumbnails.length()).mapNotNull { index ->
            thumbnails.optJSONObject(index)?.optString("url")?.takeIf { it.isNotBlank() }
        }
    }

    private fun textFrom(
        obj: JSONObject?,
        vararg keys: String,
    ): String {
        if (obj == null) return ""
        for (key in keys) {
            val value = obj.opt(key) ?: continue
            val text =
                when (value) {
                    is JSONObject ->
                        value.optString("simpleText").ifBlank {
                            val runs = value.optJSONArray("runs") ?: return@ifBlank ""
                            (0 until runs.length()).joinToString("") { index ->
                                runs.optJSONObject(index)?.optString("text").orEmpty()
                            }
                        }
                    is String -> value
                    is Number -> value.toString()
                    else -> ""
                }
            if (text.isNotBlank()) return text
        }
        return ""
    }

    private fun durationFrom(obj: JSONObject?): Long {
        if (obj == null) return 0L
        val approx = obj.optString("approxDurationMs").toLongOrNull() ?: 0L
        if (approx > 0L) return approx
        val seconds = obj.optString("lengthSeconds").toLongOrNull() ?: 0L
        if (seconds > 0L) return seconds * 1_000L
        return parseClock(textFrom(obj, "lengthText"))
    }

    private fun parseClock(text: String): Long {
        val parts = text.trim().split(":")
        if (parts.any { it.toLongOrNull() == null }) return 0L
        return parts.fold(0L) { total, part -> total * 60L + part.toLongOrNull()!! } * 1_000L
    }

    private fun isLive(obj: JSONObject?): Boolean {
        if (obj == null) return false
        if (obj.optBoolean("isLive") || obj.optBoolean("isLiveNow") || obj.optBoolean("isLiveContent")) return true
        val badges = obj.optJSONArray("badges")
        if (badges != null) {
            for (index in 0 until badges.length()) {
                val badge = badges.optJSONObject(index)?.optJSONObject("metadataBadgeRenderer") ?: continue
                val style = badge.optString("style")
                val label = badge.optString("label")
                if (style.equals("LIVE", ignoreCase = true) ||
                    label.contains("LIVE", ignoreCase = true) ||
                    label.contains("в ефірі", ignoreCase = true) ||
                    label.contains("прямий", ignoreCase = true)
                ) {
                    return true
                }
            }
        }
        var live = false
        visit(obj) { key, value ->
            if (key == "thumbnailOverlayTimeStatusRenderer" && value is JSONObject) {
                val style = value.optString("style")
                val label = textFrom(value, "text")
                if (style.equals("LIVE", ignoreCase = true) ||
                    label.contains("LIVE", ignoreCase = true) ||
                    label.contains("в ефірі", ignoreCase = true)
                ) {
                    live = true
                }
            }
        }
        return live
    }

    /**
     * Preferred MIME wins over height, but only among rungs that fit the cap.
     * A preference with no matching rung is a no-op so the only playable stream
     * is never thrown away (the HTTP 403 workaround relies on that fallback).
     */
    private fun bestFormat(
        formats: JSONArray?,
        maxHeight: Int?,
        preferredFormat: MediaFormat? = null,
    ): JSONObject? {
        if (formats == null) return null
        val candidates = mutableListOf<JSONObject>()
        for (index in 0 until formats.length()) {
            val format = formats.optJSONObject(index) ?: continue
            if (format.optString("url").isBlank()) continue
            if (!format.optString("mimeType").startsWith("video/", ignoreCase = true)) continue
            val height = heightOf(format)
            if (maxHeight != null && (height <= 0 || height > maxHeight)) continue
            candidates += format
        }
        if (preferredFormat != null) {
            val prefix = mimePrefix(preferredFormat, "video")
            val matching = candidates.filter { it.optString("mimeType").startsWith(prefix, ignoreCase = true) }
            if (matching.isNotEmpty()) return matching.tallest()
        }
        return candidates.tallest()
    }

    private fun List<JSONObject>.tallest(): JSONObject? =
        fold<JSONObject, JSONObject?>(null) { best, format ->
            if (best == null || heightOf(format) > heightOf(best)) format else best
        }

    private fun mimePrefix(
        format: MediaFormat,
        kind: String,
    ): String = "$kind/${format.name.lowercase()}"

    private fun heightOf(format: JSONObject): Int {
        val direct = format.optInt("height", 0)
        if (direct > 0) return direct
        return heightLabel.find(format.optString("qualityLabel"))?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    private data class AudioCandidate(
        val track: AudioTrack,
        val original: Boolean,
    )

    /**
     * All tracks stay available to the player's own selector; preferences only
     * decide which one is first (the default selection). An absent preferred
     * MIME or original flag never empties the list.
     */
    private fun audioTracks(
        formats: JSONArray?,
        audioFormat: MediaFormat? = null,
        preferOriginalAudio: Boolean = false,
    ): List<AudioTrack> {
        if (formats == null) return emptyList()
        val candidates = mutableListOf<AudioCandidate>()
        for (index in 0 until formats.length()) {
            val format = formats.optJSONObject(index) ?: continue
            val mimeType = format.optString("mimeType")
            if (!mimeType.startsWith("audio/", ignoreCase = true)) continue
            val url = format.optString("url")
            if (url.isBlank()) continue
            val metadata = format.optJSONObject("audioTrack")
            // Live player payloads identify the language in `audioTrack.id`
            // (e.g. "en-US.10", "ru.4") instead of `languageCode`.
            val languageCode =
                metadata
                    ?.optString("languageCode")
                    .orEmpty()
                    .ifBlank { format.optString("languageCode") }
                    .ifBlank { metadata?.optString("id").orEmpty().substringBefore('.').substringBefore('-') }
                    .ifBlank { null }
            val label =
                metadata
                    ?.let { textFrom(it, "name") }
                    .orEmpty()
                    .ifBlank { textFrom(format, "name") }
                    .ifBlank { null }
            val bitrate =
                (metadata?.optString("bitrate") ?: format.optString("bitrate")).toIntOrNull()
                    ?: format.optInt("bitrate", 0).takeIf { it > 0 }
            candidates +=
                AudioCandidate(
                    AudioTrack(
                        url = url,
                        languageCode = languageCode,
                        label = label,
                        mimeType = mimeType,
                        bitrate = bitrate,
                    ),
                    isOriginalAudio(format, metadata),
                )
        }
        // A single stable sort keeps original audio ahead of the MIME preference
        // when both are requested, and preserves the server order for ties.
        val prefix = audioFormat?.let { mimePrefix(it, "audio") }
        val ordered = candidates
            .sortedWith(
                compareByDescending<AudioCandidate> { preferOriginalAudio && it.original }
                    .thenByDescending { prefix == null || it.track.mimeType.startsWith(prefix, ignoreCase = true) },
            ).map { it.track }

        // Deduplicate equivalent tracks (same language+label) coming from different containers/bitrates.
        val distinct = linkedMapOf<String, AudioTrack>()
        for (track in ordered) {
            val lang = track.languageCode?.trim()?.lowercase().orEmpty()
            val label = track.label?.trim()?.lowercase().orEmpty()
            val key = when {
                lang.isNotBlank() || label.isNotBlank() -> "$lang|$label"
                else -> "unknown|${track.url}"
            }
            if (key !in distinct) distinct[key] = track
        }
        var result = distinct.values.toList()
        val labeled = result.filter { !it.languageCode.isNullOrBlank() || !it.label.isNullOrBlank() }
        result = when {
            result.size <= 1 -> result
            labeled.isNotEmpty() -> labeled
            else -> listOf(result.first()) // multiple unlabeled tracks -> show single default
        }
        if (result.isEmpty() && ordered.isNotEmpty()) result = listOf(ordered.first())
        return result
    }

    private fun isOriginalAudio(
        format: JSONObject,
        metadata: JSONObject?,
    ): Boolean {
        val names =
            listOfNotNull(
                metadata?.optString("displayName").takeUnless { it.isNullOrBlank() },
                metadata?.let { textFrom(it, "name") }.takeUnless { it.isNullOrBlank() },
            )
        return format.optBoolean("isOriginal") ||
            format.optBoolean("is_original") ||
            metadata?.optBoolean("isOriginal") == true ||
            metadata?.optBoolean("is_original") == true ||
            format.optString("audioTrackId").equals("original", ignoreCase = true) ||
            metadata?.optString("id").orEmpty().equals("original", ignoreCase = true) ||
            names.any {
                it.contains("original", ignoreCase = true) || it.contains("оригінал", ignoreCase = true)
            }
    }
}
