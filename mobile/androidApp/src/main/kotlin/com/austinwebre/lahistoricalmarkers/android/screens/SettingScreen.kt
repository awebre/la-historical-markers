package com.austinwebre.lahistoricalmarkers.android.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.austinwebre.lahistoricalmarkers.AppContainer
import com.austinwebre.lahistoricalmarkers.BuildConfig
import com.austinwebre.lahistoricalmarkers.android.components.EdgeToEdgeDialogWindowEffect
import com.austinwebre.lahistoricalmarkers.android.components.EditorialKicker
import com.austinwebre.lahistoricalmarkers.android.components.FormGroup
import com.austinwebre.lahistoricalmarkers.android.components.LahmAlert
import com.austinwebre.lahistoricalmarkers.android.components.LahmButton
import com.austinwebre.lahistoricalmarkers.android.components.LahmCardBadge
import com.austinwebre.lahistoricalmarkers.android.components.LahmDivider
import com.austinwebre.lahistoricalmarkers.android.components.ToastBanner
import com.austinwebre.lahistoricalmarkers.android.notifications.PushNotificationManager
import com.austinwebre.lahistoricalmarkers.android.theme.lahmPalette
import com.austinwebre.lahistoricalmarkers.domain.TestIds
import com.austinwebre.lahistoricalmarkers.model.AuthUserDto
import com.austinwebre.lahistoricalmarkers.model.AccountDeletionSummaryDto
import com.austinwebre.lahistoricalmarkers.network.ApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SettingScreen(
    container: AppContainer,
    onOpenAuthModal: () -> Unit = {},
    onOpenModerationDashboard: (ModerationTab) -> Unit = {},
) {
    val context = LocalContext.current
    val palette = lahmPalette
    val scope = rememberCoroutineScope()
    val authState by container.authSession.state.collectAsState()

    var showFeedbackSheet by remember { mutableStateOf(false) }
    var isSigningOut by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(3000)
            toastMessage = null
        }
    }

    fun openExternalUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    val signedInUser = authState.user?.takeIf { authState.isSignedIn }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(top = 16.dp, start = 18.dp, end = 18.dp, bottom = 114.dp),
        ) {
            Text(
                text = "Settings",
                fontFamily = FontFamily.Serif,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                modifier = Modifier.padding(horizontal = 2.dp),
            )

            Spacer(modifier = Modifier.height(18.dp))

            // MARK: Account Section
            EditorialKicker(
                text = "ACCOUNT",
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (signedInUser != null) {
                val pushEnabled by container.pushPreferencesRepository.isEnabled.collectAsState()
                val submissionPushEnabled by container.pushPreferencesRepository.submissionUpdatesEnabled.collectAsState()
                var isUpdatingPush by remember { mutableStateOf(false) }
                var pendingPermissionTarget by remember { mutableStateOf<String?>(null) }
                var showEditNameDialog by remember { mutableStateOf(false) }
                var editedDisplayName by remember { mutableStateOf(signedInUser.displayName) }
                var isSavingDisplayName by remember { mutableStateOf(false) }

                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission(),
                ) { granted ->
                    val target = pendingPermissionTarget
                    pendingPermissionTarget = null
                    if (granted) {
                        isUpdatingPush = true
                        scope.launch {
                            toastMessage = if (target == "submission") {
                                PushNotificationManager.setSubmissionUpdatesEnabled(
                                    context = context,
                                    container = container,
                                    enabled = true,
                                )
                            } else {
                                PushNotificationManager.setModeratorAlertsEnabled(
                                    context = context,
                                    container = container,
                                    enabled = true,
                                )
                            }
                            isUpdatingPush = false
                        }
                    } else {
                        if (target == "submission") {
                            container.pushPreferencesRepository.setSubmissionUpdatesEnabled(false)
                        } else {
                            container.pushPreferencesRepository.setEnabled(false)
                        }
                        toastMessage = "Enable notifications for LAHM in Android Settings."
                    }
                }

                var showDeleteDialog by remember(signedInUser.id) { mutableStateOf(false) }
                if (showDeleteDialog) {
                    DeleteAccountDialog(
                        container = container,
                        onDismiss = { showDeleteDialog = false },
                        onDeleted = {
                            PushNotificationManager.clearLocalRegistration(container, context)
                            container.savedMarkersRepository.clearAuthoredMarkers()
                            showDeleteDialog = false
                            toastMessage = "Account deleted"
                        },
                    )
                }

                SignedInAccountCard(
                    onDeleteAccount = { showDeleteDialog = true },
                    user = signedInUser,
                    isSigningOut = isSigningOut,
                    isSavingDisplayName = isSavingDisplayName,
                    onEditDisplayName = {
                        editedDisplayName = signedInUser.displayName
                        showEditNameDialog = true
                    },
                    onOpenDashboard = { onOpenModerationDashboard(ModerationTab.PENDING) },
                    onManagePasskeys = { onOpenModerationDashboard(ModerationTab.PASSKEYS) },
                    onSignOut = {
                        isSigningOut = true
                        scope.launch {
                            PushNotificationManager.unregisterOnSignOut(container, context)
                            container.savedMarkersRepository.clearAuthoredApprovalStatus()
                            container.authSession.signOut()
                            isSigningOut = false
                            toastMessage = "Signed out."
                        }
                    },
                )

                Spacer(modifier = Modifier.height(20.dp))

                // MARK: Notifications Section
                EditorialKicker(
                    text = "NOTIFICATIONS",
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))

                NotificationsCard(
                    user = signedInUser,
                    submissionPushEnabled = submissionPushEnabled,
                    pushEnabled = pushEnabled,
                    isUpdatingPush = isUpdatingPush,
                    onToggleSubmissionPush = { enable ->
                        if (isUpdatingPush) return@NotificationsCard
                        if (enable &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !PushNotificationManager.hasNotificationPermission(context)
                        ) {
                            pendingPermissionTarget = "submission"
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            isUpdatingPush = true
                            scope.launch {
                                toastMessage = PushNotificationManager.setSubmissionUpdatesEnabled(
                                    context = context,
                                    container = container,
                                    enabled = enable,
                                )
                                isUpdatingPush = false
                            }
                        }
                    },
                    onTogglePush = { enable ->
                        if (isUpdatingPush) return@NotificationsCard
                        if (enable &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !PushNotificationManager.hasNotificationPermission(context)
                        ) {
                            pendingPermissionTarget = "moderation"
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            isUpdatingPush = true
                            scope.launch {
                                toastMessage = PushNotificationManager.setModeratorAlertsEnabled(
                                    context = context,
                                    container = container,
                                    enabled = enable,
                                )
                                isUpdatingPush = false
                            }
                        }
                    },
                )

                if (showEditNameDialog) {
                    AlertDialog(
                        onDismissRequest = { if (!isSavingDisplayName) showEditNameDialog = false },
                        containerColor = palette.surface,
                        titleContentColor = palette.textPrimary,
                        textContentColor = palette.textSecondary,
                        title = {
                            Text(
                                text = "Display Name",
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Bold,
                            )
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Set an optional display name for your account. Leave blank to stay unnamed.")
                                OutlinedTextField(
                                    value = editedDisplayName,
                                    onValueChange = { editedDisplayName = it },
                                    singleLine = true,
                                    placeholder = { Text("Optional nickname") },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(
                                enabled = !isSavingDisplayName,
                                onClick = {
                                    isSavingDisplayName = true
                                    scope.launch {
                                        val clean = editedDisplayName.trim().ifBlank { null }
                                        runCatching { container.authSession.updateDisplayName(clean) }
                                            .onSuccess {
                                                toastMessage = if (clean == null) "Display name cleared." else "Display name updated."
                                                showEditNameDialog = false
                                            }
                                            .onFailure {
                                                toastMessage = "Could not update display name."
                                            }
                                        isSavingDisplayName = false
                                    }
                                },
                            ) {
                                Text("Save", color = palette.primary, fontWeight = FontWeight.SemiBold)
                            }
                        },
                        dismissButton = {
                            TextButton(
                                enabled = !isSavingDisplayName,
                                onClick = { showEditNameDialog = false },
                            ) {
                                Text("Cancel", color = palette.textSecondary)
                            }
                        },
                    )
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    shadowElevation = 1.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !authState.isRestoring, onClick = onOpenAuthModal)
                            .padding(horizontal = 14.dp, vertical = 13.dp)
                            .testTag(TestIds.MORE_ACCOUNT_ROW),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.primary.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AccountCircle,
                                    contentDescription = "Sign In or Create Account",
                                    tint = palette.primary,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = if (authState.isRestoring) "Restoring Session..." else "Sign In or Create Account",
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary,
                                )
                                Text(
                                    text = "Track submissions & get status alerts",
                                    fontSize = 12.5.sp,
                                    color = palette.textSecondary,
                                )
                            }
                        }
                        if (authState.isRestoring) {
                            CircularProgressIndicator(
                                color = palette.primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Open account",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // MARK: Support & About Section
            EditorialKicker(
                text = "SUPPORT & ABOUT",
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.borderSubtle),
                shadowElevation = 1.dp,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsRow(
                        text = "Send Feedback",
                        icon = Icons.Filled.Feedback,
                        badgeColor = palette.primary,
                        textColor = palette.textPrimary,
                        trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        onClick = { showFeedbackSheet = true },
                        modifier = Modifier.testTag(TestIds.SETTINGS_FEEDBACK_ROW),
                    )
                    LahmDivider(modifier = Modifier.padding(start = 56.dp))
                    SettingsRow(
                        text = "Our Website",
                        icon = Icons.Filled.Language,
                        badgeColor = palette.primary,
                        textColor = palette.textPrimary,
                        trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                        onClick = { openExternalUrl(container.config.websiteUrl) },
                        modifier = Modifier.testTag(TestIds.LINK_WEBSITE),
                    )
                    LahmDivider(modifier = Modifier.padding(start = 56.dp))
                    SettingsRow(
                        text = "Source Code on GitHub",
                        icon = Icons.Filled.Code,
                        badgeColor = palette.primary,
                        textColor = palette.textPrimary,
                        trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                        onClick = { openExternalUrl(container.config.githubUrl) },
                        modifier = Modifier.testTag(TestIds.LINK_GITHUB),
                    )
                    LahmDivider(modifier = Modifier.padding(start = 56.dp))
                    SettingsRow(
                        text = "Privacy Policy",
                        icon = Icons.Filled.Description,
                        badgeColor = palette.primary,
                        textColor = palette.textPrimary,
                        trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                        onClick = { openExternalUrl(container.config.privacyPolicyUrl) },
                        modifier = Modifier.testTag(TestIds.LINK_PRIVACY),
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                fontSize = 12.sp,
                color = palette.textSecondary.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        ToastBanner(
            message = toastMessage,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 86.dp),
        )
    }

    if (showFeedbackSheet) {
        FeedbackDialog(
            container = container,
            onDismiss = { showFeedbackSheet = false },
            onSubmitSuccess = {
                showFeedbackSheet = false
                toastMessage = "Thanks for your feedback!"
            },
        )
    }
}

