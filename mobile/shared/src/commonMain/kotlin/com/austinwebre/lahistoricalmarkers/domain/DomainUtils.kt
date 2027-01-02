package com.austinwebre.lahistoricalmarkers.domain

import com.austinwebre.lahistoricalmarkers.model.CategoryStat
import com.austinwebre.lahistoricalmarkers.model.MarkerFilterOption
import com.austinwebre.lahistoricalmarkers.model.MarkerType
import com.austinwebre.lahistoricalmarkers.model.RegionDto
import com.austinwebre.lahistoricalmarkers.model.SavedMarker
import com.austinwebre.lahistoricalmarkers.model.UserLocationDto
import kotlin.math.roundToLong

object Locations {
    val center = UserLocationDto(latitude = 30.9843, longitude = -91.9623)
    val defaultRegion = RegionDto(
        latitude = center.latitude,
        longitude = center.longitude,
        latitudeDelta = 5.0,
        longitudeDelta = 5.0,
    )
    const val USER_ZOOM_DELTA = 0.1
    const val MARKER_ZOOM_DELTA = 0.01
    const val CONFIRM_ZOOM_DELTA = 0.001
    const val MANUAL_ZOOM_DELTA = 0.5
    const val LOCATION_WATCH_DISTANCE_METERS = 500f
}

object CoordinateUtils {
    private const val SCALE = 1_000_000L

    fun format(value: Double): String {
        if (!value.isFinite()) return "0"
        val scaled = (value * SCALE.toDouble()).roundToLong()
        if (scaled == 0L) return "0"
        val negative = scaled < 0L
        val absScaled = if (negative) -scaled else scaled
        val whole = absScaled / SCALE
        val frac = (absScaled % SCALE).toString().padStart(6, '0').trimEnd('0')
        val prefix = if (negative) "-" else ""
        return if (frac.isEmpty()) "$prefix$whole" else "$prefix$whole.$frac"
    }

    fun parseLatitude(input: String): Double? {
        val value = input.trim().toDoubleOrNull() ?: return null
        return if (value.isFinite() && value in -90.0..90.0) value else null
    }

    fun parseLongitude(input: String): Double? {
        val value = input.trim().toDoubleOrNull() ?: return null
        return if (value.isFinite() && value in -180.0..180.0) value else null
    }

    fun parsePair(input: String): UserLocationDto? {
        val cleaned = input.trim().trim('(', ')', '[', ']')
        if (cleaned.isEmpty()) return null
        val parts = if (cleaned.contains(',')) {
            cleaned.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            cleaned.split(Regex("\\s+")).filter { it.isNotEmpty() }
        }
        if (parts.size != 2) return null
        val lat = parseLatitude(parts[0]) ?: return null
        val lng = parseLongitude(parts[1]) ?: return null
        return UserLocationDto(latitude = lat, longitude = lng)
    }
}

object DistanceFormatter {
    private const val MILES_PER_METER = 0.000621371192

    fun humanizedDistance(meters: Double): String {
        val miles = meters * MILES_PER_METER
        return if (miles >= 0.01) {
            "${formatTwoDecimals(miles)} miles"
        } else {
            "Nearby"
        }
    }

    private fun formatTwoDecimals(value: Double): String {
        val scaled = (value * 100.0).roundToLong()
        val whole = scaled / 100
        val frac = (scaled % 100).let { if (it < 0) -it else it }
        val fracStr = if (frac < 10) "0$frac" else "$frac"
        return "$whole.$fracStr"
    }
}

object MarkerTypeHelpers {
    fun description(type: MarkerType): String = when (type) {
        MarkerType.OFFICIAL -> "LA Historical Marker"
        MarkerType.OTHER -> "Other"
    }

    fun colorHex(type: MarkerType): String = when (type) {
        MarkerType.OFFICIAL -> "#734d26"
        MarkerType.OTHER -> "#00802b"
    }

    fun defaultFilters(): List<MarkerFilterOption> = listOf(
        MarkerFilterOption(MarkerType.OFFICIAL, description(MarkerType.OFFICIAL), isSelected = true),
        MarkerFilterOption(MarkerType.OTHER, description(MarkerType.OTHER), isSelected = true),
    )

    fun toggleFilter(
        filters: List<MarkerFilterOption>,
        type: MarkerType,
    ): List<MarkerFilterOption> {
        val selectedCount = filters.count { it.isSelected }
        val target = filters.firstOrNull { it.type == type } ?: return filters
        if (target.isSelected && selectedCount <= 1) {
            return filters
        }
        return filters
            .map { if (it.type == type) it.copy(isSelected = !it.isSelected) else it }
            .sortedBy { it.type.rawValue }
    }
}

