package com.theioihub.ftuber.ui.settings

import com.theioihub.ftuber.R
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.model.MediaFormat
import com.theioihub.ftuber.domain.model.ThemeMode

/** One rendered preference. Unavailable rows are a distinct type, never a live-looking toggle. */
sealed interface SettingRow {
    val key: String
    val title: String

    data class Toggle(
        override val key: String,
        override val title: String,
        val checked: Boolean,
        val enabled: Boolean = true,
    ) : SettingRow

    data class Choice(
        override val key: String,
        override val title: String,
        val value: String,
        val options: List<String>,
        val enabled: Boolean = true,
    ) : SettingRow

    data class Action(
        override val key: String,
        override val title: String,
        val confirmation: Boolean = false,
        val enabled: Boolean = true,
    ) : SettingRow

    /** Hands a system settings screen off through the ViewModel; never writes a preference. */
    data class IntentAction(
        override val key: String,
        override val title: String,
        val intentAction: String,
    ) : SettingRow

    data class Unavailable(
        override val key: String,
        override val title: String,
    ) : SettingRow
}

/** Explicit availability flag for every row, including the always-disabled [SettingRow.Unavailable]. */
val SettingRow.isEnabled: Boolean
    get() =
        when (this) {
            is SettingRow.Toggle -> enabled
            is SettingRow.Choice -> enabled
            is SettingRow.Action -> enabled
            is SettingRow.IntentAction -> true
            is SettingRow.Unavailable -> false
        }

/**
 * Pure catalog of the six sections. A row is real only when it persists a value
 * the app consumes or triggers a scoped local clear action; every other
 * recon row is emitted as [SettingRow.Unavailable].
 */
object SettingsRows {
    const val VIDEO_AUDIO = "video_audio"
    const val APPEARANCE = "appearance"
    const val HISTORY_CACHE = "history_cache"
    const val CONTENT = "content"
    const val NOTIFICATIONS = "notifications"
    const val DOWNLOAD = "download"

    /** System caption settings handoff: Task 6+ owns the in-app caption surface. */
    const val CAPTION_INTENT = "android.settings.CAPTIONING_SETTINGS"

    val SECTION_KEYS =
        listOf(VIDEO_AUDIO, APPEARANCE, HISTORY_CACHE, CONTENT, NOTIFICATIONS, DOWNLOAD)

    private data class Copy(
        val text: String,
        val res: Int,
    )

