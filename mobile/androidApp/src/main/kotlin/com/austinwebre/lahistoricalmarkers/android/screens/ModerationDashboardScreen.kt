package com.austinwebre.lahistoricalmarkers.android.screens

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ImageNotSupported
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import androidx.compose.ui.unit.sp
import com.austinwebre.lahistoricalmarkers.AppContainer
import com.austinwebre.lahistoricalmarkers.android.auth.AndroidPasskeyProvider
import com.austinwebre.lahistoricalmarkers.android.auth.PasskeyCancelledException
import com.austinwebre.lahistoricalmarkers.android.auth.currentAndroidDeviceLabel
import com.austinwebre.lahistoricalmarkers.android.components.ConfirmDialog
import com.austinwebre.lahistoricalmarkers.android.components.EditorialKicker
import com.austinwebre.lahistoricalmarkers.android.components.FormGroup
import com.austinwebre.lahistoricalmarkers.android.components.FullscreenPhotoLightboxDialog
import com.austinwebre.lahistoricalmarkers.android.components.LahmAlert
import com.austinwebre.lahistoricalmarkers.android.components.LahmButton
import com.austinwebre.lahistoricalmarkers.android.components.LahmCardBadge
import com.austinwebre.lahistoricalmarkers.android.components.LahmDivider
import com.austinwebre.lahistoricalmarkers.android.components.MarkerIconPlaque
import com.austinwebre.lahistoricalmarkers.android.components.ToastBanner
import com.austinwebre.lahistoricalmarkers.android.ml.OnDeviceIntelligence
import com.austinwebre.lahistoricalmarkers.android.ml.SemanticDuplicateVerdict
import com.austinwebre.lahistoricalmarkers.android.ml.SemanticVerdictKind
import com.austinwebre.lahistoricalmarkers.android.theme.lahmPalette
import com.austinwebre.lahistoricalmarkers.domain.DuplicateConfidence
import com.austinwebre.lahistoricalmarkers.domain.TestIds
import com.austinwebre.lahistoricalmarkers.model.DeviceLinkCodeResponse
import com.austinwebre.lahistoricalmarkers.model.FeedbackItemDto
import com.austinwebre.lahistoricalmarkers.model.InviteSummaryDto
import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.model.MarkerReportDto
import com.austinwebre.lahistoricalmarkers.model.PasskeySummaryDto
import com.austinwebre.lahistoricalmarkers.model.PendingPhotoDto
import com.austinwebre.lahistoricalmarkers.model.ServerDuplicatePairDto
import com.austinwebre.lahistoricalmarkers.network.ApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ModerationTopBarLight = Color(0xFF432812)
private val ModerationTopBarDark = Color(0xFF17120D)
private val ModerationTopBarText = Color(0xFFFAF6F0)

enum class ModerationTab(
    val label: String,
    val testId: String,
) {
    PENDING("Pending", TestIds.MODERATION_TAB_PENDING),
    REJECTED("Rejected", TestIds.MODERATION_TAB_REJECTED),
    REPORTS("Reports", TestIds.MODERATION_TAB_REPORTS),
    FEEDBACK("Feedback", TestIds.MODERATION_TAB_FEEDBACK),
    INVITES("Invites", TestIds.MODERATION_TAB_INVITES),
    PASSKEYS("Passkeys", TestIds.MODERATION_TAB_PASSKEYS),
    DUPLICATES("Duplicates", TestIds.MODERATION_TAB_DUPLICATES),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModerationDashboardScreen(
    container: AppContainer,
    initialTab: ModerationTab = ModerationTab.PENDING,
    externalRefreshKey: Int = 0,
    embeddedInTab: Boolean = false,
    onTabSelected: ((ModerationTab) -> Unit)? = null,
    onEditMarker: (Int) -> Unit,
    onMergeMarkers: ((MarkerDto, MarkerDto) -> Unit)? = null,
    onNavigateBack: () -> Unit,
) {
    val palette = lahmPalette
    val authState by container.authSession.state.collectAsState()
    val user = authState.user

    val visibleTabs = remember(user?.isModerator, user?.isAdmin) {
        buildList {
            if (user?.isModerator == true) {
                add(ModerationTab.PENDING)
                add(ModerationTab.REJECTED)
                add(ModerationTab.REPORTS)
                add(ModerationTab.FEEDBACK)
            }
            if (user?.isAdmin == true) {
                add(ModerationTab.INVITES)
            }
            add(ModerationTab.PASSKEYS)
            if (user?.isModerator == true) {
                add(ModerationTab.DUPLICATES)
            }
        }
    }

    var selectedTab by remember(initialTab, visibleTabs) {
        mutableStateOf(
            if (initialTab in visibleTabs) initialTab else visibleTabs.first(),
        )
    }
    var refreshTrigger by remember { mutableIntStateOf(0) }
    var pendingTotalCount by remember { mutableStateOf<Int?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(3000)
            toastMessage = null
        }
    }

    LaunchedEffect(authState.isSignedIn, authState.isRestoring) {
        if (!authState.isRestoring && !authState.isSignedIn) {
            onNavigateBack()
        }
    }

    val combinedRefreshKey = refreshTrigger + externalRefreshKey

    LaunchedEffect(combinedRefreshKey, user?.isModerator) {
        if (user?.isModerator == true && selectedTab != ModerationTab.PENDING) {
            runCatching {
                coroutineScope {
                    val m = async { container.moderationApi.getPendingMarkers() }
                    val p = async { container.moderationApi.getPendingPhotos(markerId = null) }
                    m.await().size + p.await().size
                }
            }.onSuccess { pendingTotalCount = it }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (user?.isModerator == true) "ARCHIVE MODERATION" else "FIELD GUIDE ACCOUNT",
                            color = palette.accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.4.sp,
                        )
                        Text(
                            text = if (user?.isModerator == true) "Moderation Dashboard" else "Manage Passkeys",
                            fontFamily = FontFamily.Serif,
                            color = ModerationTopBarText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                        )
                    }
                },
                navigationIcon = {
                    if (!embeddedInTab) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = ModerationTopBarText,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { refreshTrigger++ }) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh",
                            tint = ModerationTopBarText,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (palette.isDark) ModerationTopBarDark else ModerationTopBarLight,
                    titleContentColor = ModerationTopBarText,
                    navigationIconContentColor = ModerationTopBarText,
                ),
            )
        },
        containerColor = palette.background,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(palette.background)
                .imePadding(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (palette.isDark) {
                    LahmDivider()
                }
                if (visibleTabs.size > 1) {
                    ModerationPillTabBar(
                        tabs = visibleTabs,
                        selectedTab = selectedTab,
                        pendingBadgeCount = pendingTotalCount,
                        onSelectTab = {
                            selectedTab = it
                            onTabSelected?.invoke(it)
                        },
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(bottom = if (embeddedInTab) 84.dp else 0.dp),
                ) {
                    when (selectedTab) {
                        ModerationTab.PENDING -> PendingMarkersTab(
                            container = container,
                            refreshKey = combinedRefreshKey,
                            onEditMarker = onEditMarker,
                            onPendingCountChange = { pendingTotalCount = it },
                            onRequestRefresh = { refreshTrigger++ },
                            onToast = { toastMessage = it },
                        )

                        ModerationTab.REJECTED -> RejectedMarkersTab(
                            container, combinedRefreshKey, onEditMarker, { refreshTrigger++ }, { toastMessage = it },
                        )
                        ModerationTab.REPORTS -> ReportsTab(
                            container = container,
                            refreshKey = combinedRefreshKey,
                            onEditMarker = onEditMarker,
                            onToast = { toastMessage = it },
                        )

                        ModerationTab.FEEDBACK -> FeedbackTab(
                            container = container,
                            refreshKey = combinedRefreshKey,
                            onToast = { toastMessage = it },
                        )

                        ModerationTab.INVITES -> InvitesTab(
                            container = container,
                            refreshKey = combinedRefreshKey,
                            onToast = { toastMessage = it },
                        )

                        ModerationTab.PASSKEYS -> PasskeysTab(
                            container = container,
                            refreshKey = combinedRefreshKey,
                            onToast = { toastMessage = it },
                        )

                        ModerationTab.DUPLICATES -> DuplicatesTab(
                            container = container,
                            refreshKey = combinedRefreshKey,
                            onEditMarker = onEditMarker,
                            onMergeMarkers = onMergeMarkers,
                            onRequestRefresh = { refreshTrigger++ },
                            onToast = { toastMessage = it },
                        )
                    }
                }
            }

            ToastBanner(
                message = toastMessage,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (embeddedInTab) 96.dp else 16.dp),
            )
        }
    }
}

