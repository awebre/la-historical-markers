package com.austinwebre.lahistoricalmarkers.android.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.austinwebre.lahistoricalmarkers.AppContainer
import com.austinwebre.lahistoricalmarkers.android.components.EditorialKicker
import com.austinwebre.lahistoricalmarkers.android.notifications.PushNotificationManager
import com.austinwebre.lahistoricalmarkers.android.components.FormGroup
import com.austinwebre.lahistoricalmarkers.android.components.LahmButton
import com.austinwebre.lahistoricalmarkers.android.components.LahmCardBadge
import com.austinwebre.lahistoricalmarkers.android.components.LahmDivider
import com.austinwebre.lahistoricalmarkers.android.components.ToastBanner
import com.austinwebre.lahistoricalmarkers.android.theme.lahmPalette
import com.austinwebre.lahistoricalmarkers.domain.TestIds
import com.austinwebre.lahistoricalmarkers.model.AuthUserDto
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

    var email by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(top = 20.dp, start = 18.dp, end = 18.dp, bottom = 114.dp),
        ) {
            EditorialKicker(text = "FIELD GUIDE RESOURCES")
            Spacer(modifier = Modifier.height(4.dp))
            SectionHeading(text = "Links")

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.borderSubtle),
                shadowElevation = 2.dp,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LinkRow(
                        text = "Our Website",
                        icon = Icons.Filled.Laptop,
                        tint = palette.textPrimary,
                        iconTint = palette.primary,
                        onClick = { openExternalUrl(container.config.websiteUrl) },
                        modifier = Modifier.testTag(TestIds.LINK_WEBSITE),
                    )
                    LahmDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    LinkRow(
                        text = "Source Code on GitHub",
                        icon = Icons.Filled.Code,
                        tint = palette.textPrimary,
                        iconTint = palette.primary,
                        onClick = { openExternalUrl(container.config.githubUrl) },
                        modifier = Modifier.testTag(TestIds.LINK_GITHUB),
                    )
                    LahmDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    LinkRow(
                        text = "Privacy Policy",
                        icon = Icons.Filled.Gavel,
                        tint = palette.alert,
                        iconTint = palette.alert,
                        onClick = { openExternalUrl(container.config.privacyPolicyUrl) },
                        modifier = Modifier.testTag(TestIds.LINK_PRIVACY),
                    )
                }
            }

            Spacer(modifier = Modifier.height(26.dp))

            EditorialKicker(text = "SHARE YOUR NOTES")
            Spacer(modifier = Modifier.height(4.dp))
            SectionHeading(text = "Feedback")

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.borderSubtle),
                shadowElevation = 2.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                ) {
                    Text(
                        text = "Have feedback about the app? We'd love to hear from you.",
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        color = palette.textSecondary,
                    )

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

                    Spacer(modifier = Modifier.height(18.dp))

                    LahmButton(
                        text = if (isSubmitting) "Submitting..." else "Submit Feedback",
                        color = palette.alert,
                        enabled = feedback.isNotBlank() && !isSubmitting,
                        onClick = {
                            isSubmitting = true
                            scope.launch {
                                val result = runCatching {
                                    container.api.submitFeedback(
                                        email = email.ifBlank { null },
                                        feedback = feedback,
                                    )
                                }
                                isSubmitting = false
                                if (result.isSuccess) {
                                    email = ""
                                    feedback = ""
                                    toastMessage = "Thanks for your feedback!"
                                } else {
                                    toastMessage = "Failed to submit feedback. Please try again."
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(TestIds.FEEDBACK_SUBMIT_BUTTON),
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            EditorialKicker(text = "FIELD GUIDE ACCOUNT")
            Spacer(modifier = Modifier.height(8.dp))

            val signedInUser = authState.user?.takeIf { authState.isSignedIn }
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

                SignedInAccountCard(
                    user = signedInUser,
                    isSigningOut = isSigningOut,
                    pushEnabled = pushEnabled,
                    submissionPushEnabled = submissionPushEnabled,
                    isUpdatingPush = isUpdatingPush,
                    isSavingDisplayName = isSavingDisplayName,
                    onEditDisplayName = {
                        editedDisplayName = signedInUser.displayName
                        showEditNameDialog = true
                    },
                    onToggleSubmissionPush = { enable ->
                        if (isUpdatingPush) return@SignedInAccountCard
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
                        if (isUpdatingPush) return@SignedInAccountCard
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
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenAuthModal)
                            .padding(horizontal = 16.dp, vertical = 15.dp)
                            .testTag(TestIds.MORE_ACCOUNT_ROW),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = "Account & Moderation",
                                tint = palette.primary,
                                modifier = Modifier.size(21.dp),
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "Account & Moderation",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.textPrimary,
                                )
                                if (authState.isRestoring) {
                                    Text(
                                        text = "Restoring session...",
                                        fontSize = 12.sp,
                                        color = palette.textSecondary,
                                    )
                                }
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
        }

        ToastBanner(
            message = toastMessage,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 86.dp),
        )
    }
}

@Composable
private fun SectionHeading(text: String) {
    val palette = lahmPalette
    Text(
        text = text,
        fontFamily = FontFamily.Serif,
        fontSize = 26.sp,
        fontWeight = FontWeight.Bold,
        color = palette.textPrimary,
        modifier = Modifier.padding(bottom = 12.dp),
    )
}

@Composable
private fun LinkRow(
    text: String,
    icon: ImageVector,
    tint: Color,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = text,
                tint = iconTint,
                modifier = Modifier.size(21.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = tint,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = "Open link",
            tint = palette.textSecondary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SignedInAccountCard(
    user: AuthUserDto,
    isSigningOut: Boolean,
    pushEnabled: Boolean,
    submissionPushEnabled: Boolean,
    isUpdatingPush: Boolean,
    isSavingDisplayName: Boolean,
    onEditDisplayName: () -> Unit,
    onToggleSubmissionPush: (Boolean) -> Unit,
    onTogglePush: (Boolean) -> Unit,
    onOpenDashboard: () -> Unit,
    onManagePasskeys: () -> Unit,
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
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.borderSubtle),
        shadowElevation = 2.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(palette.badgeBg)
                        .border(1.dp, palette.accent.copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = initials,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = palette.primary,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = user.displayName.ifBlank { "Anonymous Explorer" },
                        fontFamily = FontFamily.Serif,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                    )
                    Text(
                        text = "@${user.userName}",
                        fontSize = 13.sp,
                        color = palette.textSecondary,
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
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
                ) {
                    LahmButton(
                        text = "Moderation Dashboard",
                        color = palette.primary,
                        elevated = true,
                        onClick = onOpenDashboard,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(TestIds.MODERATION_DASHBOARD_BUTTON),
                    )
                }
            }

            LahmDivider(modifier = Modifier.padding(horizontal = 16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onManagePasskeys)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Key,
                        contentDescription = "Manage Passkeys",
                        tint = palette.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = "Manage Passkeys",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textPrimary,
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Manage Passkeys",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }

            LahmDivider(modifier = Modifier.padding(horizontal = 16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Notifications,
                        contentDescription = "Submission Updates",
                        tint = palette.goGreen,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "Submission Updates",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = "Approved, merged, or removed markers",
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
                LahmDivider(modifier = Modifier.padding(horizontal = 16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsActive,
                            contentDescription = "Moderation Alerts",
                            tint = palette.accent,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(14.dp))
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

            LahmDivider(modifier = Modifier.padding(horizontal = 16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !isSigningOut, onClick = onSignOut)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag(TestIds.AUTH_SIGN_OUT_BUTTON),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = "Sign Out",
                        tint = palette.alert,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = if (isSigningOut) "Signing Out..." else "Sign Out",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.alert,
                    )
                }
            }
        }
    }
}