    private val TITLES =
        mapOf(
            "default_resolution" to Copy("Роздільна здатність за замовчуванням", R.string.settings_default_resolution),
            "stream_resolution" to Copy("Роздільна здатність спливаючого відео", R.string.settings_stream_resolution),
            "limit_resolution" to Copy("Обмеження роздільності", R.string.settings_limit_resolution),
            "brightness_gesture_side" to Copy("Жест яскравості", R.string.settings_brightness_gesture_side),
            "volume_gesture_side" to Copy("Жест гучності", R.string.settings_volume_gesture_side),
            "show_higher_resolution" to Copy("Показати вищу роздільність", R.string.settings_show_higher_resolution),
            "video_format" to Copy("Формат відео за замовчуванням", R.string.settings_video_format),
            "audio_format" to Copy("Формат аудіо за замовчуванням", R.string.settings_audio_format),
            "preview_thumbnails" to Copy("Мініатюри в пошуку", R.string.settings_preview_thumbnails),
            "theme" to Copy("Тема", R.string.settings_theme),
            "hold_hint" to Copy("Показати підказку «Утримуй…»", R.string.settings_hold_hint),
            "subtitles" to Copy("Підписи", R.string.settings_subtitles),
            "tablet_mode" to Copy("Режим планшета", R.string.settings_tablet_mode),
            "record_watch_history" to Copy("Історія переглядів", R.string.settings_record_watch_history),
            "resume_playback" to Copy("Відновити відтворення", R.string.settings_resume_playback),
            "positions_in_lists" to Copy("Позиції в списках", R.string.settings_positions_in_lists),
            "search_history" to Copy("Історія пошуку", R.string.settings_search_history),
            "clear_cached_metadata" to Copy("Видалити кеш метаданих", R.string.settings_clear_cached_metadata),
            "clear_watch_history" to Copy("Очистити історію переглядів", R.string.settings_clear_watch_history),
            "clear_playback_positions" to
                Copy("Видалити позиції відтворення", R.string.settings_clear_playback_positions),
            "clear_search_history" to Copy("Очистити історію пошуку", R.string.settings_clear_search_history),
            "app_language" to Copy("Мова додатка", R.string.settings_app_language),
            "original_audio" to Copy("Перевага оригінальній аудіодоріжці", R.string.settings_original_audio),
            "content_language" to Copy("Мова контента", R.string.settings_content_language),
            "content_country" to Copy("Країна контента", R.string.settings_content_country),
            "age_restricted_content" to Copy("Контент із віковими обмеженнями", R.string.settings_age_restricted_content),
            "safe_mode" to Copy("«Безпечний режим»", R.string.settings_safe_mode),
            "search_suggestions" to Copy("Пропозиції пошуку", R.string.settings_search_suggestions),
            "new_notifications" to Copy("Нове повідомлення", R.string.settings_new_notifications),
            "popular_videos" to Copy("Популярні відео", R.string.settings_popular_videos),
            "quick_search_bar" to Copy("Панель швидкого пошуку", R.string.settings_quick_search_bar),
            "notification_action_1" to Copy("Перша кнопка дії", R.string.settings_notification_action_1),
            "notification_action_2" to Copy("Друга кнопка дії", R.string.settings_notification_action_2),
            "notification_action_3" to Copy("Третя кнопка дії", R.string.settings_notification_action_3),
            "notification_action_4" to Copy("Четверта кнопка дії", R.string.settings_notification_action_4),
            "notification_action_5" to Copy("П'ята кнопка дії", R.string.settings_notification_action_5),
            "ask_where_to_download" to Copy("Запитувати, куди завантажити", R.string.settings_ask_where_to_download),
            "download_picker" to Copy("Використовувати засіб вибору", R.string.settings_download_picker),
            "download_video_format" to Copy("Формат завантаженого відео", R.string.settings_download_video_format),
            "download_video_folder" to Copy("Папка для завантаження відео", R.string.settings_download_video_folder),
            "download_audio_folder" to Copy("Папка для завантаження аудіо", R.string.settings_download_audio_folder),
            "download_filename_symbols" to Copy("Символи в іменах файлів", R.string.settings_download_filename_symbols),
            "download_replacement_symbol" to Copy("Символ заміни", R.string.settings_download_replacement_symbol),
        )