@Composable
private fun SignedInAccountCard(
    user: AuthUserDto,
    isSigningOut: Boolean,
    isSavingDisplayName: Boolean,
    onEditDisplayName: () -> Unit,
    onOpenDashboard: () -> Unit,
    onManagePasskeys: () -> Unit,
    onDeleteAccount: () -> Unit,
    onSignOut: () -> Unit,
) {
    val palette = lahmPalette
    val roleLabel = when {
        user.isAdmin -> "Admin"
        user.isModerator -> "Moderator"
        else -> "Explorer"
    }
    val initials = user.displayName
        .trim()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifBlank { user.userName.take(2).uppercase() }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.borderSubtle),
        shadowElevation = 1.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(palette.badgeBg)
                        .border(1.dp, palette.accent.copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = initials,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = palette.primary,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = user.displayName.ifBlank { "Anonymous Explorer" },
                        fontFamily = FontFamily.Serif,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "@${user.userName}",
                        fontSize = 12.5.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                LahmCardBadge(text = roleLabel)
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(palette.surfaceSecondary)
                        .border(1.dp, palette.borderSubtle, CircleShape)
                        .clickable(enabled = !isSavingDisplayName, onClick = onEditDisplayName),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Edit display name",
                        tint = palette.primary,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }

            if (user.isModerator) {
                LahmDivider(modifier = Modifier.padding(start = 56.dp))
                SettingsRow(
                    text = "Moderation Dashboard",
                    icon = Icons.Filled.Checklist,
                    badgeColor = palette.primary,
                    textColor = palette.textPrimary,
                    trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    onClick = onOpenDashboard,
                    modifier = Modifier.testTag(TestIds.MODERATION_DASHBOARD_BUTTON),
                )
            }

            LahmDivider(modifier = Modifier.padding(start = 56.dp))

            SettingsRow(
                text = "Manage Passkeys",
                icon = Icons.Filled.Key,
                badgeColor = palette.primary,
                textColor = palette.textPrimary,
                trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                onClick = onManagePasskeys,
            )

            LahmDivider(modifier = Modifier.padding(start = 56.dp))

            SettingsRow(
                text = if (isSigningOut) "Signing Out..." else "Sign Out",
                icon = Icons.AutoMirrored.Filled.Logout,
                badgeColor = palette.primary,
                textColor = palette.textPrimary,
                trailingIcon = null,
                enabled = !isSigningOut,
                onClick = onSignOut,
                modifier = Modifier.testTag(TestIds.AUTH_SIGN_OUT_BUTTON),
            )

            LahmDivider(modifier = Modifier.padding(start = 56.dp))

            SettingsRow(
                text = "Delete Account",
                icon = Icons.Filled.DeleteOutline,
                badgeColor = palette.alert,
                textColor = palette.alert,
                trailingIcon = null,
                enabled = !isSigningOut && !isSavingDisplayName,
                onClick = onDeleteAccount,
                modifier = Modifier.testTag(TestIds.SETTINGS_DELETE_ACCOUNT_BUTTON),
            )
        }
    }
}

