package com.theioihub.ftuber.ui.settings

import com.theioihub.ftuber.R
import com.theioihub.ftuber.domain.model.AppSettings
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
            is SettingRow.Unavailable -> false
        }

/**
 * Pure catalog of the six sections. A row is real only when it persists a value
 * that the app consumes or triggers a scoped local clear action; every other
 * recon row is emitted as [SettingRow.Unavailable].
 */
object SettingsRows {
    const val VIDEO_AUDIO = "video_audio"
    const val APPEARANCE = "appearance"
    const val HISTORY_CACHE = "history_cache"
    const val CONTENT = "content"
    const val NOTIFICATIONS = "notifications"
    const val DOWNLOAD = "download"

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
            "hold_hint" to Copy("Підказка під час натискання фону або кнопки", R.string.settings_hold_hint_detail),
            "subtitles" to Copy("Потрібен перезапуск застосунку", R.string.settings_subtitles_detail),
            "record_watch_history" to Copy("Відстежувати переглянуті відео", R.string.settings_record_watch_history_detail),
            "resume_playback" to Copy("Відновити останню позицію", R.string.settings_resume_playback_detail),
            "positions_in_lists" to Copy("Показувати індикатори позицій", R.string.settings_positions_in_lists_detail),
            "search_history" to Copy("Зберігати пошукові запити локально", R.string.settings_search_history_detail),
            "clear_cached_metadata" to Copy("Видалити завантажені дані сторінок", R.string.settings_clear_cached_metadata_detail),
            "clear_watch_history" to Copy("Видалити локальну історію і позиції", R.string.settings_clear_watch_history_detail),
            "clear_playback_positions" to Copy("Видалити всі позиції відтворення", R.string.settings_clear_playback_positions_detail),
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
            "auto" to Copy("Авто", R.string.settings_auto),
            "LEFT" to Copy("Ліва", R.string.settings_gesture_side_left),
            "RIGHT" to Copy("Права", R.string.settings_gesture_side_right),
            "OFF" to Copy("Вимкнено", R.string.settings_gesture_side_off),
        )

    fun label(key: String): String = TITLES[key]?.text ?: key

    fun titleRes(key: String): Int? = TITLES[key]?.res

    fun detail(key: String): String? = DETAILS[key]?.text

    fun detailRes(key: String): Int? = DETAILS[key]?.res

    fun optionLabel(value: String): String = OPTIONS[value]?.text ?: if (value.toIntOrNull() != null) "${value}p" else value

    fun optionTitleRes(value: String): Int? = OPTIONS[value]?.res

    /**
     * Only persisted values the app actually consumes may be toggled from Settings.
     * All other recon switches stay in DataStore but are rendered as [SettingRow.Unavailable].
     */
    fun isToggleable(key: String): Boolean = key == "resume_playback"

    fun optionValues(key: String): List<String> =
        when (key) {
            "theme" -> listOf("SYSTEM", "DARK", "LIGHT")
            "default_resolution" -> listOf("auto", "240", "360", "480", "720", "1080")
            "brightness_gesture_side", "volume_gesture_side" -> listOf("LEFT", "RIGHT", "OFF")
            else -> emptyList()
        }

    fun rows(
        section: String,
        settings: AppSettings,
    ): List<SettingRow> =
        when (section) {
            VIDEO_AUDIO ->
                listOf(
                    choice("default_resolution", settings),
                    choice("brightness_gesture_side", settings),
                    choice("volume_gesture_side", settings),
                    unavailable("stream_resolution"),
                    unavailable("limit_resolution"),
                    unavailable("show_higher_resolution"),
                    unavailable("video_format"),
                    unavailable("audio_format"),
                    unavailable("preview_thumbnails"),
                )
            APPEARANCE ->
                listOf(
                    choice("theme", settings),
                    unavailable("hold_hint"),
                    unavailable("subtitles"),
                    unavailable("tablet_mode"),
                )
            HISTORY_CACHE ->
                listOf(
                    unavailable("record_watch_history"),
                    toggle("resume_playback", settings),
                    unavailable("positions_in_lists"),
                    unavailable("search_history"),
                    action("clear_cached_metadata"),
                    action("clear_watch_history"),
                    action("clear_playback_positions"),
                )
            CONTENT ->
                listOf(
                    unavailable("app_language"),
                    unavailable("original_audio"),
                    unavailable("content_language"),
                    unavailable("content_country"),
                    unavailable("age_restricted_content"),
                    unavailable("safe_mode"),
                    unavailable("search_suggestions"),
                )
            NOTIFICATIONS ->
                listOf(
                    unavailable("new_notifications"),
                    unavailable("popular_videos"),
                    unavailable("quick_search_bar"),
                    unavailable("notification_action_1"),
                    unavailable("notification_action_2"),
                    unavailable("notification_action_3"),
                    unavailable("notification_action_4"),
                    unavailable("notification_action_5"),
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
            "resume_playback" -> settings.copy(resumePlayback = value)
            "positions_in_lists" -> settings.copy(positionsInLists = value)
            "original_audio" -> settings.copy(preferredOriginalAudio = value)
            "new_notifications" -> settings.copy(newNotifications = value)
            "popular_videos" -> settings.copy(popularVideos = value)
            "quick_search_bar" -> settings.copy(quickSearchBar = value)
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
            "default_resolution" -> settings.copy(maxHeight = value.toIntOrNull())
            "brightness_gesture_side" ->
                if (value in listOf("LEFT", "RIGHT", "OFF")) settings.copy(brightnessGestureSide = value) else settings
            "volume_gesture_side" ->
                if (value in listOf("LEFT", "RIGHT", "OFF")) settings.copy(volumeGestureSide = value) else settings
            else -> settings
        }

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
                else -> ""
            }
        return SettingRow.Choice(key, label(key), value, optionValues(key))
    }

    private fun toggle(
        key: String,
        settings: AppSettings,
    ): SettingRow.Toggle {
        val checked =
            when (key) {
                "hold_hint" -> settings.holdHint
                "resume_playback" -> settings.resumePlayback
                "positions_in_lists" -> settings.positionsInLists
                "original_audio" -> settings.preferredOriginalAudio
                "new_notifications" -> settings.newNotifications
                "popular_videos" -> settings.popularVideos
                "quick_search_bar" -> settings.quickSearchBar
                else -> false
            }
        return SettingRow.Toggle(key, label(key), checked)
    }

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
