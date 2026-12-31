package com.austinwebre.lahistoricalmarkers.android

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.austinwebre.lahistoricalmarkers.AppContainer
import com.austinwebre.lahistoricalmarkers.BuildConfig
import com.austinwebre.lahistoricalmarkers.android.components.openExternalNavigation
import com.austinwebre.lahistoricalmarkers.android.notifications.PushNotificationManager
import com.austinwebre.lahistoricalmarkers.android.notifications.PushRoutePayload
import com.austinwebre.lahistoricalmarkers.android.screens.AdminScreen
import com.austinwebre.lahistoricalmarkers.android.screens.AuthModal
import com.austinwebre.lahistoricalmarkers.android.screens.ExploreScreen
import com.austinwebre.lahistoricalmarkers.android.screens.MergeMarkersScreen
import com.austinwebre.lahistoricalmarkers.android.screens.ModerationDashboardScreen
import com.austinwebre.lahistoricalmarkers.android.screens.ModerationTab
import com.austinwebre.lahistoricalmarkers.android.screens.MyMarkersScreen
import com.austinwebre.lahistoricalmarkers.android.screens.SettingScreen
import com.austinwebre.lahistoricalmarkers.android.screens.TermsAndConditionsModal
import com.austinwebre.lahistoricalmarkers.android.storage.AndroidSecureTokenStorage
import com.austinwebre.lahistoricalmarkers.android.theme.LahmTheme
import com.austinwebre.lahistoricalmarkers.android.theme.lahmPalette
import com.austinwebre.lahistoricalmarkers.config.AppConfig
import com.austinwebre.lahistoricalmarkers.domain.DeepLinkDestination
import com.austinwebre.lahistoricalmarkers.domain.DeepLinkParser
import com.austinwebre.lahistoricalmarkers.domain.TestIds
import com.austinwebre.lahistoricalmarkers.model.DraftMarker
import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.storage.SharedPreferencesKeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow

sealed interface ExploreContextualAction {
    data class AddMarker(val onClick: () -> Unit) : ExploreContextualAction
    data class NavigateToMarker(val latitude: Double, val longitude: Double) : ExploreContextualAction
    data object None : ExploreContextualAction
}

private enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testId: String,
) {
    EXPLORE("Explore", Icons.Filled.Explore, Icons.Filled.Explore, TestIds.TAB_EXPLORE),
    MY_MARKERS("My Markers", Icons.Filled.Bookmarks, Icons.Outlined.Bookmarks, TestIds.TAB_MY_MARKERS),
    MODERATE("Moderate", Icons.Filled.Shield, Icons.Outlined.Shield, TestIds.TAB_MODERATION),
    MORE("Settings", Icons.Filled.Settings, Icons.Outlined.Settings, TestIds.TAB_MORE),
}

private data class AdminRoute(
    val markerId: Int,
    val otp: String?,
)

private data class AuthModalLaunch(
    val initialInviteCode: String? = null,
    val startInInviteMode: Boolean = false,
)