@Composable
private fun NotificationsCard(
    user: AuthUserDto,
    submissionPushEnabled: Boolean,
    pushEnabled: Boolean,
    isUpdatingPush: Boolean,
    onToggleSubmissionPush: (Boolean) -> Unit,
    onTogglePush: (Boolean) -> Unit,
) {
    val palette = lahmPalette

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.borderSubtle),
        shadowElevation = 1.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.goGreen.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Notifications,
                            contentDescription = "Submission Updates",
                            tint = palette.goGreen,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Submission Updates",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = "Approved, merged, rejected, or removed",
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                        )
                    }
                }
                Switch(
                    checked = submissionPushEnabled,
                    onCheckedChange = onToggleSubmissionPush,
                    enabled = !isUpdatingPush,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.onPrimary,
                        checkedTrackColor = palette.primary,
                    ),
                )
            }

            if (user.isModerator || user.isAdmin) {
                LahmDivider(modifier = Modifier.padding(start = 56.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = "Moderation Alerts",
                                tint = palette.accent,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Moderation Alerts",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = "New submissions, reports & feedback",
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                            )
                        }
                    }
                    Switch(
                        checked = pushEnabled,
                        onCheckedChange = onTogglePush,
                        enabled = !isUpdatingPush,
                        modifier = Modifier.testTag(TestIds.MODERATION_NOTIFICATIONS_SWITCH),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = palette.onPrimary,
                            checkedTrackColor = palette.primary,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(
    text: String,
    icon: ImageVector,
    badgeColor: Color,
    textColor: Color,
    trailingIcon: ImageVector?,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(badgeColor.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = text,
                    tint = badgeColor,
                    modifier = Modifier.size(17.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = text,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Medium,
                color = textColor,
            )
        }
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = palette.textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun FeedbackDialog(
    container: AppContainer,
    onDismiss: () -> Unit,
    onSubmitSuccess: () -> Unit,
) {
    val palette = lahmPalette
    val scope = rememberCoroutineScope()

    var email by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        EdgeToEdgeDialogWindowEffect()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .semantics { testTagsAsResourceId = true }
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(enabled = !isSubmitting, onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .clickable(enabled = false, onClick = {}),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.borderSubtle),
                shadowElevation = 8.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Send Feedback",
                            fontFamily = FontFamily.Serif,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                        )
                        IconButton(
                            onClick = onDismiss,
                            enabled = !isSubmitting,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Cancel",
                                tint = palette.textSecondary,
                            )
                        }
                    }

                    Text(
                        text = "Have a suggestion or spotted a bug? We'd love to hear from you.",
                        fontSize = 14.5.sp,
                        lineHeight = 20.sp,
                        color = palette.textSecondary,
                    )

                    if (!errorMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        LahmAlert(
                            alertText = errorMessage.orEmpty(),
                            onDismiss = { errorMessage = null },
                        )
                    }

                    FormGroup(
                        label = "Email (Optional):",
                        value = email,
                        onValueChange = { email = it },
                        inputTestTag = TestIds.FEEDBACK_EMAIL_INPUT,
                        placeholder = "dev@lahistoricalmarkers.com",
                        enabled = !isSubmitting,
                    )

                    FormGroup(
                        label = "Feedback:",
                        value = feedback,
                        onValueChange = { feedback = it },
                        inputTestTag = TestIds.FEEDBACK_TEXT_INPUT,
                        placeholder = "I'd like to see...",
                        multiline = true,
                        minHeight = 110.dp,
                        enabled = !isSubmitting,
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    LahmButton(
                        text = if (isSubmitting) "Submitting..." else "Submit Feedback",
                        color = palette.primary,
                        enabled = feedback.isNotBlank() && !isSubmitting,
                        onClick = {
                            isSubmitting = true
                            errorMessage = null
                            scope.launch {
                                val result = runCatching {
                                    container.api.submitFeedback(
                                        email = email.trim().ifBlank { null },
                                        feedback = feedback,
                                    )
                                }
                                isSubmitting = false
                                if (result.isSuccess) {
                                    onSubmitSuccess()
                                } else {
                                    errorMessage = "Failed to submit feedback. Please try again."
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(TestIds.FEEDBACK_SUBMIT_BUTTON),
                    )
                }
            }
        }
    }
}