object SavedMarkerStatsCalculator {
    fun computeStats(savedMarkers: List<SavedMarker>): List<CategoryStat> {
        if (savedMarkers.isEmpty()) return emptyList()
        val countsByKey = linkedMapOf<String, CategoryStat>()

        for (marker in savedMarkers) {
            val seenForMarker = mutableSetOf<String>()
            for (category in marker.categories) {
                val key = category.statKey
                if (!seenForMarker.add(key)) continue
                val existing = countsByKey[key]
                countsByKey[key] = if (existing == null) {
                    CategoryStat(
                        key = key,
                        type = category.type,
                        label = category.displayLabel,
                        markerCount = 1,
                        isCustom = category.isCustom,
                    )
                } else {
                    existing.copy(markerCount = existing.markerCount + 1)
                }
            }
        }

        // Exact RN ordering: sort descending by markerCount, then built-in categories before Custom.
        return countsByKey.values
            .sortedByDescending { it.markerCount }
            .sortedBy { if (it.isCustom) 1 else 0 }
    }
}

object FuzzyMatcher {
    fun search(query: String, options: List<String>, emptyLimit: Int = 5): List<String> {
        val distinct = options.filter { it.isNotBlank() }.distinct()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return distinct.sorted().take(emptyLimit)
        }
        val lowerQuery = trimmed.lowercase()
        return distinct
            .mapNotNull { option ->
                val score = scoreOption(lowerQuery, option.lowercase())
                if (score != null) option to score else null
            }
            .sortedWith(compareBy<Pair<String, Int>> { it.second }.thenBy { it.first })
            .map { it.first }
    }

    private fun scoreOption(query: String, candidate: String): Int? {
        if (candidate == query) return 0
        if (candidate.startsWith(query)) return 1
        val substringIdx = candidate.indexOf(query)
        if (substringIdx >= 0) return 10 + substringIdx

        // Subsequence match fallback
        var qIdx = 0
        var gaps = 0
        for (c in candidate) {
            if (qIdx < query.length && c == query[qIdx]) {
                qIdx++
            } else if (qIdx > 0) {
                gaps++
            }
        }
        return if (qIdx == query.length) 100 + gaps else null
    }
}

sealed interface DeepLinkDestination {
    data object Explore : DeepLinkDestination
    data object MyMarkers : DeepLinkDestination
    data object More : DeepLinkDestination
    data class AdminEdit(val markerId: Int, val otp: String) : DeepLinkDestination
}

object DeepLinkParser {
    fun parse(rawUrl: String): DeepLinkDestination? {
        if (!rawUrl.startsWith("lahm://", ignoreCase = true)) return null
        val withoutScheme = rawUrl.removePrefix("lahm://").trimStart('/')
        val parts = withoutScheme.split("?", limit = 2)
        val path = parts[0].trimEnd('/')
        val query = parts.getOrNull(1).orEmpty()

        return when {
            path == "markers/explore" || path.isEmpty() -> DeepLinkDestination.Explore
            path == "markers/mine" -> DeepLinkDestination.MyMarkers
            path == "more" -> DeepLinkDestination.More
            path.startsWith("admin/marker/") -> {
                val idStr = path.removePrefix("admin/marker/").substringBefore("/")
                val id = idStr.toIntOrNull() ?: return null
                val otp = parseQueryParam(query, "otp").orEmpty()
                DeepLinkDestination.AdminEdit(markerId = id, otp = otp)
            }
            else -> null
        }
    }

    private fun parseQueryParam(query: String, name: String): String? {
        if (query.isBlank()) return null
        return query.split("&")
            .mapNotNull { pair ->
                val kv = pair.split("=", limit = 2)
                if (kv.size == 2 && kv[0] == name) decodePercent(kv[1]) else null
            }
            .firstOrNull()
    }

    private fun decodePercent(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '%' && i + 2 < input.length) {
                val hex = input.substring(i + 1, i + 3).toIntOrNull(16)
                if (hex != null) {
                    sb.append(hex.toChar())
                    i += 3
                    continue
                }
            } else if (ch == '+') {
                sb.append(' ')
                i++
                continue
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }
}

/**
 * Shared accessibility / testTag identifiers used identically on both iOS (SwiftUI) and Android (Compose)
 * so cross-platform e2e tests can target elements deterministically alongside agentic steps.
 */
object TestIds {
    // Tabs
    const val TAB_EXPLORE = "tab_explore"
    const val TAB_MY_MARKERS = "tab_my_markers"
    const val TAB_MODERATION = "tab_moderation"
    const val TAB_MORE = "tab_more"

    // Terms modal
    const val TERMS_MODAL = "terms_modal"
    const val TERMS_READ_BUTTON = "terms_read_button"
    const val TERMS_ACCEPT_BUTTON = "terms_accept_button"