class MainActivity : ComponentActivity() {
    private val pendingDeepLink = MutableStateFlow<String?>(null)
    private val pendingPushRoute = MutableStateFlow<PushRoutePayload?>(null)
    private lateinit var appContainer: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )

        val lahmApp = application as LahmApplication
        lahmApp.applyDebugEndpointOverrides(intent)
        appContainer = lahmApp.appContainer

        intent?.dataString?.let { pendingDeepLink.value = it }
        PushNotificationManager.extractPushRoute(intent)?.let { pendingPushRoute.value = it }

        setContent {
            val deepLinkUrl by pendingDeepLink.collectAsState()
            val pushRoute by pendingPushRoute.collectAsState()
            LahmTheme {
                LahmAppRoot(
                    container = appContainer,
                    incomingDeepLink = deepLinkUrl,
                    onDeepLinkConsumed = { pendingDeepLink.value = null },
                    incomingPushRoute = pushRoute,
                    onPushRouteConsumed = { pendingPushRoute.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.dataString?.let { pendingDeepLink.value = it }
        PushNotificationManager.extractPushRoute(intent)?.let { pendingPushRoute.value = it }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun LahmAppRoot(
    container: AppContainer,
    incomingDeepLink: String?,
    onDeepLinkConsumed: () -> Unit,
    incomingPushRoute: PushRoutePayload?,
    onPushRouteConsumed: () -> Unit,
) {
    val palette = lahmPalette
    val context = LocalContext.current
    val authState by container.authSession.state.collectAsState()
    val showModerationTab = authState.isSignedIn &&
        (authState.user?.isModerator == true || authState.user?.isAdmin == true)

    var selectedTab by remember { mutableStateOf(MainTab.EXPLORE) }
    var activeAdminRoute by remember { mutableStateOf<AdminRoute?>(null) }
    var activeMergeRoute by remember { mutableStateOf<Triple<MarkerDto, MarkerDto, Boolean>?>(null) }
    var showModerationDashboard by remember { mutableStateOf(false) }
    var moderationInitialTab by remember { mutableStateOf(ModerationTab.PENDING) }
    var moderationRefreshKey by remember { mutableIntStateOf(0) }
    var authModalLaunch by remember { mutableStateOf<AuthModalLaunch?>(null) }
    var pendingResubmission by remember { mutableStateOf<MarkerDto?>(null) }
    var pendingResumeDraft by remember { mutableStateOf<DraftMarker?>(null) }
    var lastDeletedDraftId by remember { mutableStateOf<String?>(null) }
    var deletedDraftNonce by remember { mutableIntStateOf(0) }
    var pendingOpenMarkerId by remember { mutableStateOf<Int?>(null) }
    var openDraftsInMyMarkersTrigger by remember { mutableIntStateOf(0) }
    var openAuthoredInMyMarkersTrigger by remember { mutableIntStateOf(0) }
    var exploreContextualAction by remember {
        mutableStateOf<ExploreContextualAction>(ExploreContextualAction.None)
    }

    LaunchedEffect(showModerationTab, authState.isSignedIn) {
        if (!showModerationTab && selectedTab == MainTab.MODERATE) {
            selectedTab = MainTab.EXPLORE
        }
        if (authState.isSignedIn) {
            PushNotificationManager.syncIfEligible(context, container)
        }
    }

    LaunchedEffect(incomingPushRoute, showModerationTab, authState.isSignedIn, authState.isRestoring) {
        val route = incomingPushRoute ?: return@LaunchedEffect
        if (authState.isRestoring) return@LaunchedEffect

        when {
            route.type == "submission_approved" ||
                route.type == "submission_merged" ||
                route.type == "photo_approved" -> {
                activeAdminRoute = null
                showModerationDashboard = false
                if (route.markerId != null) {
                    pendingOpenMarkerId = route.markerId
                    selectedTab = MainTab.EXPLORE
                } else {
                    openAuthoredInMyMarkersTrigger++
                    selectedTab = MainTab.MY_MARKERS
                }
            }
            route.type == "submission_rejected" ||
                route.type == "submission_removed" ||
                route.type == "photo_rejected" ||
                route.tab == "authored" -> {
                activeAdminRoute = null
                showModerationDashboard = false
                openAuthoredInMyMarkersTrigger++
                selectedTab = MainTab.MY_MARKERS
            }
            showModerationTab -> {
                if (route.type == "pending_photo") {
                    activeAdminRoute = null
                    showModerationDashboard = false
                    moderationInitialTab = ModerationTab.PENDING
                    selectedTab = MainTab.MODERATE
                    moderationRefreshKey++
                } else if (route.type == "pending_marker" && route.markerId != null) {
                    showModerationDashboard = false
                    selectedTab = MainTab.MODERATE
                    activeAdminRoute = AdminRoute(markerId = route.markerId, otp = null)
                } else {
                    activeAdminRoute = null
                    showModerationDashboard = false
                    moderationInitialTab = when (route.tab) {
                        "reports" -> ModerationTab.REPORTS
                        "feedback" -> ModerationTab.FEEDBACK
                        "duplicates" -> ModerationTab.DUPLICATES
                        "invites" -> ModerationTab.INVITES
                        "passkeys" -> ModerationTab.PASSKEYS
                        else -> ModerationTab.PENDING
                    }
                    selectedTab = MainTab.MODERATE
                    moderationRefreshKey++
                }
            }
        }
        onPushRouteConsumed()
    }

    LaunchedEffect(Unit) {
        container.authSession.restoreSession()
    }

    LaunchedEffect(incomingDeepLink) {
        val raw = incomingDeepLink ?: return@LaunchedEffect
        val parsedUri = runCatching { Uri.parse(raw) }.getOrNull()
        val scheme = parsedUri?.scheme.orEmpty().lowercase()
        val isLahmScheme = scheme == "lahm"
        val isHttpsScheme = scheme == "https"
        val host = parsedUri?.host.orEmpty().lowercase()
        val path = parsedUri?.path.orEmpty().trimStart('/').lowercase()
        val configuredApiHost = runCatching { Uri.parse(container.config.apiUrl).host.orEmpty().lowercase() }.getOrDefault("")

        when {
            // Verified HTTPS App Links carry the invite code in the URL fragment (#LAHM-XXXX-XXXX) (M3).
            isHttpsScheme &&
                (host == "api.lahistoricalmarkers.com" || (configuredApiHost.isNotBlank() && host == configuredApiHost)) &&
                (path == "invite" || path.startsWith("invite/")) -> {
                val rawFragment = parsedUri?.fragment.orEmpty().trim()
                val code = if (rawFragment.startsWith("code=", ignoreCase = true)) {
                    rawFragment.substring(5).trim()
                } else {
                    rawFragment
                }
                activeAdminRoute = null
                showModerationDashboard = false
                authModalLaunch = AuthModalLaunch(
                    initialInviteCode = code.ifBlank { null },
                    startInInviteMode = true,
                )
            }

            isLahmScheme && (host == "invite" || path == "invite" || path.startsWith("invite/")) -> {
                // Do not accept invite codes over the unverified custom URL scheme (M3).
                activeAdminRoute = null
                showModerationDashboard = false
                authModalLaunch = AuthModalLaunch(
                    initialInviteCode = null,
                    startInInviteMode = true,
                )
            }

            isLahmScheme && host == "admin" && parsedUri?.getQueryParameter("markerId")?.toIntOrNull() != null -> {
                val id = parsedUri.getQueryParameter("markerId")!!.toInt()
                val otp = parsedUri.getQueryParameter("otp").orEmpty()
                showModerationDashboard = false
                authModalLaunch = null
                activeAdminRoute = AdminRoute(
                    markerId = id,
                    otp = otp,
                )
            }

            else -> when (val destination = DeepLinkParser.parse(raw)) {
                DeepLinkDestination.Explore -> {
                    activeAdminRoute = null
                    showModerationDashboard = false
                    selectedTab = MainTab.EXPLORE
                }
                DeepLinkDestination.MyMarkers -> {
                    activeAdminRoute = null
                    showModerationDashboard = false
                    selectedTab = MainTab.MY_MARKERS
                }
                DeepLinkDestination.More -> {
                    activeAdminRoute = null
                    showModerationDashboard = false
                    selectedTab = MainTab.MORE
                }
                is DeepLinkDestination.AdminEdit -> {
                    showModerationDashboard = false
                    authModalLaunch = null
                    activeAdminRoute = AdminRoute(
                        markerId = destination.markerId,
                        otp = destination.otp,
                    )
                }
                null -> Unit
            }
        }
        onDeepLinkConsumed()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .semantics { testTagsAsResourceId = true },
    ) {
        val admin = activeAdminRoute
        val merge = activeMergeRoute
        BackHandler(enabled = merge != null || admin != null || showModerationDashboard || selectedTab != MainTab.EXPLORE) {
            if (activeMergeRoute != null) {
                activeMergeRoute = null
            } else if (activeAdminRoute != null) {
                activeAdminRoute = null
                moderationRefreshKey++
            } else if (showModerationDashboard) {
                showModerationDashboard = false
            } else if (selectedTab != MainTab.EXPLORE) {
                selectedTab = MainTab.EXPLORE
            }
        }

        if (admin != null) {
            AdminScreen(
                container = container,
                markerId = admin.markerId,
                otp = admin.otp,
                onMergeMarkers = { first, second ->
                    activeMergeRoute = Triple(first, second, true)
                },
                onNavigateBack = {
                    activeAdminRoute = null
                    moderationRefreshKey++
                },
            )
        } else if (showModerationDashboard) {
            ModerationDashboardScreen(
                container = container,
                initialTab = moderationInitialTab,
                externalRefreshKey = moderationRefreshKey,
                onTabSelected = { moderationInitialTab = it },
                onEditMarker = { markerId ->
                    activeAdminRoute = AdminRoute(markerId = markerId, otp = null)
                },
                onMergeMarkers = { first, second ->
                    activeMergeRoute = Triple(first, second, false)
                },
                onNavigateBack = { showModerationDashboard = false },
            )
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                val isExploreVisible = selectedTab == MainTab.EXPLORE
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .layout { measurable, constraints ->
                            if (isExploreVisible) {
                                val placeable = measurable.measure(constraints)
                                layout(placeable.width, placeable.height) {
                                    placeable.place(0, 0)
                                }
                            } else {
                                layout(0, 0) {}
                            }
                        },
                ) {
                    ExploreScreen(
                        container = container,
                        isTabVisible = isExploreVisible,
                        pendingResubmission = pendingResubmission,
                        onResubmissionConsumed = { pendingResubmission = null },
                        pendingResumeDraft = pendingResumeDraft,
                        onResumeDraftConsumed = { pendingResumeDraft = null },
                        deletedDraftId = lastDeletedDraftId,
                        deletedDraftNonce = deletedDraftNonce,
                        pendingOpenMarkerId = pendingOpenMarkerId,
                        onOpenMarkerConsumed = { pendingOpenMarkerId = null },
                        onOpenDraftsList = {
                            openDraftsInMyMarkersTrigger++
                            selectedTab = MainTab.MY_MARKERS
                        },
                        onContextualActionChange = { exploreContextualAction = it },
                    )
                }

                when (selectedTab) {
                    MainTab.EXPLORE -> Unit
                    MainTab.MY_MARKERS -> MyMarkersScreen(
                        container = container,
                        openDraftsTrigger = openDraftsInMyMarkersTrigger,
                        onDraftsTriggerConsumed = { openDraftsInMyMarkersTrigger = 0 },
                        openAuthoredTrigger = openAuthoredInMyMarkersTrigger,
                        onAuthoredTriggerConsumed = { openAuthoredInMyMarkersTrigger = 0 },
                        onResubmit = {
                            pendingResubmission = it
                            selectedTab = MainTab.EXPLORE
                        },
                        onResumeDraft = { draft ->
                            pendingResumeDraft = draft
                            selectedTab = MainTab.EXPLORE
                        },
                        onDraftDeleted = { deletedId ->
                            lastDeletedDraftId = deletedId
                            deletedDraftNonce++
                        },
                        onOpenTargetMarker = { markerId ->
                            pendingOpenMarkerId = markerId
                            selectedTab = MainTab.EXPLORE
                        },
                    )
                    MainTab.MODERATE -> ModerationDashboardScreen(
                        container = container,
                        initialTab = moderationInitialTab,
                        externalRefreshKey = moderationRefreshKey,
                        embeddedInTab = true,
                        onTabSelected = { moderationInitialTab = it },
                        onEditMarker = { markerId ->
                            activeAdminRoute = AdminRoute(markerId = markerId, otp = null)
                        },
                        onMergeMarkers = { first, second ->
                            activeMergeRoute = Triple(first, second, false)
                        },
                        onNavigateBack = { selectedTab = MainTab.EXPLORE },
                    )
                    MainTab.MORE -> SettingScreen(
                        container = container,
                        onOpenAuthModal = {
                            authModalLaunch = AuthModalLaunch()
                        },
                        onOpenModerationDashboard = { tab ->
                            moderationInitialTab = tab
                            if (showModerationTab) {
                                moderationRefreshKey++
                                selectedTab = MainTab.MODERATE
                            } else {
                                showModerationDashboard = true
                            }
                        },
                    )
                }

                // Floating Material 3 Expressive Pill Dock + Detached Contextual Squircle FAB
                FloatingExpressiveDock(
                    selectedTab = selectedTab,
                    showModerationTab = showModerationTab,
                    onSelectTab = { tab ->
                        if (tab != MainTab.EXPLORE) {
                            exploreContextualAction = ExploreContextualAction.None
                        }
                        if (tab == MainTab.MODERATE) {
                            moderationInitialTab = ModerationTab.PENDING
                            moderationRefreshKey++
                        }
                        selectedTab = tab
                    },
                    contextualAction = if (selectedTab == MainTab.EXPLORE) {
                        exploreContextualAction
                    } else {
                        ExploreContextualAction.None
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .zIndex(40f),
                )
            }
        }

        // Overlay MergeMarkersScreen on top of AdminScreen/ModerationDashboard so cancelling preserves edits
        if (merge != null) {
            MergeMarkersScreen(
                container = container,
                firstMarker = merge.first,
                secondMarker = merge.second,
                onMerged = {
                    val closeAdmin = merge.third
                    activeMergeRoute = null
                    if (closeAdmin) {
                        activeAdminRoute = null
                    }
                    moderationRefreshKey++
                },
                onNavigateBack = { activeMergeRoute = null },
            )
        }

        val pendingAuthModal = authModalLaunch
        if (pendingAuthModal != null) {
            AuthModal(
                container = container,
                initialInviteCode = pendingAuthModal.initialInviteCode,
                startInInviteMode = pendingAuthModal.startInInviteMode,
                onDismiss = { authModalLaunch = null },
                onSignedIn = {
                    authModalLaunch = null
                    selectedTab = MainTab.MORE
                },
            )
        }

        TermsAndConditionsModal(
            termsRepository = container.termsRepository,
            termsUrl = container.config.termsUrl,
        )
    }
}

@Composable
private fun FloatingExpressiveDock(
    selectedTab: MainTab,
    showModerationTab: Boolean,
    onSelectTab: (MainTab) -> Unit,
    contextualAction: ExploreContextualAction,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    val context = LocalContext.current
    val visibleTabs = remember(showModerationTab) {
        if (showModerationTab) {
            MainTab.entries
        } else {
            MainTab.entries.filter { it != MainTab.MODERATE }
        }
    }

    // Preserve last visible action during smooth exit animation
    var lastVisibleAction by remember {
        mutableStateOf<ExploreContextualAction>(ExploreContextualAction.None)
    }
    if (contextualAction !is ExploreContextualAction.None) {
        lastVisibleAction = contextualAction
    }

    val showFab = contextualAction !is ExploreContextualAction.None

    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Floating Pill Navigation Dock
        Surface(
            modifier = Modifier
                .weight(1f)
                .height(60.dp),
            shape = RoundedCornerShape(28.dp),
            color = palette.dockBg.copy(alpha = 0.97f),
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, palette.borderSubtle),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                visibleTabs.forEach { tab ->
                    val isSelected = selectedTab == tab
                    val interactionSource = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(22.dp))
                            .background(if (isSelected) palette.dockActivePill else Color.Transparent)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onSelectTab(tab) },
                            )
                            .testTag(tab.testId),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                                tint = if (isSelected) palette.primary else palette.textSecondary,
                                modifier = Modifier.size(21.dp),
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSelected) palette.primary else palette.textSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // Detached Contextual Material 3 Squircle FAB
        AnimatedVisibility(
            visible = showFab,
            enter = fadeIn() + scaleIn(
                initialScale = 0.82f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ),
            exit = fadeOut() + scaleOut(targetScale = 0.82f),
        ) {
            when (val action = if (showFab) contextualAction else lastVisibleAction) {
                is ExploreContextualAction.AddMarker -> {
                    Surface(
                        onClick = action.onClick,
                        modifier = Modifier
                            .size(56.dp)
                            .testTag(TestIds.EXPLORE_ADD_MARKER_BUTTON),
                        shape = RoundedCornerShape(18.dp),
                        color = palette.primary,
                        contentColor = palette.onPrimary,
                        shadowElevation = 6.dp,
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f)),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Add a Marker",
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }

                is ExploreContextualAction.NavigateToMarker -> {
                    Surface(
                        onClick = {
                            openExternalNavigation(context, action.latitude, action.longitude)
                        },
                        modifier = Modifier
                            .size(56.dp)
                            .testTag(TestIds.VIEW_MARKER_GO_BUTTON),
                        shape = RoundedCornerShape(18.dp),
                        color = palette.goGreen,
                        contentColor = palette.onGoGreen,
                        shadowElevation = 6.dp,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Directions,
                                contentDescription = "Navigate",
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = "GO",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                            )
                        }
                    }
                }

                ExploreContextualAction.None -> Unit
            }
        }
    }
}