private fun AccountDeletionSummaryDto.pendingDescription(): String = buildList {
    if (pendingMarkersCount > 0) add(if (pendingMarkersCount == 1) "1 pending marker" else "$pendingMarkersCount pending markers")
    if (pendingPhotosCount > 0) add(if (pendingPhotosCount == 1) "1 pending photo" else "$pendingPhotosCount pending photos")
}.joinToString(" and ")

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun DeleteAccountDialog(container: AppContainer, onDismiss: () -> Unit, onDeleted: () -> Unit) {
    val palette = lahmPalette
    val scope = rememberCoroutineScope()
    var summary by remember { mutableStateOf<AccountDeletionSummaryDto?>(null) }
    var loading by remember { mutableStateOf(true) }
    var deleting by remember { mutableStateOf(false) }
    var deletePending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val soleAdmin = summary?.isSoleActiveAdmin == true
    val adminWarning = "You are the only active administrator. Promote another admin before deleting your account."

    LaunchedEffect(container) {
        summary = try {
            container.authSession.getAccountDeletionSummary()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        loading = false
    }

    Dialog(
        onDismissRequest = { if (!deleting) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = !deleting, dismissOnClickOutside = !deleting),
    ) {
        Surface(shape = RoundedCornerShape(20.dp), color = palette.surface, contentColor = palette.textPrimary) {
            Column(
                modifier = Modifier.semantics { testTagsAsResourceId = true }
                    .verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Delete Account", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("This cannot be undone.", color = palette.alert, fontWeight = FontWeight.SemiBold)
                Text("Your account, passkey credentials, display name, push notification tokens, private Authored tracking and review notices will be deleted immediately.")
                Text("Your approved markers and photos will stay in the public Louisiana Historical Markers archive, but will no longer be linked to your account.")
                if (loading) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = palette.primary)
                } else if (summary == null) {
                    Text("Couldn’t load pending counts. You can still continue or cancel and try again.", color = palette.textSecondary)
                }
                if (soleAdmin) {
                    Text(
                        adminWarning,
                        modifier = Modifier.background(palette.alert.copy(alpha = 0.1f), RoundedCornerShape(8.dp)).padding(12.dp),
                        color = palette.alert,
                    )
                }
                if (!loading && (summary?.totalPendingCount != 0)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().testTag(TestIds.DELETE_ACCOUNT_PENDING_TOGGLE)
                            .toggleable(deletePending, enabled = !deleting, role = Role.Checkbox) { deletePending = it },
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Checkbox(checked = deletePending, onCheckedChange = null, enabled = !deleting)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Also delete my pending submissions", fontWeight = FontWeight.SemiBold)
                            summary?.let { Text(it.pendingDescription()) }
                            Text("Off keeps pending submissions in the moderation queue anonymously. On permanently deletes them.", color = palette.textSecondary)
                        }
                    }
                }
                error?.let { Text(it, color = palette.alert) }
                Button(
                    modifier = Modifier.fillMaxWidth().testTag(TestIds.DELETE_ACCOUNT_CONFIRM_BUTTON),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB91C1C), contentColor = Color.White),
                    enabled = !deleting && !loading && !soleAdmin && error != adminWarning,
                    onClick = {
                        deleting = true
                        error = null
                        scope.launch {
                            val deleted = try {
                                container.authSession.deleteAccount(deletePending).deleted
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                if (e is ApiException && e.statusCode == 409) error = adminWarning
                                false
                            }
                            if (deleted) {
                                onDeleted()
                            } else {
                                deleting = false
                                if (error == null) error = "Couldn’t delete your account. Please try again."
                            }
                        }
                    },
                ) {
                    if (deleting) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Text("Delete Account")
                }
                TextButton(onClick = onDismiss, enabled = !deleting, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel", color = palette.primary)
                }
            }
        }
    }
}