    // Explore
    const val EXPLORE_MAP = "explore_map"
    const val EXPLORE_FILTER_BUTTON = "explore_filter_button"
    const val EXPLORE_FILTER_POPOVER = "explore_filter_popover"
    const val EXPLORE_FILTER_OFFICIAL = "explore_filter_official"
    const val EXPLORE_FILTER_OTHER = "explore_filter_other"
    const val EXPLORE_SEARCH_BAR = "explore_search_bar"
    const val EXPLORE_SEARCH_INPUT = "explore_search_input"
    const val EXPLORE_SEARCH_DONE = "explore_search_done"
    const val EXPLORE_RESULTS_BADGE = "explore_results_badge"
    const val EXPLORE_ADD_MARKER_BUTTON = "explore_add_marker_button"
    fun markerListItem(id: Int) = "marker_item_$id"

    // View Marker
    const val VIEW_MARKER_CARD = "view_marker_card"
    const val VIEW_MARKER_GO_BUTTON = "view_marker_go_button"
    const val VIEW_MARKER_REPORT_BUTTON = "view_marker_report_button"
    const val VIEW_MARKER_DONE_BUTTON = "view_marker_done_button"
    const val VIEW_MARKER_SAVE_BUTTON = "view_marker_save_button"
    const val VIEW_MARKER_ADD_PHOTO_BUTTON = "view_marker_add_photo_button"
    const val PHOTO_EXPAND_BUTTON = "photo_expand_button"
    const val PHOTO_FULLSCREEN_CLOSE = "photo_fullscreen_close"

    // Report Marker
    const val REPORT_INPUT = "report_input"
    const val REPORT_CANCEL_BUTTON = "report_cancel_button"
    const val REPORT_SUBMIT_BUTTON = "report_submit_button"

    // Submit Marker & Tutorial
    const val TUTORIAL_SKIP_BUTTON = "tutorial_skip_button"
    const val TUTORIAL_CANCEL_BUTTON = "tutorial_cancel_button"
    const val TUTORIAL_NEXT_BUTTON = "tutorial_next_button"
    const val LOCATION_ENTRY_SWITCH = "location_entry_switch"
    const val MANUAL_LAT_INPUT = "manual_lat_input"
    const val MANUAL_LNG_INPUT = "manual_lng_input"
    const val MARKER_NAME_INPUT = "marker_name_input"
    const val MARKER_DESCRIPTION_INPUT = "marker_description_input"
    const val MARKER_TYPE_PICKER = "marker_type_picker"
    const val ADD_IMAGES_BUTTON = "add_images_button"
    const val SUBMIT_MARKER_BUTTON = "submit_marker_button"
    const val SUBMIT_CANCEL_BUTTON = "submit_cancel_button"
    const val SUBMIT_SAVE_DRAFT_BUTTON = "submit_save_draft_button"
    const val SUBMIT_RESUME_DRAFT_BANNER = "submit_resume_draft_banner"

    const val SUBMIT_USE_MY_LOCATION_BUTTON = "submit_use_my_location_button"
    const val SUBMIT_COORDINATES_TOGGLE = "submit_coordinates_toggle"
    const val SUBMIT_HEADER_SAVE_DRAFT_BUTTON = "submit_header_save_draft_button"
    const val SUBMIT_REVIEW_EDIT_LOCATION = "submit_review_edit_location"
    const val SUBMIT_REVIEW_EDIT_PHOTOS = "submit_review_edit_photos"
    const val SUBMIT_REVIEW_EDIT_DETAILS = "submit_review_edit_details"
    const val SUBMIT_NOTIFICATIONS_DONT_ASK_TOGGLE = "submit_notifications_dont_ask_toggle"
    const val SUBMIT_NOTIFICATIONS_ENABLE_BUTTON = "submit_notifications_enable_button"
    const val SUBMIT_NOTIFICATIONS_SKIP_BUTTON = "submit_notifications_skip_button"

    // My Markers & Saved Modal
    const val MY_MARKERS_MAP = "my_markers_map"
    const val MY_MARKERS_EMPTY = "my_markers_empty"
    const val SAVED_CATEGORY_VISITED = "saved_category_visited"
    const val SAVED_CATEGORY_AUTHORED = "saved_category_authored"
    const val SAVED_CATEGORY_FOR_LATER = "saved_category_for_later"
    const val SAVED_CATEGORY_DRAFTS = "saved_category_drafts"
    const val SAVED_CATEGORY_CUSTOM = "saved_category_custom"
    const val DRAFT_CARD_RESUME_BUTTON = "draft_card_resume_button"
    const val DRAFT_CARD_DELETE_BUTTON = "draft_card_delete_button"
    const val SAVED_CUSTOM_INPUT = "saved_custom_input"
    const val SAVED_DELETE_BUTTON = "saved_delete_button"
    const val SAVED_DONE_BUTTON = "saved_done_button"