    private val DETAILS =
        mapOf(
            "default_resolution" to Copy("Якість відео за замовчуванням", R.string.settings_default_resolution_detail),
            "show_higher_resolution" to
                Copy("Лише деякі пристрої можуть відтворювати 2K/4K", R.string.settings_show_higher_resolution_detail),
            "brightness_gesture_side" to
                Copy("Ліва або права сторона; «Вимкнено» вимикає жест", R.string.settings_brightness_gesture_side_detail),
            "volume_gesture_side" to
                Copy("Ліва або права сторона; «Вимкнено» вимикає жест", R.string.settings_volume_gesture_side_detail),
            "video_format" to Copy("Формат потоку відео", R.string.settings_video_format_detail),
            "audio_format" to Copy("Формат потоку аудіо", R.string.settings_audio_format_detail),
            "hold_hint" to Copy("Підказка під час натискання фону або кнопки", R.string.settings_hold_hint_detail),
            "subtitles" to Copy("Потрібен перезапуск застосунку", R.string.settings_subtitles_detail),
            "tablet_mode" to Copy("Вибір компонування для планшета", R.string.settings_tablet_mode_detail),
            "record_watch_history" to Copy("Відстежувати переглянуті відео", R.string.settings_record_watch_history_detail),
            "resume_playback" to Copy("Відновити останню позицію", R.string.settings_resume_playback_detail),
            "positions_in_lists" to Copy("Показувати індикатори позицій", R.string.settings_positions_in_lists_detail),
            "search_history" to Copy("Зберігати пошукові запити локально", R.string.settings_search_history_detail),
            "clear_cached_metadata" to Copy("Видалити завантажені дані сторінок", R.string.settings_clear_cached_metadata_detail),
            "clear_watch_history" to Copy("Видалити локальну історію і позиції", R.string.settings_clear_watch_history_detail),
            "clear_playback_positions" to
                Copy("Видалити всі позиції відтворення", R.string.settings_clear_playback_positions_detail),
            "clear_search_history" to Copy("Видалити локальні пошукові запити", R.string.settings_clear_search_history_detail),
            "app_language" to Copy("Мова інтерфейсу застосунку", R.string.settings_app_language_detail),
            "original_audio" to Copy("Вибирати оригінальну доріжку", R.string.settings_original_audio_detail),
            "content_language" to Copy("Мова результатів пошуку", R.string.settings_content_language_detail),
            "content_country" to Copy("Регіон результатів пошуку", R.string.settings_content_country_detail),
            "age_restricted_content" to Copy("Контент, можливо, не для дітей", R.string.settings_age_restricted_content_detail),
            "safe_mode" to Copy("Приховує потенційно дорослий контент", R.string.settings_safe_mode_detail),
            "search_suggestions" to Copy("Показувати пропозиції під час пошуку", R.string.settings_search_suggestions_detail),
            "notification_action_1" to Copy("Перемотати назад • Назад", R.string.settings_notification_action_1_detail),
            "notification_action_2" to Copy("Відтворити • Призупинити", R.string.settings_notification_action_2_detail),
            "notification_action_3" to Copy("Перемотати вперед • Далі", R.string.settings_notification_action_3_detail),
            "notification_action_4" to Copy("Повторити", R.string.settings_notification_action_4_detail),
            "notification_action_5" to Copy("Закрити", R.string.settings_notification_action_5_detail),
            "ask_where_to_download" to Copy("Кожне завантаження", R.string.settings_ask_where_to_download_detail),
            "download_picker" to Copy("Потрібен Android 10+", R.string.settings_download_picker_detail),
            "download_video_folder" to Copy("Локальна папка пристрою", R.string.settings_download_video_folder_detail),
            "download_audio_folder" to Copy("Локальна папка пристрою", R.string.settings_download_audio_folder_detail),
            "download_filename_symbols" to Copy("Спеціальні символи", R.string.settings_download_filename_symbols_detail),
            "download_replacement_symbol" to Copy("Заміна недійсних символів", R.string.settings_download_replacement_symbol_detail),
        )

    private val OPTIONS =
        mapOf(
            "SYSTEM" to Copy("Системна", R.string.settings_theme_system),
            "DARK" to Copy("Темна", R.string.settings_theme_dark),
            "LIGHT" to Copy("Світла", R.string.settings_theme_light),
            "BLACK" to Copy("Чорна", R.string.settings_theme_black),
            "auto" to Copy("Авто", R.string.settings_auto),
            "AUTO" to Copy("Авто", R.string.settings_tablet_mode_auto),
            "LEFT" to Copy("Ліва", R.string.settings_gesture_side_left),
            "RIGHT" to Copy("Права", R.string.settings_gesture_side_right),
            "OFF" to Copy("Вимкнено", R.string.settings_gesture_side_off),
            "none" to Copy("Без обмежень", R.string.settings_mobile_data_limit_none),
            "uk" to Copy("Українська", R.string.settings_language_ukrainian),
            "en" to Copy("Англійська", R.string.settings_language_english),
            "PHONE" to Copy("Телефон", R.string.settings_tablet_mode_phone),
            "TABLET" to Copy("Планшет", R.string.settings_tablet_mode_tablet),
            "UA" to Copy("Україна", R.string.settings_country_ua),
            "US" to Copy("США", R.string.settings_country_us),
            "GB" to Copy("Велика Британія", R.string.settings_country_gb),
            "DE" to Copy("Німеччина", R.string.settings_country_de),
            "PL" to Copy("Польща", R.string.settings_country_pl),
            "WEBM" to Copy("WebM", R.string.settings_format_webm),
            "MP4" to Copy("MP4", R.string.settings_format_mp4),
        )

