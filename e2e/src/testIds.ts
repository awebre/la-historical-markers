/**
 * Shared cross-platform accessibility / testTag identifiers mirroring
 * `com.austinwebre.lahistoricalmarkers.domain.TestIds` in `:shared`.
 */
export const TestIds = {
  // Tabs
  TAB_EXPLORE: 'tab_explore',
  TAB_MY_MARKERS: 'tab_my_markers',
  TAB_MODERATION: 'tab_moderation',
  TAB_MORE: 'tab_more',

  // Terms modal
  TERMS_MODAL: 'terms_modal',
  TERMS_READ_BUTTON: 'terms_read_button',
  TERMS_ACCEPT_BUTTON: 'terms_accept_button',

  // Explore
  EXPLORE_MAP: 'explore_map',
  EXPLORE_FILTER_BUTTON: 'explore_filter_button',
  EXPLORE_FILTER_POPOVER: 'explore_filter_popover',
  EXPLORE_FILTER_OFFICIAL: 'explore_filter_official',
  EXPLORE_FILTER_OTHER: 'explore_filter_other',
  EXPLORE_SEARCH_BAR: 'explore_search_bar',
  EXPLORE_SEARCH_INPUT: 'explore_search_input',
  EXPLORE_SEARCH_DONE: 'explore_search_done',
  EXPLORE_RESULTS_BADGE: 'explore_results_badge',
  EXPLORE_ADD_MARKER_BUTTON: 'explore_add_marker_button',
  markerListItem: (id: number): string => `marker_item_${id}`,

  // View Marker
  VIEW_MARKER_CARD: 'view_marker_card',
  VIEW_MARKER_GO_BUTTON: 'view_marker_go_button',
  VIEW_MARKER_REPORT_BUTTON: 'view_marker_report_button',
  VIEW_MARKER_DONE_BUTTON: 'view_marker_done_button',
  VIEW_MARKER_SAVE_BUTTON: 'view_marker_save_button',
  VIEW_MARKER_ADD_PHOTO_BUTTON: 'view_marker_add_photo_button',
  PHOTO_EXPAND_BUTTON: 'photo_expand_button',
  PHOTO_FULLSCREEN_CLOSE: 'photo_fullscreen_close',

  // Report Marker
  REPORT_INPUT: 'report_input',
  REPORT_CANCEL_BUTTON: 'report_cancel_button',
  REPORT_SUBMIT_BUTTON: 'report_submit_button',

  // Submit Marker & Tutorial
  TUTORIAL_SKIP_BUTTON: 'tutorial_skip_button',
  TUTORIAL_CANCEL_BUTTON: 'tutorial_cancel_button',
  TUTORIAL_NEXT_BUTTON: 'tutorial_next_button',
  LOCATION_ENTRY_SWITCH: 'location_entry_switch',
  MANUAL_LAT_INPUT: 'manual_lat_input',
  MANUAL_LNG_INPUT: 'manual_lng_input',
  MARKER_NAME_INPUT: 'marker_name_input',
  MARKER_DESCRIPTION_INPUT: 'marker_description_input',
  MARKER_TYPE_PICKER: 'marker_type_picker',
  ADD_IMAGES_BUTTON: 'add_images_button',
  SUBMIT_MARKER_BUTTON: 'submit_marker_button',
  SUBMIT_CANCEL_BUTTON: 'submit_cancel_button',
  SUBMIT_SAVE_DRAFT_BUTTON: 'submit_save_draft_button',
  SUBMIT_RESUME_DRAFT_BANNER: 'submit_resume_draft_banner',
  SUBMIT_USE_MY_LOCATION_BUTTON: 'submit_use_my_location_button',
  SUBMIT_COORDINATES_TOGGLE: 'submit_coordinates_toggle',
  SUBMIT_HEADER_SAVE_DRAFT_BUTTON: 'submit_header_save_draft_button',
  SUBMIT_REVIEW_EDIT_LOCATION: 'submit_review_edit_location',
  SUBMIT_REVIEW_EDIT_PHOTOS: 'submit_review_edit_photos',
  SUBMIT_REVIEW_EDIT_DETAILS: 'submit_review_edit_details',
  SUBMIT_NOTIFICATIONS_DONT_ASK_TOGGLE: 'submit_notifications_dont_ask_toggle',
  SUBMIT_NOTIFICATIONS_ENABLE_BUTTON: 'submit_notifications_enable_button',
  SUBMIT_NOTIFICATIONS_SKIP_BUTTON: 'submit_notifications_skip_button',

  // My Markers & Saved Modal
  MY_MARKERS_MAP: 'my_markers_map',
  MY_MARKERS_EMPTY: 'my_markers_empty',
  SAVED_CATEGORY_VISITED: 'saved_category_visited',
  SAVED_CATEGORY_AUTHORED: 'saved_category_authored',
  SAVED_CATEGORY_FOR_LATER: 'saved_category_for_later',
  SAVED_CATEGORY_DRAFTS: 'saved_category_drafts',
  SAVED_CATEGORY_CUSTOM: 'saved_category_custom',
  DRAFT_CARD_RESUME_BUTTON: 'draft_card_resume_button',
  DRAFT_CARD_DELETE_BUTTON: 'draft_card_delete_button',
  SAVED_CUSTOM_INPUT: 'saved_custom_input',
  SAVED_DELETE_BUTTON: 'saved_delete_button',
  SAVED_DONE_BUTTON: 'saved_done_button',

  // Settings
  SETTINGS_FEEDBACK_ROW: 'settings_feedback_row',
  LINK_WEBSITE: 'link_website',
  LINK_GITHUB: 'link_github',
  LINK_PRIVACY: 'link_privacy',
  FEEDBACK_EMAIL_INPUT: 'feedback_email_input',
  FEEDBACK_TEXT_INPUT: 'feedback_text_input',
  FEEDBACK_SUBMIT_BUTTON: 'feedback_submit_button',

  // Admin
  ADMIN_APPROVED_SWITCH: 'admin_approved_switch',
  ADMIN_SUBMIT_BUTTON: 'admin_submit_button',
  ADMIN_ERROR_ALERT: 'admin_error_alert',
  ADMIN_DUPLICATE_CARD: 'admin_duplicate_card',
  ADMIN_WARNINGS_CARD: 'admin_warnings_card',
  ADMIN_ADD_PHOTO_BUTTON: 'admin_add_photo_button',
  ADMIN_SCAN_TEXT_BUTTON: 'admin_scan_text_button',

  // Auth & Account
  AUTH_DEV_MODERATOR_BUTTON: 'auth_dev_moderator_button',
  SETTINGS_DELETE_ACCOUNT_BUTTON: 'settings_delete_account_button',
  DELETE_ACCOUNT_PENDING_TOGGLE: 'delete_account_pending_toggle',
  DELETE_ACCOUNT_CONFIRM_BUTTON: 'delete_account_confirm_button',
  MORE_ACCOUNT_ROW: 'more_account_row',
  AUTH_SIGN_IN_PASSKEY_BUTTON: 'auth_sign_in_passkey_button',
  AUTH_HAVE_INVITE_BUTTON: 'auth_have_invite_button',
  AUTH_INVITE_CODE_INPUT: 'auth_invite_code_input',
  AUTH_USERNAME_INPUT: 'auth_username_input',
  AUTH_DISPLAY_NAME_INPUT: 'auth_display_name_input',
  AUTH_CREATE_PASSKEY_BUTTON: 'auth_create_passkey_button',
  AUTH_CREATE_ANONYMOUS_BUTTON: 'auth_create_anonymous_button',
  AUTH_DEV_LOGIN_BUTTON: 'auth_dev_login_button',
  AUTH_SIGN_OUT_BUTTON: 'auth_sign_out_button',

  // Moderation
  MODERATION_DASHBOARD_BUTTON: 'moderation_dashboard_button',
  MODERATION_TAB_PENDING: 'moderation_tab_pending',
  MODERATION_TAB_DUPLICATES: 'moderation_tab_duplicates',
  MODERATION_TAB_REPORTS: 'moderation_tab_reports',
  MODERATION_TAB_FEEDBACK: 'moderation_tab_feedback',
  MODERATION_TAB_INVITES: 'moderation_tab_invites',
  MODERATION_TAB_PASSKEYS: 'moderation_tab_passkeys',
  MODERATION_INVITE_EMAIL_INPUT: 'moderation_invite_email_input',
  MODERATION_INVITE_SEND_BUTTON: 'moderation_invite_send_button',
  MODERATION_DEVICE_LINK_BUTTON: 'moderation_device_link_button',
  DUPLICATE_MERGE_BUTTON: 'duplicate_merge_button',
  DUPLICATE_NOT_DUPLICATES_BUTTON: 'duplicate_not_duplicates_button',
  MERGE_MARKERS_SUBMIT_BUTTON: 'merge_markers_submit_button',
  MODERATION_NOTIFICATIONS_SWITCH: 'moderation_notifications_switch',
  PENDING_FILTER_ALL: 'pending_filter_all',
  PENDING_FILTER_MARKERS: 'pending_filter_markers',
  PENDING_FILTER_PHOTOS: 'pending_filter_photos',
  PENDING_PHOTO_APPROVE_BUTTON: 'pending_photo_approve_button',
  PENDING_PHOTO_REJECT_BUTTON: 'pending_photo_reject_button',
} as const;