    // Settings
    const val SETTINGS_DELETE_ACCOUNT_BUTTON = "settings_delete_account_button"
    const val DELETE_ACCOUNT_PENDING_TOGGLE = "delete_account_pending_toggle"
    const val DELETE_ACCOUNT_CONFIRM_BUTTON = "delete_account_confirm_button"
    const val SETTINGS_FEEDBACK_ROW = "settings_feedback_row"
    const val LINK_WEBSITE = "link_website"
    const val LINK_GITHUB = "link_github"
    const val LINK_PRIVACY = "link_privacy"
    const val FEEDBACK_EMAIL_INPUT = "feedback_email_input"
    const val FEEDBACK_TEXT_INPUT = "feedback_text_input"
    const val FEEDBACK_SUBMIT_BUTTON = "feedback_submit_button"

    // Admin
    const val ADMIN_SAVE_PENDING_BUTTON = "admin_save_pending_button"
    const val ADMIN_MOVE_TO_PENDING_BUTTON = "admin_move_to_pending_button"
    const val ADMIN_SUBMIT_BUTTON = "admin_submit_button"
    const val ADMIN_ERROR_ALERT = "admin_error_alert"
    const val ADMIN_DUPLICATE_CARD = "admin_duplicate_card"
    const val ADMIN_WARNINGS_CARD = "admin_warnings_card"
    const val ADMIN_ADD_PHOTO_BUTTON = "admin_add_photo_button"
    const val ADMIN_SCAN_TEXT_BUTTON = "admin_scan_text_button"

    // Auth & Account
    const val MORE_ACCOUNT_ROW = "more_account_row"
    const val AUTH_SIGN_IN_PASSKEY_BUTTON = "auth_sign_in_passkey_button"
    const val AUTH_HAVE_INVITE_BUTTON = "auth_have_invite_button"
    const val AUTH_INVITE_CODE_INPUT = "auth_invite_code_input"
    const val AUTH_USERNAME_INPUT = "auth_username_input"
    const val AUTH_DISPLAY_NAME_INPUT = "auth_display_name_input"
    const val AUTH_CREATE_PASSKEY_BUTTON = "auth_create_passkey_button"
    const val AUTH_CREATE_ANONYMOUS_BUTTON = "auth_create_anonymous_button"
    const val AUTH_DEV_MODERATOR_BUTTON = "auth_dev_moderator_button"
    const val AUTH_DEV_LOGIN_BUTTON = "auth_dev_login_button"
    const val AUTH_SIGN_OUT_BUTTON = "auth_sign_out_button"

    // Moderation
    const val MODERATION_DASHBOARD_BUTTON = "moderation_dashboard_button"
    const val MODERATION_TAB_PENDING = "moderation_tab_pending"
    const val MODERATION_TAB_REJECTED = "moderation_tab_rejected"
    const val MODERATION_PENDING_MARKER_ROW = "moderation_pending_marker_row"
    const val MODERATION_REJECT_BUTTON = "moderation_reject_button"
    const val MODERATION_DELETE_PERMANENTLY_BUTTON = "moderation_delete_permanently_button"
    const val ADMIN_PRIOR_REJECTIONS_WARNING = "admin_prior_rejections_warning"
    const val MY_MARKERS_EDIT_RESUBMIT_BUTTON = "my_markers_edit_resubmit_button"
    const val SUBMIT_RESUBMIT_BUTTON = "submit_resubmit_button"
    const val MODERATION_TAB_DUPLICATES = "moderation_tab_duplicates"
    const val MODERATION_TAB_REPORTS = "moderation_tab_reports"
    const val MODERATION_TAB_FEEDBACK = "moderation_tab_feedback"
    const val MODERATION_TAB_INVITES = "moderation_tab_invites"
    const val MODERATION_TAB_PASSKEYS = "moderation_tab_passkeys"
    const val MODERATION_INVITE_EMAIL_INPUT = "moderation_invite_email_input"
    const val MODERATION_INVITE_SEND_BUTTON = "moderation_invite_send_button"
    const val MODERATION_DEVICE_LINK_BUTTON = "moderation_device_link_button"
    const val DUPLICATE_MERGE_BUTTON = "duplicate_merge_button"
    const val DUPLICATE_NOT_DUPLICATES_BUTTON = "duplicate_not_duplicates_button"
    const val MERGE_MARKERS_SUBMIT_BUTTON = "merge_markers_submit_button"
    const val MODERATION_NOTIFICATIONS_SWITCH = "moderation_notifications_switch"
    const val PENDING_FILTER_ALL = "pending_filter_all"
    const val PENDING_FILTER_MARKERS = "pending_filter_markers"
    const val PENDING_FILTER_PHOTOS = "pending_filter_photos"
    const val PENDING_PHOTO_APPROVE_BUTTON = "pending_photo_approve_button"
    const val PENDING_PHOTO_REJECT_BUTTON = "pending_photo_reject_button"
}