    fun label(key: String): String = TITLES[key]?.text ?: key

    fun titleRes(key: String): Int? = TITLES[key]?.res

    fun detail(key: String): String? = DETAILS[key]?.text

    fun detailRes(key: String): Int? = DETAILS[key]?.res

    fun optionLabel(value: String): String = OPTIONS[value]?.text ?: if (value.toIntOrNull() != null) "${value}p" else value

    fun optionTitleRes(value: String): Int? = OPTIONS[value]?.res

    /** Only these keys are written by [SettingsRows.applyToggle]; all other switches stay recon-only. */
    fun isToggleable(key: String): Boolean =
        key in
            setOf(
                "hold_hint",
                "record_watch_history",
                "resume_playback",
                "positions_in_lists",
                "search_history",
                "original_audio",
                "age_restricted_content",
                "safe_mode",
                "show_higher_resolution",
                "show_search_thumbnails",
                "search_suggestions",
                "new_notifications",
                "popular_videos",
                "quick_search_bar",
                "show_search_thumbnails",
            )

    /** Pinned option values for every live choice; recon row keys alias the persisted field keys. */
    fun optionValues(key: String): List<String> =
        when (key) {
            "theme" -> listOf("SYSTEM", "DARK", "LIGHT", "BLACK")
            "default_resolution" -> listOf("auto", "240", "360", "480", "720", "1080")
            "brightness_gesture_side", "volume_gesture_side" -> listOf("LEFT", "RIGHT", "OFF")
            "mobile_data_limit", "limit_resolution" -> listOf("none", "240", "360", "480", "720", "1080")
            "app_language" -> listOf("SYSTEM", "uk", "en")
            "content_language" -> listOf("uk", "en")
            "content_country" -> listOf("UA", "US", "GB", "DE", "PL")
            "tablet_mode" -> listOf("AUTO", "PHONE", "TABLET")
            "shorts_max_height", "stream_resolution" -> listOf("auto", "360", "480", "720", "1080")
            "video_format", "audio_format" -> listOf("WEBM", "MP4")
            else -> emptyList()
        }

    /** Higher (2K/4K) entries appear only when the user opted into them. */
    fun options(
        key: String,
        showHigher: Boolean = false,
    ): List<String> =
        if (key == "default_resolution" && showHigher) {
            optionValues(key) + listOf("1440", "2160")
        } else {
            optionValues(key)
        }

    /** System intent handed off by an [SettingRow.IntentAction]; null for every other key. */
    fun intentFor(key: String): String? = if (key == "subtitles") CAPTION_INTENT else null

    fun rows(
        section: String,
        settings: AppSettings,
    ): List<SettingRow> =
        when (section) {
            VIDEO_AUDIO ->
                listOf(
                    choice("default_resolution", settings),
                    choice("stream_resolution", settings),
                    choice("limit_resolution", settings),
                    choice("brightness_gesture_side", settings),
                    choice("volume_gesture_side", settings),
                    toggle("show_higher_resolution", settings),
                    choice("video_format", settings),
                    choice("audio_format", settings),
                    toggle("show_search_thumbnails", settings),
                )
            APPEARANCE ->
                listOf(
                    choice("theme", settings),
                    toggle("hold_hint", settings),
                    intentAction("subtitles"),
                    choice("tablet_mode", settings),
                )
            HISTORY_CACHE ->
                listOf(
                    toggle("record_watch_history", settings),
                    toggle("resume_playback", settings),
                    toggle("positions_in_lists", settings),
                    toggle("search_history", settings),
                    action("clear_cached_metadata"),
                    action("clear_watch_history"),
                    action("clear_playback_positions"),
                    action("clear_search_history"),
                )
            CONTENT ->
                listOf(
                    choice("app_language", settings),
                    toggle("original_audio", settings),
                    choice("content_language", settings),
                    choice("content_country", settings),
                    toggle("age_restricted_content", settings),
                    toggle("safe_mode", settings),
                    toggle("search_suggestions", settings),
                )
            NOTIFICATIONS ->
                listOf(
                    toggle("new_notifications", settings),
                    toggle("popular_videos", settings),
                    toggle("quick_search_bar", settings),
                )
            DOWNLOAD ->
                listOf(
                    unavailable("ask_where_to_download"),
                    unavailable("download_picker"),
                    unavailable("download_video_format"),
                    unavailable("download_video_folder"),
                    unavailable("download_audio_folder"),
                    unavailable("download_filename_symbols"),
                    unavailable("download_replacement_symbol"),
                )
            else -> emptyList()
        }