@Composable
private fun ModerationPillTabBar(
    tabs: List<ModerationTab>,
    selectedTab: ModerationTab,
    pendingBadgeCount: Int? = null,
    onSelectTab: (ModerationTab) -> Unit,
) {
    val palette = lahmPalette
    val scrollState = rememberScrollState()
    LaunchedEffect(selectedTab, tabs) {
        val index = tabs.indexOf(selectedTab)
        if (index >= 0 && tabs.size > 1) {
            val fraction = index.toFloat() / (tabs.size - 1).toFloat()
            val target = (scrollState.maxValue * fraction).toInt()
            scrollState.animateScrollTo(target)
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.background)
            .horizontalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { tab ->
            val selected = tab == selectedTab
            val badgeCount = if (tab == ModerationTab.PENDING) pendingBadgeCount else null
            Surface(
                onClick = { onSelectTab(tab) },
                modifier = Modifier.testTag(tab.testId),
                shape = RoundedCornerShape(999.dp),
                color = if (selected) palette.primary else palette.surface,
                contentColor = if (selected) palette.onPrimary else palette.textPrimary,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (selected) palette.primary else palette.borderSubtle,
                ),
                shadowElevation = if (selected) 3.dp else 0.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = tab.label,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    )
                    if (badgeCount != null && badgeCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (selected) {
                                        palette.onPrimary.copy(alpha = 0.22f)
                                    } else {
                                        palette.accent.copy(alpha = 0.24f)
                                    },
                                )
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = badgeCount.toString(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) palette.onPrimary else palette.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

private enum class PendingQueueFilter {
    ALL,
    MARKERS,
    PHOTOS,
}

private sealed interface PendingQueueItem {
    val stableKey: String
    val sortEpochMillis: Long

    data class MarkerItem(
        val marker: MarkerDto,
        override val sortEpochMillis: Long,
    ) : PendingQueueItem {
        override val stableKey: String get() = "marker_${marker.id}"
    }

    data class PhotoItem(
        val photo: PendingPhotoDto,
        override val sortEpochMillis: Long,
    ) : PendingQueueItem {
        override val stableKey: String get() = "photo_${photo.id}"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PendingMarkersTab(
    container: AppContainer,
    refreshKey: Int,
    onEditMarker: (Int) -> Unit,
    onPendingCountChange: (Int) -> Unit,
    onRequestRefresh: () -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = lahmPalette
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var markers by remember { mutableStateOf<List<MarkerDto>>(emptyList()) }
    var pendingPhotos by remember { mutableStateOf<List<PendingPhotoDto>>(emptyList()) }
    var selectedFilter by remember { mutableStateOf(PendingQueueFilter.ALL) }
    var busyPhotoIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var markerToReject by remember { mutableStateOf<MarkerDto?>(null) }
    var markerToDelete by remember { mutableStateOf<MarkerDto?>(null) }
    var pendingPhotoToReject by remember { mutableStateOf<PendingPhotoDto?>(null) }
    var lightboxPhotoUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(markers.size, pendingPhotos.size, isLoading) {
        if (!isLoading) {
            onPendingCountChange(markers.size + pendingPhotos.size)
        }
    }

    fun removePendingMarker(marker: MarkerDto, verb: String, fallbackError: String, request: suspend () -> Unit) {
        markers = markers.filterNot { it.id == marker.id }
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            runCatching { request() }
                .onSuccess {
                    val label = marker.name.trim().ifBlank { "Marker #${marker.id}" }
                    onToast("$verb \"$label\".")
                }
                .onFailure { t ->
                    if (t is CancellationException) throw t
                    onRequestRefresh()
                    onToast(t.message?.trim()?.takeIf { it.isNotBlank() } ?: fallbackError)
                }
        }
    }

    fun rejectPendingMarker(marker: MarkerDto, reason: String?) =
        removePendingMarker(marker, "Rejected", "Failed to reject marker.") {
            container.moderationApi.rejectMarker(container.authSession.getValidAccessToken(), marker.id, reason)
        }

    fun deletePendingMarker(marker: MarkerDto, reason: String?) =
        removePendingMarker(marker, "Deleted", "Failed to delete marker.") {
            container.moderationApi.deleteMarker(marker.id, reason)
        }

    fun approvePendingPhoto(photo: PendingPhotoDto) {
        scope.launch {
            busyPhotoIds = busyPhotoIds + photo.id
            runCatching { container.moderationApi.approvePendingPhoto(photo.id) }
                .onSuccess {
                    val approvedCover = "${photo.fileGuid.trim().lowercase().removeSuffix(".png")}.png"
                    pendingPhotos = pendingPhotos
                        .filterNot { it.id == photo.id }
                        .map { item ->
                            if (item.markerId == photo.markerId && item.markerCoverFileName.isNullOrBlank()) {
                                item.copy(markerCoverFileName = approvedCover)
                            } else {
                                item
                            }
                        }
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToast("Photo approved!")
                }
                .onFailure { t ->
                    onToast(t.message?.takeIf { it.isNotBlank() } ?: "Failed to approve photo.")
                }
            busyPhotoIds = busyPhotoIds - photo.id
        }
    }

    fun rejectPendingPhoto(photo: PendingPhotoDto, reason: String?) {
        scope.launch {
            busyPhotoIds = busyPhotoIds + photo.id
            runCatching { container.moderationApi.rejectPendingPhoto(photo.id, reason = reason) }
                .onSuccess {
                    pendingPhotos = pendingPhotos.filterNot { it.id == photo.id }
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToast("Photo rejected.")
                }
                .onFailure { t ->
                    onToast(t.message?.takeIf { it.isNotBlank() } ?: "Failed to reject photo.")
                }
            busyPhotoIds = busyPhotoIds - photo.id
        }
    }

    LaunchedEffect(refreshKey) {
        isLoading = true
        error = null
        try {
            val (loadedMarkers, loadedPhotos) = coroutineScope {
                val markersDeferred = async { container.moderationApi.getPendingMarkers() }
                val photosDeferred = async { container.moderationApi.getPendingPhotos(markerId = null) }
                markersDeferred.await() to photosDeferred.await()
            }
            markers = loadedMarkers
            pendingPhotos = loadedPhotos
            onPendingCountChange(loadedMarkers.size + loadedPhotos.size)
            isLoading = false
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            error = t.message?.takeIf { it.isNotBlank() } ?: "Failed to load pending queue."
            isLoading = false
        }
    }

    val totalCount = markers.size + pendingPhotos.size
    val queueItems = remember(markers, pendingPhotos, selectedFilter) {
        buildList {
            if (selectedFilter == PendingQueueFilter.ALL || selectedFilter == PendingQueueFilter.MARKERS) {
                markers.forEach { marker ->
                    val ts = parseIsoInstant(marker.createdTimestamp)?.toEpochMilli() ?: Long.MIN_VALUE
                    add(PendingQueueItem.MarkerItem(marker = marker, sortEpochMillis = ts))
                }
            }
            if (selectedFilter == PendingQueueFilter.ALL || selectedFilter == PendingQueueFilter.PHOTOS) {
                pendingPhotos.forEach { photo ->
                    val ts = parseIsoInstant(photo.createdAtUtc)?.toEpochMilli() ?: Long.MIN_VALUE
                    add(PendingQueueItem.PhotoItem(photo = photo, sortEpochMillis = ts))
                }
            }
        }.sortedByDescending { it.sortEpochMillis }
    }

    when {
        isLoading -> ModerationLoadingState()
        error != null -> ModerationErrorState(
            message = error.orEmpty(),
            onRetry = onRequestRefresh,
        )
        totalCount == 0 -> ModerationEmptyState(
            kicker = "PENDING QUEUE",
            title = "All Caught Up",
            subtitle = "There are no pending markers or photos waiting for moderation.",
            actionLabel = "Refresh",
            onAction = onRequestRefresh,
        )
        else -> Column(modifier = Modifier.fillMaxSize()) {
            // Compact filter pill row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PendingFilterChip(
                    label = "All ($totalCount)",
                    selected = selectedFilter == PendingQueueFilter.ALL,
                    testTag = TestIds.PENDING_FILTER_ALL,
                    onClick = { selectedFilter = PendingQueueFilter.ALL },
                )
                PendingFilterChip(
                    label = "Markers (${markers.size})",
                    selected = selectedFilter == PendingQueueFilter.MARKERS,
                    testTag = TestIds.PENDING_FILTER_MARKERS,
                    onClick = { selectedFilter = PendingQueueFilter.MARKERS },
                )
                PendingFilterChip(
                    label = "Photos (${pendingPhotos.size})",
                    selected = selectedFilter == PendingQueueFilter.PHOTOS,
                    testTag = TestIds.PENDING_FILTER_PHOTOS,
                    onClick = { selectedFilter = PendingQueueFilter.PHOTOS },
                )
            }

            if (queueItems.isEmpty()) {
                ModerationEmptyState(
                    kicker = "PENDING QUEUE",
                    title = if (selectedFilter == PendingQueueFilter.PHOTOS) "No Pending Photos" else "No Pending Markers",
                    subtitle = if (selectedFilter == PendingQueueFilter.PHOTOS) {
                        "No community photo submissions are waiting for review."
                    } else {
                        "No marker submissions are waiting for review."
                    },
                    actionLabel = "Show All",
                    onAction = { selectedFilter = PendingQueueFilter.ALL },
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(queueItems, key = { it.stableKey }) { item ->
                        when (item) {
                            is PendingQueueItem.MarkerItem -> {
                                val marker = item.marker
                                val photoUrls = marker.displayPhotoUrls(container.config.photosUrl)
                                val photoCount = photoUrls.size
                                val dismissState = rememberSwipeToDismissBoxState(
                                    confirmValueChange = { value ->
                                        when (value) {
                                            SwipeToDismissBoxValue.EndToStart -> markerToReject = marker
                                            SwipeToDismissBoxValue.StartToEnd -> markerToDelete = marker
                                            SwipeToDismissBoxValue.Settled -> Unit
                                        }
                                        // The card stays until the dialog confirms the action.
                                        false
                                    },
                                )
                                SwipeToDismissBox(
                                    state = dismissState,
                                    enableDismissFromStartToEnd = true,
                                    enableDismissFromEndToStart = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem(),
                                    backgroundContent = {
                                        PendingSwipeBackground(deleting = dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd)
                                    },
                                ) {
                                    Surface(
                                        onClick = { onEditMarker(marker.id) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag(TestIds.MODERATION_PENDING_MARKER_ROW)
                                            .semantics {
                                                customActions = listOf(
                                                    CustomAccessibilityAction("Reject") { markerToReject = marker; true },
                                                    CustomAccessibilityAction("Delete") { markerToDelete = marker; true },
                                                )
                                            },
                                        shape = RoundedCornerShape(20.dp),
                                        color = palette.surface,
                                        border = BorderStroke(1.dp, palette.borderSubtle),
                                        shadowElevation = 2.dp,
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.Top,
                                            ) {
                                                PendingMarkerThumbnail(
                                                    marker = marker,
                                                    photoUrls = photoUrls,
                                                )
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = marker.name.ifBlank { "Untitled Marker #${marker.id}" },
                                                        fontFamily = FontFamily.Serif,
                                                        fontSize = 17.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = palette.textPrimary,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    if (marker.description.isNotBlank()) {
                                                        Spacer(modifier = Modifier.height(4.dp))
                                                        Text(
                                                            text = marker.description,
                                                            fontSize = 13.5.sp,
                                                            lineHeight = 19.sp,
                                                            color = palette.textSecondary,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text(
                                                        text = formatIsoDate(marker.createdTimestamp).ifBlank { "Marker #${marker.id}" },
                                                        fontSize = 12.sp,
                                                        color = palette.textSecondary,
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(12.dp))
                                            LahmDivider()
                                            Spacer(modifier = Modifier.height(10.dp))

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(
                                                            imageVector = Icons.Filled.LocationOn,
                                                            contentDescription = null,
                                                            tint = palette.accent,
                                                            modifier = Modifier.size(15.dp),
                                                        )
                                                        Spacer(modifier = Modifier.width(3.dp))
                                                        Text(
                                                            text = String.format(Locale.US, "%.4f, %.4f", marker.latitude, marker.longitude),
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            color = palette.textSecondary,
                                                        )
                                                    }
                                                    if (photoCount > 0) {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Icon(
                                                                imageVector = Icons.Filled.PhotoLibrary,
                                                                contentDescription = null,
                                                                tint = palette.accent,
                                                                modifier = Modifier.size(15.dp),
                                                            )
                                                            Spacer(modifier = Modifier.width(4.dp))
                                                            Text(
                                                                text = if (photoCount == 1) "1 photo" else "$photoCount photos",
                                                                fontSize = 12.sp,
                                                                fontWeight = FontWeight.Medium,
                                                                color = palette.textSecondary,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            if (marker.resubmittedAt != null) {
                                                StatusPill("Resubmitted", palette.accent)
                                            }
                                        }
                                    }
                                }
                            }

                            is PendingQueueItem.PhotoItem -> {
                                val photo = item.photo
                                PendingPhotoQueueCard(
                                    photo = photo,
                                    photosBaseUrl = container.config.photosUrl,
                                    isBusy = photo.id in busyPhotoIds,
                                    onOpenMarker = { onEditMarker(photo.markerId) },
                                    onZoomImage = { url -> lightboxPhotoUrl = url },
                                    onApprove = { approvePendingPhoto(photo) },
                                    onReject = { pendingPhotoToReject = photo },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    markerToReject?.let { target ->
        DeleteMarkerReasonDialog(
            rejecting = true,
            markerId = target.id,
            markerName = target.name.ifBlank { "Untitled Marker #${target.id}" },
            submitterDisplayName = target.submittedByDisplayName,
            onConfirmDelete = { reason ->
                markerToReject = null
                rejectPendingMarker(target, reason)
            },
            onDismiss = { markerToReject = null },
        )
    }

    markerToDelete?.let { target ->
        val name = target.name.ifBlank { "Untitled Marker #${target.id}" }
        if (target.hasSubmitter) {
            DeleteMarkerReasonDialog(
                markerId = target.id,
                markerName = name,
                submitterDisplayName = target.submittedByDisplayName,
                onConfirmDelete = { reason ->
                    markerToDelete = null
                    deletePendingMarker(target, reason)
                },
                onDismiss = { markerToDelete = null },
            )
        } else {
            ConfirmDialog(
                message = "Permanently delete \"$name\" (#${target.id})? This cannot be undone.",
                onConfirm = { deletePendingMarker(target, null) },
                onDismiss = { markerToDelete = null },
            )
        }
    }

    pendingPhotoToReject?.let { photo ->
        if (photo.hasSubmitter) {
            RejectPendingPhotoReasonDialog(
                markerName = photo.markerName.ifBlank { "Marker #${photo.markerId}" },
                submitterDisplayName = photo.submittedByDisplayName,
                onConfirmReject = { reason ->
                    pendingPhotoToReject = null
                    rejectPendingPhoto(photo, reason)
                },
                onDismiss = { pendingPhotoToReject = null },
            )
        } else {
            ConfirmDialog(
                message = "Reject this anonymous photo for \"${photo.markerName.ifBlank { "Marker #${photo.markerId}" }}\"? This cannot be undone.",
                onConfirm = { rejectPendingPhoto(photo, null) },
                onDismiss = { pendingPhotoToReject = null },
            )
        }
    }

    lightboxPhotoUrl?.let { url ->
        FullscreenPhotoLightboxDialog(
            model = url,
            onDismiss = { lightboxPhotoUrl = null },
        )
    }
}

@Composable
private fun PendingSwipeBackground(deleting: Boolean) {
    val palette = lahmPalette
    val content = if (deleting) palette.onAlert else palette.onPrimary
    Row(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(20.dp))
            .background(if (deleting) palette.alert else palette.primary)
            .padding(horizontal = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, if (deleting) Alignment.Start else Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (deleting) Icons.Filled.Delete else Icons.Filled.Cancel,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = if (deleting) "Delete" else "Reject",
            color = content,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun PendingFilterChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val palette = lahmPalette
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) palette.accent.copy(alpha = if (palette.isDark) 0.28f else 0.24f) else palette.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) palette.accent else palette.borderSubtle,
        ),
        modifier = Modifier.testTag(testTag),
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) palette.primary else palette.textSecondary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun PendingPhotoQueueCard(
    photo: PendingPhotoDto,
    photosBaseUrl: String,
    isBusy: Boolean,
    onOpenMarker: () -> Unit,
    onZoomImage: (String) -> Unit,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    val currentCoverUrl = remember(photo.markerCoverFileName, photosBaseUrl) {
        photo.coverPhotoUrl(photosBaseUrl)
    }
    val newPhotoUrl = remember(photo.fileGuid, photosBaseUrl) {
        photo.photoUrl(photosBaseUrl)
    }
    val setsCover = currentCoverUrl == null
    val submitterText = when {
        !photo.submittedByDisplayName.isNullOrBlank() -> "From ${photo.submittedByDisplayName!!.trim()}"
        photo.hasSubmitter -> "Signed-in explorer"
        else -> "Anonymous upload"
    }
    val dateText = formatIsoDate(photo.createdAtUtc)
    val metaLine = if (dateText.isNotBlank()) "$submitterText · $dateText" else submitterText

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.borderSubtle),
        shadowElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Tappable header opens AdminScreen for the marker
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenMarker),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = photo.markerName.ifBlank { "Marker #${photo.markerId}" },
                        fontFamily = FontFamily.Serif,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = metaLine,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                StatusPill(
                    text = if (setsCover) "Sets Cover" else "+1 Photo",
                    color = if (setsCover) palette.goGreen else palette.accent,
                )
            }

            // Side-by-side Current vs New submission comparison
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = "CURRENT",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp,
                        color = palette.textSecondary,
                    )
                    if (currentCoverUrl != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(132.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.surfaceSecondary)
                                .border(1.dp, palette.borderSubtle, RoundedCornerShape(12.dp))
                                .clickable { onZoomImage(currentCoverUrl) },
                        ) {
                            AsyncImage(
                                model = currentCoverUrl,
                                contentDescription = "Current cover photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    } else {
                        val dashColor = palette.borderSubtle
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(132.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.surfaceSecondary.copy(alpha = 0.6f))
                                .drawBehind {
                                    drawRoundRect(
                                        color = dashColor,
                                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                                        style = Stroke(
                                            width = 1.5.dp.toPx(),
                                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f),
                                        ),
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ImageNotSupported,
                                    contentDescription = null,
                                    tint = palette.textSecondary.copy(alpha = 0.7f),
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = "No current photo",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.textSecondary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = "NEW SUBMISSION",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp,
                        color = palette.accent,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(132.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surfaceSecondary)
                            .border(1.5.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .clickable { onZoomImage(newPhotoUrl) },
                    ) {
                        AsyncImage(
                            model = newPhotoUrl,
                            contentDescription = "New photo submission",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(0xB317120D)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OpenInFull,
                                contentDescription = "Expand photo",
                                tint = Color(0xFFFAF6F0),
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
            }

            LahmDivider()

            // Inline Reject & Approve actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LahmButton(
                    text = "Reject",
                    color = palette.alert,
                    enabled = !isBusy,
                    onClick = onReject,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(TestIds.PENDING_PHOTO_REJECT_BUTTON),
                )
                LahmButton(
                    text = if (isBusy) "Working..." else "Approve",
                    color = palette.goGreen,
                    enabled = !isBusy,
                    onClick = onApprove,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(TestIds.PENDING_PHOTO_APPROVE_BUTTON),
                )
            }
        }
    }
}

@Composable
private fun PendingMarkerThumbnail(
    marker: MarkerDto,
    photoUrls: List<String>,
) {
    val palette = lahmPalette
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .size(68.dp)
            .clip(shape)
            .background(palette.surfaceSecondary)
            .border(1.dp, palette.borderSubtle, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (photoUrls.isNotEmpty()) {
            var loadFailed by remember(photoUrls.first()) { mutableStateOf(false) }
            if (loadFailed) {
                Icon(
                    imageVector = Icons.Filled.PhotoLibrary,
                    contentDescription = null,
                    tint = palette.textSecondary.copy(alpha = 0.6f),
                    modifier = Modifier.size(24.dp),
                )
            } else {
                AsyncImage(
                    model = photoUrls.first(),
                    contentDescription = marker.name,
                    contentScale = ContentScale.Crop,
                    onError = { loadFailed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp),
            ) {
                MarkerIconPlaque(type = marker.type, size = 20.dp)
            }
            if (photoUrls.size > 1) {
                Text(
                    text = "+${photoUrls.size - 1}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.68f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        } else {
            // Subtle miniature map grid fallback when a pending submission has no photo yet
            Canvas(modifier = Modifier.fillMaxSize()) {
                val gridColor = palette.borderSubtle.copy(alpha = 0.55f)
                val step = size.width / 4f
                for (i in 1..3) {
                    val p = step * i
                    drawLine(gridColor, Offset(p, 0f), Offset(p, size.height), strokeWidth = 1f)
                    drawLine(gridColor, Offset(0f, p), Offset(size.width, p), strokeWidth = 1f)
                }
            }
            MarkerIconPlaque(type = marker.type, size = 28.dp)
        }
    }
}

@Composable
private fun ReportsTab(
    container: AppContainer,
    refreshKey: Int,
    onEditMarker: (Int) -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = lahmPalette
    val scope = rememberCoroutineScope()
    var includeResolved by remember { mutableStateOf(false) }
    var localRefresh by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reports by remember { mutableStateOf<List<MarkerReportDto>>(emptyList()) }
    var resolvingId by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(refreshKey, includeResolved, localRefresh) {
        isLoading = true
        error = null
        runCatching { container.moderationApi.getReports(includeResolved = includeResolved) }
            .onSuccess {
                reports = it
                isLoading = false
            }
            .onFailure {
                error = it.message ?: "Failed to load marker reports."
                isLoading = false
            }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        FilterToggleRow(
            label = "Include resolved reports",
            checked = includeResolved,
            onCheckedChange = { includeResolved = it },
        )

        when {
            isLoading -> ModerationLoadingState()
            error != null -> ModerationErrorState(
                message = error.orEmpty(),
                onRetry = { localRefresh++ },
            )
            reports.isEmpty() -> ModerationEmptyState(
                kicker = "MARKER REPORTS",
                title = if (includeResolved) "No Reports Yet" else "No Open Reports",
                subtitle = if (includeResolved) {
                    "No marker reports have been submitted."
                } else {
                    "All submitted marker reports have been resolved."
                },
                actionLabel = "Refresh",
                onAction = { localRefresh++ },
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(reports, key = { it.id }) { report ->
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
                                .padding(16.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = report.markerName.ifBlank { "Marker #${report.markerId}" },
                                        fontFamily = FontFamily.Serif,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.textPrimary,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Reported ${formatIsoDate(report.createdAt)}",
                                        fontSize = 12.sp,
                                        color = palette.textSecondary,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                StatusPill(
                                    text = if (report.isResolved) "Resolved" else "Open",
                                    color = if (report.isResolved) palette.goGreen else palette.alert,
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = report.reportText,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = palette.textPrimary,
                            )

                            Spacer(modifier = Modifier.height(14.dp))
                            LahmDivider()
                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LahmButton(
                                    text = "Edit Marker",
                                    color = palette.tonalButtonBg,
                                    contentColor = palette.tonalButtonText,
                                    onClick = { onEditMarker(report.markerId) },
                                    modifier = Modifier.weight(1f),
                                )
                                if (!report.isResolved) {
                                    val busy = resolvingId == report.id
                                    LahmButton(
                                        text = if (busy) "Resolving..." else "Resolve",
                                        color = palette.goGreen,
                                        enabled = !busy,
                                        onClick = {
                                            resolvingId = report.id
                                            scope.launch {
                                                runCatching { container.moderationApi.resolveReport(report.id) }
                                                    .onSuccess {
                                                        onToast("Report marked resolved.")
                                                        localRefresh++
                                                    }
                                                    .onFailure {
                                                        onToast(it.message ?: "Failed to resolve report.")
                                                    }
                                                resolvingId = null
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedbackTab(
    container: AppContainer,
    refreshKey: Int,
    onToast: (String) -> Unit,
) {
    val palette = lahmPalette
    val scope = rememberCoroutineScope()
    var includeReviewed by remember { mutableStateOf(false) }
    var localRefresh by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var feedbackItems by remember { mutableStateOf<List<FeedbackItemDto>>(emptyList()) }
    var reviewingId by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(refreshKey, includeReviewed, localRefresh) {
        isLoading = true
        error = null
        runCatching { container.moderationApi.getFeedback(includeReviewed = includeReviewed) }
            .onSuccess {
                feedbackItems = it
                isLoading = false
            }
            .onFailure {
                error = it.message ?: "Failed to load feedback."
                isLoading = false
            }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        FilterToggleRow(
            label = "Include reviewed feedback",
            checked = includeReviewed,
            onCheckedChange = { includeReviewed = it },
        )

        when {
            isLoading -> ModerationLoadingState()
            error != null -> ModerationErrorState(
                message = error.orEmpty(),
                onRetry = { localRefresh++ },
            )
            feedbackItems.isEmpty() -> ModerationEmptyState(
                kicker = "APP FEEDBACK",
                title = if (includeReviewed) "No Feedback Yet" else "Inbox Clear",
                subtitle = if (includeReviewed) {
                    "No user feedback submissions have been recorded."
                } else {
                    "All submitted feedback has been reviewed."
                },
                actionLabel = "Refresh",
                onAction = { localRefresh++ },
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(feedbackItems, key = { it.id }) { item ->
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
                                .padding(16.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.email?.takeIf { it.isNotBlank() } ?: "Anonymous Explorer",
                                        fontFamily = FontFamily.Serif,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.textPrimary,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = formatIsoDate(item.createdAt),
                                        fontSize = 12.sp,
                                        color = palette.textSecondary,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                StatusPill(
                                    text = if (item.isReviewed) "Reviewed" else "New",
                                    color = if (item.isReviewed) palette.goGreen else palette.accent,
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = item.feedbackText,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = palette.textPrimary,
                            )

                            if (!item.isReviewed) {
                                Spacer(modifier = Modifier.height(14.dp))
                                val busy = reviewingId == item.id
                                LahmButton(
                                    text = if (busy) "Marking..." else "Mark Reviewed",
                                    color = palette.primary,
                                    enabled = !busy,
                                    onClick = {
                                        reviewingId = item.id
                                        scope.launch {
                                            runCatching { container.moderationApi.markFeedbackReviewed(item.id) }
                                                .onSuccess {
                                                    onToast("Feedback marked reviewed.")
                                                    localRefresh++
                                                }
                                                .onFailure {
                                                    onToast(it.message ?: "Failed to update feedback.")
                                                }
                                            reviewingId = null
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private suspend fun <T> withStepUpReauth(
    container: AppContainer,
    context: Context,
    passkeyProvider: AndroidPasskeyProvider,
    action: suspend () -> T,
): T {
    return try {
        action()
    } catch (apiEx: ApiException) {
        val msg = apiEx.message.lowercase()
        val needsReauth = apiEx.statusCode == 403 &&
            (msg.contains("reauth_required") || msg.contains("verify your passkey"))
        if (!needsReauth) throw apiEx

        val options = container.authApi.requestPasskeyLoginOptions()
        val credentialJson = passkeyProvider.authenticate(
            activityContext = context,
            optionsJson = options.optionsJson,
        )
        container.authSession.completePasskeyLogin(
            challengeId = options.challengeId,
            credentialJson = credentialJson,
            deviceLabel = currentAndroidDeviceLabel(),
        )
        action()
    }
}

@Composable
private fun InvitesTab(
    container: AppContainer,
    refreshKey: Int,
    onToast: (String) -> Unit,
) {
    val palette = lahmPalette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val passkeyProvider = remember { AndroidPasskeyProvider() }
    var localRefresh by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var invites by remember { mutableStateOf<List<InviteSummaryDto>>(emptyList()) }

    var emailInput by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf("Moderator") }
    var isSending by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }
    var busyInviteId by remember { mutableStateOf<String?>(null) }
    var inviteToRevoke by remember { mutableStateOf<InviteSummaryDto?>(null) }

    LaunchedEffect(refreshKey, localRefresh) {
        isLoading = true
        error = null
        runCatching { container.authSession.getInvites() }
            .onSuccess {
                invites = it
                isLoading = false
            }
            .onFailure {
                error = it.message ?: "Failed to load invites."
                isLoading = false
            }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "invite_form") {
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
                    EditorialKicker(text = "TEAM ACCESS")
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Invite a Moderator",
                        fontFamily = FontFamily.Serif,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                    )

                    if (!formError.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        LahmAlert(
                            alertText = formError.orEmpty(),
                            onDismiss = { formError = null },
                        )
                    }

                    FormGroup(
                        label = "Email Address:",
                        value = emailInput,
                        onValueChange = { emailInput = it },
                        inputTestTag = TestIds.MODERATION_INVITE_EMAIL_INPUT,
                        placeholder = "historian@example.com",
                        enabled = !isSending,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            autoCorrectEnabled = false,
                        ),
                    )

                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Role:",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(start = 2.dp, bottom = 8.dp),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        listOf("Moderator", "Admin").forEach { role ->
                            val isSelected = selectedRole == role
                            Surface(
                                onClick = { if (!isSending) selectedRole = role },
                                shape = RoundedCornerShape(999.dp),
                                color = if (isSelected) palette.primary else palette.surfaceSecondary,
                                contentColor = if (isSelected) palette.onPrimary else palette.textPrimary,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) palette.primary else palette.borderSubtle,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = role,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 10.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    LahmButton(
                        text = if (isSending) "Sending Invite..." else "Send Invite",
                        color = palette.primary,
                        enabled = !isSending && emailInput.isNotBlank(),
                        elevated = true,
                        onClick = {
                            formError = null
                            isSending = true
                            scope.launch {
                                try {
                                    val created = withStepUpReauth(container, context, passkeyProvider) {
                                        container.authSession.createInvite(
                                            email = emailInput.trim(),
                                            role = selectedRole,
                                        )
                                    }
                                    emailInput = ""
                                    onToast("Invite sent to ${created.email}.")
                                    localRefresh++
                                } catch (_: PasskeyCancelledException) {
                                    // Silent cancel
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    formError = t.message ?: "Failed to send invite."
                                } finally {
                                    isSending = false
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(TestIds.MODERATION_INVITE_SEND_BUTTON),
                    )
                }
            }
        }

        when {
            isLoading -> item(key = "invites_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = palette.primary)
                }
            }

            error != null -> item(key = "invites_error") {
                LahmAlert(
                    alertText = error.orEmpty(),
                    onDismiss = { localRefresh++ },
                )
            }

            invites.isEmpty() -> item(key = "invites_empty") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                ) {
                    Text(
                        text = "No invites have been sent yet.",
                        fontSize = 14.sp,
                        color = palette.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                    )
                }
            }

            else -> items(invites, key = { it.id }) { invite ->
                val canManage = !invite.status.equals("Used", ignoreCase = true) &&
                    !invite.status.equals("Revoked", ignoreCase = true)
                val busy = busyInviteId == invite.id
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
                            .padding(16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = invite.email,
                                    fontFamily = FontFamily.Serif,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    LahmCardBadge(text = invite.targetRole)
                                    Text(
                                        text = formatIsoDate(invite.createdAt),
                                        fontSize = 12.sp,
                                        color = palette.textSecondary,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            StatusPill(
                                text = invite.status,
                                color = inviteStatusColor(invite.status),
                            )
                        }

                        if (!invite.expiresAt.isNullOrBlank() && canManage) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Expires ${formatIsoDate(invite.expiresAt.orEmpty())}" +
                                    if (invite.resendCount > 0) " · Resent ${invite.resendCount}×" else "",
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                            )
                        }

                        if (canManage) {
                            Spacer(modifier = Modifier.height(12.dp))
                            LahmDivider()
                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                LahmButton(
                                    text = if (busy) "Working..." else "Resend",
                                    color = palette.tonalButtonBg,
                                    contentColor = palette.tonalButtonText,
                                    enabled = !busy,
                                    onClick = {
                                        busyInviteId = invite.id
                                        scope.launch {
                                            try {
                                                withStepUpReauth(container, context, passkeyProvider) {
                                                    container.authSession.resendInvite(invite.id)
                                                }
                                                onToast("Invite resent to ${invite.email}.")
                                                localRefresh++
                                            } catch (_: PasskeyCancelledException) {
                                                // Silent cancel
                                            } catch (ce: CancellationException) {
                                                throw ce
                                            } catch (t: Throwable) {
                                                onToast(t.message ?: "Failed to resend invite.")
                                            } finally {
                                                busyInviteId = null
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                LahmButton(
                                    text = "Revoke",
                                    color = palette.alert,
                                    enabled = !busy,
                                    onClick = { inviteToRevoke = invite },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    inviteToRevoke?.let { target ->
        ConfirmDialog(
            message = "Revoke the invite for ${target.email}? They will no longer be able to redeem it.",
            onConfirm = {
                busyInviteId = target.id
                scope.launch {
                    runCatching {
                        withStepUpReauth(container, context, passkeyProvider) {
                            container.authSession.revokeInvite(target.id)
                        }
                    }
                        .onSuccess {
                            onToast("Invite revoked.")
                            localRefresh++
                        }
                        .onFailure {
                            onToast(it.message ?: "Failed to revoke invite.")
                        }
                    busyInviteId = null
                }
            },
            onDismiss = { inviteToRevoke = null },
        )
    }
}

@Composable
private fun PasskeysTab(
    container: AppContainer,
    refreshKey: Int,
    onToast: (String) -> Unit,
) {
    val palette = lahmPalette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val passkeyProvider = remember { AndroidPasskeyProvider() }

    var localRefresh by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var passkeys by remember { mutableStateOf<List<PasskeySummaryDto>>(emptyList()) }
    var isAddingPasskey by remember { mutableStateOf(false) }
    var isGeneratingLink by remember { mutableStateOf(false) }
    var deviceLinkCode by remember { mutableStateOf<DeviceLinkCodeResponse?>(null) }
    var revokingId by remember { mutableStateOf<String?>(null) }
    var passkeyToRevoke by remember { mutableStateOf<PasskeySummaryDto?>(null) }

    LaunchedEffect(refreshKey, localRefresh) {
        isLoading = true
        error = null
        runCatching { container.authSession.getPasskeys() }
            .onSuccess {
                passkeys = it
                isLoading = false
            }
            .onFailure {
                error = it.message ?: "Failed to load passkeys."
                isLoading = false
            }
    }

    suspend fun <T> runStepUp(action: suspend () -> T): T =
        withStepUpReauth(container, context, passkeyProvider, action)

    fun addPasskeyOnThisDevice() {
        scope.launch {
            actionError = null
            isAddingPasskey = true
            try {
                val options = runStepUp {
                    container.authSession.requestPasskeyRegisterOptionsForCurrentUser()
                }
                val credentialJson = passkeyProvider.register(
                    activityContext = context,
                    optionsJson = options.optionsJson,
                )
                container.authSession.completePasskeyRegistration(
                    challengeId = options.challengeId,
                    credentialJson = credentialJson,
                    deviceLabel = currentAndroidDeviceLabel(),
                )
                onToast("Passkey added to your account!")
                localRefresh++
            } catch (_: PasskeyCancelledException) {
                // Silent cancel
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                actionError = t.message?.takeIf { it.isNotBlank() }
                    ?: "Failed to register passkey on this device."
            } finally {
                isAddingPasskey = false
            }
        }
    }

    fun generateDeviceLinkCode() {
        scope.launch {
            actionError = null
            isGeneratingLink = true
            try {
                deviceLinkCode = runStepUp {
                    container.authSession.createDeviceLinkCode()
                }
            } catch (_: PasskeyCancelledException) {
                // Silent cancel
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                actionError = t.message?.takeIf { it.isNotBlank() }
                    ?: "Failed to create device link code."
            } finally {
                isGeneratingLink = false
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "passkey_actions") {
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
                    EditorialKicker(text = "PASSWORDLESS CREDENTIALS")
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Your Passkeys",
                        fontFamily = FontFamily.Serif,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Register another passkey on this device or generate a 15-minute link code to enroll another phone or tablet.",
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = palette.textSecondary,
                    )

                    if (!actionError.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        LahmAlert(
                            alertText = actionError.orEmpty(),
                            onDismiss = { actionError = null },
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LahmButton(
                            text = if (isAddingPasskey) "Adding..." else "Add Passkey",
                            color = palette.primary,
                            enabled = !isAddingPasskey && !isGeneratingLink,
                            onClick = { addPasskeyOnThisDevice() },
                            modifier = Modifier.weight(1f),
                        )
                        LahmButton(
                            text = if (isGeneratingLink) "Generating..." else "Link Another Device",
                            color = palette.tonalButtonBg,
                            contentColor = palette.tonalButtonText,
                            enabled = !isAddingPasskey && !isGeneratingLink,
                            onClick = { generateDeviceLinkCode() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag(TestIds.MODERATION_DEVICE_LINK_BUTTON),
                        )
                    }
                }
            }
        }

        when {
            isLoading -> item(key = "passkeys_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = palette.primary)
                }
            }

            error != null -> item(key = "passkeys_error") {
                LahmAlert(
                    alertText = error.orEmpty(),
                    onDismiss = { localRefresh++ },
                )
            }

            passkeys.isEmpty() -> item(key = "passkeys_empty") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                ) {
                    Text(
                        text = "No passkeys are registered yet. Tap Add Passkey above to register this device.",
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = palette.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                    )
                }
            }

            else -> items(passkeys, key = { it.credentialIdBase64Url }) { passkey ->
                val canRevoke = passkeys.size > 1
                val busy = revokingId == passkey.credentialIdBase64Url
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
                            .padding(16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Key,
                                contentDescription = null,
                                tint = palette.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = passkey.name?.takeIf { it.isNotBlank() } ?: "Passkey",
                                    fontFamily = FontFamily.Serif,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Added ${formatIsoDate(passkey.createdAt)}",
                                    fontSize = 12.sp,
                                    color = palette.textSecondary,
                                )
                                Text(
                                    text = if (!passkey.lastUsedAt.isNullOrBlank()) {
                                        "Last used ${formatIsoDate(passkey.lastUsedAt.orEmpty())}"
                                    } else {
                                        "Never used"
                                    },
                                    fontSize = 12.sp,
                                    color = palette.textSecondary,
                                )
                            }
                            if (passkey.isBackedUp) {
                                LahmCardBadge(text = "Synced")
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        LahmDivider()
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (canRevoke) {
                                    passkey.transports.joinToString(", ").ifBlank { "Hardware / platform passkey" }
                                } else {
                                    "At least one passkey is required"
                                },
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            LahmButton(
                                text = if (busy) "Revoking..." else "Revoke",
                                color = palette.alert,
                                enabled = canRevoke && !busy,
                                onClick = { passkeyToRevoke = passkey },
                            )
                        }
                    }
                }
            }
        }
    }

    deviceLinkCode?.let { link ->
        val apiHost = runCatching { android.net.Uri.parse(container.config.apiUrl).host.orEmpty() }
            .getOrDefault("")
            .takeIf { it.isNotBlank() && it != "localhost" && it != "127.0.0.1" && it != "10.0.2.2" }
            ?: "api.lahistoricalmarkers.com"
        val deepLinkUri = "https://$apiHost/invite#${link.code}"
        AlertDialog(
            onDismissRequest = { deviceLinkCode = null },
            containerColor = palette.surface,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = {
                Column {
                    EditorialKicker(text = "LINK ANOTHER DEVICE")
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "15-Minute Device Code",
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = palette.textPrimary,
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "On your other device, open Account & Moderation → Have an invite code? and enter this one-time code:",
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = palette.textSecondary,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.surfaceSecondary)
                            .border(1.5.dp, palette.accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                            .padding(vertical = 16.dp, horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = link.code,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.6.sp,
                            color = palette.textPrimary,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Expires ${formatIsoDateTime(link.expiresAt)}",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LahmButton(
                            text = "Copy Code",
                            color = palette.tonalButtonBg,
                            contentColor = palette.tonalButtonText,
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clip = ClipData.newPlainText("LAHM Device Link Code", link.code)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    clip.description.extras = PersistableBundle().apply {
                                        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                                    }
                                }
                                clipboard?.setPrimaryClip(clip)
                                onToast("Device link code copied!")
                            },
                            modifier = Modifier.weight(1f),
                        )
                        LahmButton(
                            text = "Share",
                            color = palette.primary,
                            onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "Link your Louisiana Historical Markers device with code ${link.code} or open $deepLinkUri",
                                    )
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(shareIntent, "Share Device Link Code"))
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { deviceLinkCode = null }) {
                    Text("Done", color = palette.primary, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }

    passkeyToRevoke?.let { target ->
        ConfirmDialog(
            message = "Revoke passkey \"${target.name?.ifBlank { null } ?: "Passkey"}\"? You will no longer be able to sign in with it.",
            onConfirm = {
                revokingId = target.credentialIdBase64Url
                scope.launch {
                    try {
                        runStepUp {
                            container.authSession.deletePasskey(target.credentialIdBase64Url)
                        }
                        onToast("Passkey revoked.")
                        localRefresh++
                    } catch (_: PasskeyCancelledException) {
                        // Silent cancel
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        onToast(t.message ?: "Failed to revoke passkey.")
                    } finally {
                        revokingId = null
                    }
                }
            },
            onDismiss = { passkeyToRevoke = null },
        )
    }
}

@Composable
private fun DuplicatesTab(
    container: AppContainer,
    refreshKey: Int,
    onEditMarker: (Int) -> Unit,
    onMergeMarkers: ((MarkerDto, MarkerDto) -> Unit)? = null,
    onRequestRefresh: () -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = lahmPalette
    val scope = rememberCoroutineScope()
    val authState by container.authSession.state.collectAsState()
    var showDismissed by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var pairs by remember { mutableStateOf<List<ServerDuplicatePairDto>>(emptyList()) }
    var scannedCount by remember { mutableIntStateOf(0) }
    var llmAvailable by remember { mutableStateOf(false) }
    var verdicts by remember { mutableStateOf<Map<String, SemanticDuplicateVerdict>>(emptyMap()) }
    var judgingKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var busyKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var markerToDelete by remember { mutableStateOf<MarkerDto?>(null) }
    var localRefresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        llmAvailable = OnDeviceIntelligence.isOnDeviceLlmAvailable()
    }

    LaunchedEffect(refreshKey, localRefresh, showDismissed) {
        isLoading = true
        error = null
        try {
            val response = container.moderationApi.getDuplicatePairs(includeDismissed = showDismissed)
            scannedCount = response.scannedCount
            pairs = response.pairs
            isLoading = false
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            error = t.message?.takeIf { it.isNotBlank() } ?: "Failed to scan markers for duplicates."
            isLoading = false
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        FilterToggleRow(
            label = "Show dismissed pairs",
            checked = showDismissed,
            onCheckedChange = { showDismissed = it },
        )

        when {
            isLoading -> ModerationLoadingState()
            error != null -> ModerationErrorState(
                message = error.orEmpty(),
                onRetry = { localRefresh++ },
            )
            pairs.isEmpty() -> ModerationEmptyState(
                kicker = "DUPLICATE AUDIT",
                title = "No Suspected Duplicates",
                subtitle = "Scanned $scannedCount approved markers across Louisiana — no active duplicates found.",
                actionLabel = "Scan Again",
                onAction = { localRefresh++ },
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "duplicates_summary") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            EditorialKicker(text = "${pairs.size} SUSPECTED ${if (pairs.size == 1) "PAIR" else "PAIRS"}")
                            Text(
                                text = "Scanned $scannedCount approved markers",
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                            )
                        }
                        Surface(
                            onClick = { localRefresh++ },
                            shape = RoundedCornerShape(999.dp),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Rescan",
                                    tint = palette.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "Rescan",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.primary,
                                )
                            }
                        }
                    }
                }

                items(pairs, key = { it.pairKey }) { pair ->
                    val pairKey = pair.pairKey
                    val verdict = verdicts[pairKey]
                    val isJudging = pairKey in judgingKeys
                    val isBusy = pairKey in busyKeys
                    val confColor = when (pair.parsedConfidence) {
                        DuplicateConfidence.HIGH -> palette.alert
                        DuplicateConfidence.MEDIUM -> palette.warning
                        DuplicateConfidence.LOW -> palette.textSecondary
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = palette.surface,
                        border = BorderStroke(
                            1.dp,
                            if (pair.isDismissed) palette.borderSubtle else confColor.copy(alpha = 0.35f),
                        ),
                        shadowElevation = 2.dp,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                StatusPill(text = pair.confidence, color = confColor)
                                if (pair.isDismissed) {
                                    StatusPill(text = "Dismissed", color = palette.textSecondary)
                                }
                                Text(
                                    text = pair.reason,
                                    fontSize = 12.sp,
                                    color = palette.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            if (verdict != null) {
                                val vColor = when (verdict.kind) {
                                    SemanticVerdictKind.LIKELY_DUPLICATE -> palette.alert
                                    SemanticVerdictKind.SAME_SITE_DIFFERENT_PLAQUE -> palette.goGreen
                                    SemanticVerdictKind.DISTINCT -> palette.textSecondary
                                }
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = vColor.copy(alpha = 0.12f),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.AutoAwesome,
                                            contentDescription = null,
                                            tint = vColor,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = "${verdict.kind.label}: ${verdict.reason}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = vColor,
                                        )
                                    }
                                }
                            } else if (llmAvailable) {
                                Surface(
                                    onClick = {
                                        scope.launch {
                                            judgingKeys = judgingKeys + pairKey
                                            val result = OnDeviceIntelligence.judgeDuplicate(
                                                nameA = pair.first.name,
                                                descriptionA = pair.first.description,
                                                ocrTextA = null,
                                                nameB = pair.second.name,
                                                descriptionB = pair.second.description,
                                                distanceMeters = pair.distanceMeters,
                                            )
                                            if (result != null) {
                                                verdicts = verdicts + (pairKey to result)
                                            } else {
                                                onToast("On-device AI isn't ready on this device right now.")
                                            }
                                            judgingKeys = judgingKeys - pairKey
                                        }
                                    },
                                    enabled = !isJudging,
                                    shape = RoundedCornerShape(999.dp),
                                    color = palette.accent.copy(alpha = 0.22f),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (isJudging) {
                                            CircularProgressIndicator(
                                                color = palette.primary,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(13.dp),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.AutoAwesome,
                                                contentDescription = null,
                                                tint = palette.primary,
                                                modifier = Modifier.size(13.dp),
                                            )
                                        }
                                        Text(
                                            text = if (isJudging) "Comparing on-device..." else "Compare with On-Device AI",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.primary,
                                        )
                                    }
                                }
                            }

                            DuplicateMarkerRow(
                                marker = pair.first,
                                photosBaseUrl = container.config.photosUrl,
                                onReview = { onEditMarker(pair.first.id) },
                                onDelete = if (!pair.first.isApproved || authState.user?.isAdmin == true) {
                                    { markerToDelete = pair.first }
                                } else null,
                            )

                            LahmDivider()

                            DuplicateMarkerRow(
                                marker = pair.second,
                                photosBaseUrl = container.config.photosUrl,
                                onReview = { onEditMarker(pair.second.id) },
                                onDelete = if (!pair.second.isApproved || authState.user?.isAdmin == true) {
                                    { markerToDelete = pair.second }
                                } else null,
                            )

                            LahmDivider()

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (onMergeMarkers != null) {
                                    Surface(
                                        onClick = { onMergeMarkers(pair.first, pair.second) },
                                        enabled = !isBusy,
                                        shape = RoundedCornerShape(999.dp),
                                        color = palette.primary,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag(TestIds.DUPLICATE_MERGE_BUTTON),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(vertical = 8.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.CallMerge,
                                                contentDescription = null,
                                                tint = palette.onPrimary,
                                                modifier = Modifier.size(15.dp),
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = "Merge",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.onPrimary,
                                            )
                                        }
                                    }
                                }

                                if (pair.isDismissed) {
                                    Surface(
                                        onClick = {
                                            scope.launch {
                                                busyKeys = busyKeys + pairKey
                                                runCatching {
                                                    container.moderationApi.restoreDismissedDuplicate(
                                                        pair.first.id,
                                                        pair.second.id,
                                                    )
                                                }.onSuccess {
                                                    onToast("Restored pair #${pair.first.id} & #${pair.second.id}.")
                                                    localRefresh++
                                                }.onFailure { t ->
                                                    onToast(t.message ?: "Failed to restore pair.")
                                                }
                                                busyKeys = busyKeys - pairKey
                                            }
                                        },
                                        enabled = !isBusy,
                                        shape = RoundedCornerShape(999.dp),
                                        color = palette.goGreen.copy(alpha = 0.16f),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(vertical = 8.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Restore,
                                                contentDescription = null,
                                                tint = palette.goGreen,
                                                modifier = Modifier.size(15.dp),
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = if (isBusy) "Restoring..." else "Restore",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.goGreen,
                                            )
                                        }
                                    }
                                } else {
                                    Surface(
                                        onClick = {
                                            scope.launch {
                                                busyKeys = busyKeys + pairKey
                                                runCatching {
                                                    container.moderationApi.dismissDuplicates(
                                                        listOf(pair.first.id, pair.second.id),
                                                    )
                                                }.onSuccess {
                                                    onToast("Marked #${pair.first.id} & #${pair.second.id} as not duplicates.")
                                                    localRefresh++
                                                }.onFailure { t ->
                                                    onToast(t.message ?: "Failed to mark pair as not duplicates.")
                                                }
                                                busyKeys = busyKeys - pairKey
                                            }
                                        },
                                        enabled = !isBusy,
                                        shape = RoundedCornerShape(999.dp),
                                        color = palette.surfaceSecondary,
                                        border = BorderStroke(1.dp, palette.borderSubtle),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag(TestIds.DUPLICATE_NOT_DUPLICATES_BUTTON),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(vertical = 8.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ThumbUp,
                                                contentDescription = null,
                                                tint = palette.textSecondary,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = if (isBusy) "Saving..." else "Not Duplicates",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.textSecondary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    markerToDelete?.let { target ->
        if (target.hasSubmitter && !target.isRejected) {
            DeleteMarkerReasonDialog(
                markerId = target.id,
                markerName = target.name.ifBlank { "Marker #${target.id}" },
                submitterDisplayName = target.submittedByDisplayName,
                onConfirmDelete = { reason ->
                    markerToDelete = null
                    scope.launch {
                        runCatching { container.moderationApi.deleteMarker(target.id, reason = reason) }
                            .onSuccess {
                                onToast("Deleted \"${target.name.ifBlank { "Marker #${target.id}" }}\".")
                                onRequestRefresh()
                                localRefresh++
                            }
                            .onFailure { t ->
                                onToast(t.message ?: "Failed to delete marker.")
                            }
                    }
                },
                onDismiss = { markerToDelete = null },
            )
        } else {
            ConfirmDialog(
                message = "Delete \"${target.name.ifBlank { "Marker #${target.id}" }}\" (#${target.id})? This action cannot be undone.",
                onConfirm = {
                    scope.launch {
                        runCatching { container.moderationApi.deleteMarker(target.id, reason = null) }
                            .onSuccess {
                                onToast("Deleted \"${target.name.ifBlank { "Marker #${target.id}" }}\".")
                                onRequestRefresh()
                                localRefresh++
                            }
                            .onFailure { t ->
                                onToast(t.message ?: "Failed to delete marker.")
                            }
                    }
                },
                onDismiss = { markerToDelete = null },
            )
        }
    }
}

@Composable
private fun DuplicateMarkerRow(
    marker: MarkerDto,
    photosBaseUrl: String,
    onReview: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val palette = lahmPalette
    val photoUrls = marker.displayPhotoUrls(photosBaseUrl)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surfaceSecondary)
                    .border(1.dp, palette.borderSubtle, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (photoUrls.isNotEmpty()) {
                    AsyncImage(
                        model = photoUrls.first(),
                        contentDescription = marker.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    MarkerIconPlaque(type = marker.type, size = 24.dp)
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = marker.name.ifBlank { "Marker #${marker.id}" },
                    fontFamily = FontFamily.Serif,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (marker.description.isNotBlank()) {
                    Text(
                        text = marker.description,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        color = palette.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "#${marker.id} • ${String.format(Locale.US, "%.4f, %.4f", marker.latitude, marker.longitude)}",
                    fontSize = 11.5.sp,
                    color = palette.textSecondary,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                onClick = onReview,
                shape = RoundedCornerShape(999.dp),
                color = palette.tonalButtonBg,
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 7.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = null,
                        tint = palette.tonalButtonText,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Review",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.tonalButtonText,
                    )
                }
            }

            if (onDelete != null) Surface(
                onClick = onDelete,
                shape = RoundedCornerShape(999.dp),
                color = palette.alert.copy(alpha = 0.14f),
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 7.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = null,
                        tint = palette.alert,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Delete",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.alert,
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = lahmPalette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = palette.textSecondary,
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onPrimary,
                checkedTrackColor = palette.primary,
                uncheckedThumbColor = palette.textSecondary,
                uncheckedTrackColor = palette.surfaceSecondary,
                uncheckedBorderColor = palette.borderSubtle,
            ),
        )
    }
}

@Composable
private fun StatusPill(
    text: String,
    color: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun ModerationLoadingState() {
    val palette = lahmPalette
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(color = palette.primary)
    }
}

@Composable
private fun ModerationErrorState(
    message: String,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LahmAlert(alertText = message)
        Spacer(modifier = Modifier.height(12.dp))
        LahmButton(
            text = "Try Again",
            color = lahmPalette.primary,
            onClick = onRetry,
        )
    }
}

@Composable
private fun ModerationEmptyState(
    kicker: String,
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val palette = lahmPalette
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.borderSubtle),
            shadowElevation = 2.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = palette.goGreen,
                    modifier = Modifier.size(38.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                EditorialKicker(text = kicker)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = title,
                    fontFamily = FontFamily.Serif,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = subtitle,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(18.dp))
                LahmButton(
                    text = actionLabel,
                    color = palette.tonalButtonBg,
                    contentColor = palette.tonalButtonText,
                    onClick = onAction,
                )
            }
        }
    }
}

@Composable
private fun inviteStatusColor(status: String): Color {
    val palette = lahmPalette
    return when (status.lowercase(Locale.US)) {
        "used" -> palette.goGreen
        "sent" -> palette.primary
        "pending" -> palette.warning
        "revoked" -> palette.alert
        else -> palette.textSecondary
    }
}

private val DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

private val DATE_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a", Locale.US)

private fun formatIsoDate(raw: String): String {
    if (raw.isBlank()) return ""
    return parseIsoInstant(raw)
        ?.atZone(ZoneId.systemDefault())
        ?.format(DATE_FORMATTER)
        ?: raw.take(10)
}

private fun formatIsoDateTime(raw: String): String {
    if (raw.isBlank()) return ""
    return parseIsoInstant(raw)
        ?.atZone(ZoneId.systemDefault())
        ?.format(DATE_TIME_FORMATTER)
        ?: raw.take(16)
}

private fun parseIsoInstant(raw: String): Instant? =
    runCatching { OffsetDateTime.parse(raw).toInstant() }
        .recoverCatching { Instant.parse(raw) }
        .getOrNull()

@Composable
private fun RejectedMarkersTab(
    container: AppContainer,
    refreshKey: Int,
    onEditMarker: (Int) -> Unit,
    refresh: () -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = lahmPalette
    val scope = rememberCoroutineScope()
    var markers by remember { mutableStateOf<List<MarkerDto>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf<MarkerDto?>(null) }
    var deleting by remember { mutableStateOf(false) }
    LaunchedEffect(refreshKey) {
        error = null
        runCatching { container.moderationApi.getRejectedMarkers(container.authSession.getValidAccessToken()) }
            .onSuccess { markers = it }
            .onFailure { error = it.message ?: "Couldn’t load rejected markers." }
    }
    when {
        error != null -> ModerationErrorState(error.orEmpty(), refresh)
        markers == null -> ModerationLoadingState()
        markers.isNullOrEmpty() -> ModerationEmptyState(
            "REJECTED", "No rejected markers", "Rejected submissions will appear here.", "Refresh", refresh,
        )
        else -> LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(markers.orEmpty(), key = { it.id }) { marker ->
                Surface(
                    onClick = { onEditMarker(marker.id) },
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PendingMarkerThumbnail(marker, marker.displayPhotoUrls(container.config.photosUrl))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(marker.name.ifBlank { "Marker #${marker.id}" }, fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.Bold, color = palette.textPrimary)
                                marker.rejectedAt?.let { Text("Rejected ${formatIsoDate(it)}", color = palette.textSecondary) }
                                StatusPill(marker.submittedByDisplayName ?: if (marker.hasSubmitter) "Registered" else "Anonymous", palette.primary)
                            }
                        }
                        marker.rejectionReason?.let { Text(it, color = palette.textSecondary) }
                        TextButton(
                            onClick = { target = marker },
                            enabled = !deleting,
                            modifier = Modifier.testTag(TestIds.MODERATION_DELETE_PERMANENTLY_BUTTON),
                        ) { Text("Delete Permanently", color = palette.alert) }
                    }
                }
            }
        }
    }
    target?.let { marker ->
        ConfirmDialog(
            message = "Permanently delete ${marker.name} (#${marker.id})? This cannot be undone.",
            onDismiss = { target = null },
            onConfirm = {
                target = null
                deleting = true
                scope.launch {
                    runCatching { container.moderationApi.deleteMarker(marker.id) }
                        .onSuccess { refresh() }
                        .onFailure { onToast(it.message ?: "Couldn’t delete marker.") }
                    deleting = false
                }
            },
        )
    }
}