    fun applyToggle(
        settings: AppSettings,
        key: String,
        value: Boolean,
    ): AppSettings =
        when (key) {
            "hold_hint" -> settings.copy(holdHint = value)
            "record_watch_history" -> settings.copy(recordWatchHistory = value)
            "resume_playback" -> settings.copy(resumePlayback = value)
            "positions_in_lists" -> settings.copy(positionsInLists = value)
            "search_history" -> settings.copy(searchHistory = value)
            "original_audio" -> settings.copy(preferredOriginalAudio = value)
            "age_restricted_content" -> settings.copy(ageRestrictedContent = value)
            "safe_mode" -> settings.copy(safeMode = value)
            "new_notifications" -> settings.copy(newNotifications = value)
            "popular_videos" -> settings.copy(popularVideos = value)
            "quick_search_bar" -> settings.copy(quickSearchBar = value)
            "show_higher_resolution" -> settings.copy(showHigherResolutions = value)
            "show_search_thumbnails" -> settings.copy(showSearchThumbnails = value)
            "search_suggestions" -> settings.copy(searchSuggestions = value)
            else -> settings
        }

    fun applyChoice(
        settings: AppSettings,
        key: String,
        value: String,
    ): AppSettings =
        when (key) {
            "theme" ->
                settings.copy(
                    themeMode = runCatching { ThemeMode.valueOf(value) }.getOrDefault(settings.themeMode),
                )
            "default_resolution" -> settings.copy(maxHeight = resolutionOrNull(value))
            "brightness_gesture_side" ->
                if (value in optionValues(key)) settings.copy(brightnessGestureSide = value) else settings
            "volume_gesture_side" ->
                if (value in optionValues(key)) settings.copy(volumeGestureSide = value) else settings
            "video_format" -> mediaFormat(value)?.let { settings.copy(videoFormat = it) } ?: settings
            "audio_format" -> mediaFormat(value)?.let { settings.copy(audioFormat = it) } ?: settings
            "app_language" ->
                if (value in optionValues(key)) settings.copy(appLanguage = value) else settings
            "content_language" ->
                if (value in optionValues(key)) settings.copy(contentLanguage = value) else settings
            "content_country" ->
                if (value in optionValues(key)) settings.copy(contentCountry = value) else settings
            "tablet_mode" ->
                if (value in optionValues(key)) settings.copy(tabletMode = value) else settings
            "mobile_data_limit", "limit_resolution" ->
                if (value in optionValues(key)) settings.copy(mobileDataLimit = value) else settings
            "shorts_max_height", "stream_resolution" -> settings.copy(shortsMaxHeight = resolutionOrNull(value))
            else -> settings
        }

    private fun resolutionOrNull(value: String): Int? = if (value == "auto") null else value.toIntOrNull()

    private fun mediaFormat(value: String): MediaFormat? =
        runCatching { MediaFormat.valueOf(value) }.getOrNull()?.takeIf { it.name in optionValues("video_format") }

    private fun choice(
        key: String,
        settings: AppSettings,
    ): SettingRow.Choice {
        val value =
            when (key) {
                "theme" -> settings.themeMode.name
                "default_resolution" -> settings.maxHeight?.toString() ?: "auto"
                "brightness_gesture_side" -> settings.brightnessGestureSide
                "volume_gesture_side" -> settings.volumeGestureSide
                "video_format" -> settings.videoFormat.name
                "audio_format" -> settings.audioFormat.name
                "stream_resolution" -> settings.shortsMaxHeight?.toString() ?: "auto"
                "limit_resolution" -> settings.mobileDataLimit
                "app_language" -> settings.appLanguage
                "content_language" -> settings.contentLanguage
                "content_country" -> settings.contentCountry
                "tablet_mode" -> settings.tabletMode
                else -> ""
            }
        val values = if (key == "default_resolution") options(key, settings.showHigherResolutions) else optionValues(key)
        return SettingRow.Choice(key, label(key), value, values)
    }

    private fun toggle(
        key: String,
        settings: AppSettings,
    ): SettingRow.Toggle {
        val checked =
            when (key) {
                "hold_hint" -> settings.holdHint
                "record_watch_history" -> settings.recordWatchHistory
                "resume_playback" -> settings.resumePlayback
                "positions_in_lists" -> settings.positionsInLists
                "search_history" -> settings.searchHistory
                "original_audio" -> settings.preferredOriginalAudio
                "age_restricted_content" -> settings.ageRestrictedContent
                "safe_mode" -> settings.safeMode
                "show_higher_resolution" -> settings.showHigherResolutions
                "show_search_thumbnails" -> settings.showSearchThumbnails
                "search_suggestions" -> settings.searchSuggestions
                "new_notifications" -> settings.newNotifications
                "popular_videos" -> settings.popularVideos
                "quick_search_bar" -> settings.quickSearchBar
                "show_search_thumbnails" -> settings.showSearchThumbnails
                else -> false
            }
        return SettingRow.Toggle(key, label(key), checked)
    }

    private fun intentAction(key: String): SettingRow.IntentAction =
        SettingRow.IntentAction(key, label(key), requireNotNull(intentFor(key)))

    private fun action(key: String): SettingRow.Action = SettingRow.Action(key, label(key), confirmation = true)

    private fun unavailable(key: String): SettingRow.Unavailable = SettingRow.Unavailable(key, label(key))
}

/**
 * Pure catalog of the Profile utility rows. Only the Android share sheet and
 * the local data-safety screen are real; every other row is explicitly
 * unavailable so no fake store, contact address or update check is implied.
 */
object ProfileRows {
    const val SHARE = "profile_share"
    const val DATA_SAFETY = "profile_data_safety"
    const val RATE_US = "profile_rate_us"
    const val SUBSCRIBE = "profile_subscribe"
    const val CONTACT = "profile_contact"
    const val CHECK_UPDATES = "profile_check_updates"

    fun rows(): List<SettingRow> =
        listOf(
            SettingRow.Action(SHARE, "Поділитися"),
            SettingRow.Action(DATA_SAFETY, "Заява про безпеку даних"),
            SettingRow.Unavailable(RATE_US, "Оцініть нас"),
            SettingRow.Unavailable(SUBSCRIBE, "Підпишіться на нас"),
            SettingRow.Unavailable(CONTACT, "Зв'язатися з розробником"),
            SettingRow.Unavailable(CHECK_UPDATES, "Перевірити оновлення"),
        )

    fun titleRes(key: String): Int? =
        when (key) {
            SHARE -> R.string.profile_share
            DATA_SAFETY -> R.string.settings_data_safety
            RATE_US -> R.string.profile_rate_us
            SUBSCRIBE -> R.string.profile_subscribe
            CONTACT -> R.string.profile_contact
            CHECK_UPDATES -> R.string.profile_check_updates
            else -> null
        }

    /** Pass-through keeps the share payload pinned to the app name: no URL, email or account data. */
    fun shareText(appName: String): String = appName
}
