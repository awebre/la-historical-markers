package com.austinwebre.lahistoricalmarkers.android.components

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.austinwebre.lahistoricalmarkers.android.theme.LahmColors
import com.austinwebre.lahistoricalmarkers.android.theme.lahmPalette
import com.austinwebre.lahistoricalmarkers.model.MarkerType
import com.austinwebre.lahistoricalmarkers.model.RegionDto
import com.austinwebre.lahistoricalmarkers.model.UserLocationDto
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.CameraMoveStartedReason
import com.google.maps.android.compose.DragState
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapType
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition as MlCameraPosition
import org.maplibre.android.camera.CameraUpdateFactory as MlCameraUpdateFactory
import org.maplibre.android.geometry.LatLng as MlLatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView as MlMapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import kotlin.math.abs
import kotlin.math.ln

private const val OPENFREEMAP_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
private const val ML_PINS_SOURCE = "lahm-pins-source"
private const val ML_PINS_LAYER = "lahm-pins-layer"
private const val ML_USER_SOURCE = "lahm-user-source"
private const val ML_USER_LAYER = "lahm-user-layer"
private const val ICON_OFFICIAL = "pin-official"
private const val ICON_OTHER = "pin-other"
private const val ICON_SINGLE = "pin-single"
private const val ICON_DRAFT = "pin-draft"
private const val ICON_USER = "user-location-dot"
private const val DRAFT_PIN_COLOR_INT = 0xFFC66A20.toInt()

data class MapPin(
    val id: Int,
    val title: String,
    val snippet: String = "",
    val latitude: Double,
    val longitude: Double,
    val type: MarkerType = MarkerType.OFFICIAL,
    val isDraft: Boolean = false,
)

fun hasGoogleMapsApiKey(context: Context): Boolean {
    return runCatching {
        @Suppress("DEPRECATION")
        val appInfo = context.packageManager.getApplicationInfo(
            context.packageName,
            PackageManager.GET_META_DATA,
        )
        val key = appInfo.metaData?.getString("com.google.android.geo.API_KEY")
        !key.isNullOrBlank()
    }.getOrDefault(false)
}

private fun regionToZoom(delta: Double): Float {
    val safeDelta = delta.coerceAtLeast(0.0005)
    return (ln(360.0 / safeDelta) / ln(2.0)).toFloat().coerceIn(3f, 19f)
}

/**
 * Draws the unified Rounded Roadside Sign Post cast-metal plaque silhouette:
 * smoothly filleted arched crown, softly rounded plaque body, concave-filleted pedestal post,
 * antique-brass outer rim, inner hairline, crown medallion, and crisp inscription bars.
 * Used identically by both Google Maps and MapLibre, anchored at (0.5, 1.0).
 */
private fun createPlaquePinBitmap(colorInt: Int): Bitmap {
    val width = 88
    val height = 104
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)

    // Single seamless continuous silhouette matching iOS RoadsideSignPostShape
    val plaquePath = AndroidPath().apply {
        moveTo(26f, 20f)
        cubicTo(30f, 20f, 32f, 7f, 44f, 7f)
        cubicTo(56f, 7f, 58f, 20f, 62f, 20f)
        lineTo(65f, 20f)
        cubicTo(72.5f, 20f, 78f, 25.5f, 78f, 33f)
        lineTo(78f, 57f)
        cubicTo(78f, 64.5f, 72.5f, 70f, 65f, 70f)
        lineTo(55f, 70f)
        cubicTo(51.5f, 70f, 50f, 72.5f, 50f, 76f)
        lineTo(49f, 93f)
        cubicTo(49f, 96.5f, 46.8f, 98f, 44f, 98f)
        cubicTo(41.2f, 98f, 39f, 96.5f, 39f, 93f)
        lineTo(38f, 76f)
        cubicTo(38f, 72.5f, 36.5f, 70f, 33f, 70f)
        lineTo(23f, 70f)
        cubicTo(15.5f, 70f, 10f, 64.5f, 10f, 57f)
        lineTo(10f, 33f)
        cubicTo(10f, 25.5f, 15.5f, 20f, 23f, 20f)
        close()
    }

    // Soft cast shadow for separation over map tiles
    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(65, 23, 18, 13)
        style = Paint.Style.FILL
    }
    canvas.save()
    canvas.translate(0f, 2.5f)
    canvas.drawPath(plaquePath, shadowPaint)
    canvas.restore()

    // Outer antique-brass rim (drawn underneath fill so inner half clips cleanly — zero seam)
    val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = LahmColors.PlaqueBrass.toArgb()
        style = Paint.Style.STROKE
        strokeWidth = 6.4f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    canvas.drawPath(plaquePath, rimPaint)

    // Cast-metal plaque fill
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorInt
        style = Paint.Style.FILL
    }
    canvas.drawPath(plaquePath, fillPaint)

    // Softly rounded inner antique-brass hairline inset
    val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(82, 212, 170, 99)
        style = Paint.Style.STROKE
        strokeWidth = 1.2f
    }
    canvas.drawRoundRect(RectF(16.5f, 26.5f, 71.5f, 63.5f), 9f, 9f, innerRimPaint)

    // Antique-brass medallion dot at the arched crown
    val brassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = LahmColors.PlaqueBrass.toArgb()
        style = Paint.Style.FILL
    }
    canvas.drawCircle(44f, 18.5f, 4.2f, brassPaint)

    // Crisp horizontal inscription lines inside the plaque
    val linePrimaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(220, 250, 246, 240)
        style = Paint.Style.FILL
    }
    val lineSecondaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(180, 250, 246, 240)
        style = Paint.Style.FILL
    }
    canvas.drawRoundRect(RectF(25.5f, 38.5f, 62.5f, 43.5f), 2.5f, 2.5f, linePrimaryPaint)
    canvas.drawRoundRect(RectF(31.5f, 49.5f, 56.5f, 54.0f), 2.25f, 2.25f, lineSecondaryPaint)

    // Subtle vertical fluted brass highlight down the cast-metal post
    val flutePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(96, 212, 170, 99)
        style = Paint.Style.STROKE
        strokeWidth = 1.6f
        strokeCap = Paint.Cap.ROUND
    }
    canvas.drawLine(44f, 73.5f, 44f, 92.5f, flutePaint)

    return bitmap
}

private fun createUserDotBitmap(): Bitmap {
    val size = 48
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val c = size / 2f
    val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(60, 43, 125, 233)
        style = Paint.Style.FILL
    }
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = LahmColors.UserDotBlue.toArgb()
        style = Paint.Style.FILL
    }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = LahmColors.PlaqueRim.toArgb()
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    canvas.drawCircle(c, c, c - 2f, haloPaint)
    canvas.drawCircle(c, c, 11.5f, fillPaint)
    canvas.drawCircle(c, c, 11.5f, strokePaint)
    return bitmap
}

private fun createColoredPinBitmapDescriptor(colorInt: Int): BitmapDescriptor? =
    runCatching {
        BitmapDescriptorFactory.fromBitmap(createPlaquePinBitmap(colorInt))
    }.getOrNull()

@Composable
fun LahmMapView(
    region: RegionDto,
    modifier: Modifier = Modifier,
    regionVersion: Int = 0,
    pins: List<MapPin> = emptyList(),
    singlePin: UserLocationDto? = null,
    singlePinDraggable: Boolean = false,
    onSinglePinDragEnd: ((UserLocationDto) -> Unit)? = null,
    onMapClick: ((UserLocationDto) -> Unit)? = null,
    onPinCalloutClick: ((MapPin) -> Unit)? = null,
    onCameraMove: ((RegionDto) -> Unit)? = null,
    onCameraMovingChange: ((Boolean) -> Unit)? = null,
    onRegionChangeComplete: ((RegionDto) -> Unit)? = null,
    showsUserLocation: Boolean = false,
    userLocation: UserLocationDto? = null,
    isHybrid: Boolean = false,
    onPinClick: ((MapPin) -> Unit)? = null,
    onMapTap: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val useGoogleMaps = remember(context) { hasGoogleMapsApiKey(context) }

    if (useGoogleMaps) {
        GoogleMapsImpl(
            region = region,
            regionVersion = regionVersion,
            pins = pins,
            singlePin = singlePin,
            singlePinDraggable = singlePinDraggable,
            onSinglePinDragEnd = onSinglePinDragEnd,
            onMapClick = onMapClick,
            onPinClick = onPinClick,
            onMapTap = onMapTap,
            onPinCalloutClick = onPinCalloutClick,
            onCameraMove = onCameraMove,
            onCameraMovingChange = onCameraMovingChange,
            onRegionChangeComplete = onRegionChangeComplete,
            showsUserLocation = showsUserLocation,
            isHybrid = isHybrid,
            modifier = modifier,
        )
    } else {
        MapLibreMapImpl(
            region = region,
            regionVersion = regionVersion,
            pins = pins,
            singlePin = singlePin,
            singlePinDraggable = singlePinDraggable,
            onSinglePinDragEnd = onSinglePinDragEnd,
            onMapClick = onMapClick,
            onPinClick = onPinClick,
            onMapTap = onMapTap,
            onPinCalloutClick = onPinCalloutClick,
            onCameraMove = onCameraMove,
            onCameraMovingChange = onCameraMovingChange,
            onRegionChangeComplete = onRegionChangeComplete,
            showsUserLocation = showsUserLocation,
            userLocation = userLocation,
            modifier = modifier,
        )
    }
}

@Composable
fun MapWithBorder(
    region: RegionDto,
    modifier: Modifier = Modifier,
    regionVersion: Int = 0,
    pins: List<MapPin> = emptyList(),
    singlePin: UserLocationDto? = null,
    singlePinDraggable: Boolean = false,
    onSinglePinDragEnd: ((UserLocationDto) -> Unit)? = null,
    onMapClick: ((UserLocationDto) -> Unit)? = null,
    onPinCalloutClick: ((MapPin) -> Unit)? = null,
    onCameraMove: ((RegionDto) -> Unit)? = null,
    onCameraMovingChange: ((Boolean) -> Unit)? = null,
    onRegionChangeComplete: ((RegionDto) -> Unit)? = null,
    showsUserLocation: Boolean = false,
    userLocation: UserLocationDto? = null,
    isHybrid: Boolean = false,
) {
    val palette = lahmPalette
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .border(BorderStroke(1.5.dp, palette.accent.copy(alpha = 0.55f)), RoundedCornerShape(14.dp)),
    ) {
        LahmMapView(
            region = region,
            regionVersion = regionVersion,
            pins = pins,
            singlePin = singlePin,
            singlePinDraggable = singlePinDraggable,
            onSinglePinDragEnd = onSinglePinDragEnd,
            onMapClick = onMapClick,
            onPinCalloutClick = onPinCalloutClick,
            onCameraMove = onCameraMove,
            onCameraMovingChange = onCameraMovingChange,
            onRegionChangeComplete = onRegionChangeComplete,
            showsUserLocation = showsUserLocation,
            userLocation = userLocation,
            isHybrid = isHybrid,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun GoogleMapsImpl(
    region: RegionDto,
    regionVersion: Int,
    pins: List<MapPin>,
    singlePin: UserLocationDto?,
    singlePinDraggable: Boolean,
    onSinglePinDragEnd: ((UserLocationDto) -> Unit)?,
    onMapClick: ((UserLocationDto) -> Unit)?,
    onPinClick: ((MapPin) -> Unit)?,
    onMapTap: (() -> Unit)?,
    onPinCalloutClick: ((MapPin) -> Unit)?,
    onCameraMove: ((RegionDto) -> Unit)?,
    onCameraMovingChange: ((Boolean) -> Unit)?,
    onRegionChangeComplete: ((RegionDto) -> Unit)?,
    showsUserLocation: Boolean,
    isHybrid: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(
            LatLng(region.latitude, region.longitude),
            regionToZoom(region.latitudeDelta),
        )
    }

    var hasRenderedFirstCamera by remember { mutableStateOf(false) }

    LaunchedEffect(regionVersion) {
        if (!hasRenderedFirstCamera) {
            hasRenderedFirstCamera = true
            cameraPositionState.position = CameraPosition.fromLatLngZoom(
                LatLng(region.latitude, region.longitude),
                regionToZoom(region.latitudeDelta),
            )
        } else {
            runCatching {
                cameraPositionState.animate(
                    CameraUpdateFactory.newLatLngZoom(
                        LatLng(region.latitude, region.longitude),
                        regionToZoom(region.latitudeDelta),
                    ),
                )
            }
        }
    }

    val latestOnCameraMove by rememberUpdatedState(onCameraMove)
    val latestOnCameraMovingChange by rememberUpdatedState(onCameraMovingChange)
    val latestOnRegionChange by rememberUpdatedState(onRegionChangeComplete)
    var isUserCameraGesture by remember { mutableStateOf(false) }

    fun currentCameraRegion(): RegionDto {
        val bounds = cameraPositionState.projection?.visibleRegion?.latLngBounds
        val center = cameraPositionState.position.target
        val latDelta = if (bounds != null) {
            abs(bounds.northeast.latitude - bounds.southwest.latitude).coerceAtLeast(0.001)
        } else {
            region.latitudeDelta
        }
        val lngDelta = if (bounds != null) {
            abs(bounds.northeast.longitude - bounds.southwest.longitude).coerceAtLeast(0.001)
        } else {
            region.longitudeDelta
        }
        return RegionDto(
            latitude = center.latitude,
            longitude = center.longitude,
            latitudeDelta = latDelta,
            longitudeDelta = lngDelta,
        )
    }

    LaunchedEffect(cameraPositionState.position) {
        if (cameraPositionState.isMoving && isUserCameraGesture) {
            latestOnCameraMove?.invoke(currentCameraRegion())
        }
    }

    LaunchedEffect(cameraPositionState.isMoving) {
        if (cameraPositionState.isMoving) {
            val fromGesture = cameraPositionState.cameraMoveStartedReason == CameraMoveStartedReason.GESTURE
            isUserCameraGesture = fromGesture
            if (fromGesture) {
                latestOnCameraMovingChange?.invoke(true)
            }
        } else {
            val settled = currentCameraRegion()
            val wasUserGesture = isUserCameraGesture
            isUserCameraGesture = false
            if (wasUserGesture) {
                latestOnCameraMovingChange?.invoke(false)
                latestOnCameraMove?.invoke(settled)
            }
            latestOnRegionChange?.invoke(settled)
        }
    }

    val locationEnabled = showsUserLocation && hasLocationPermission(context)
    val latestOnMapClick by rememberUpdatedState(onMapClick)
    val latestOnMapTap by rememberUpdatedState(onMapTap)

    GoogleMap(
        modifier = modifier,
        cameraPositionState = cameraPositionState,
        properties = MapProperties(
            isMyLocationEnabled = locationEnabled,
            mapType = if (isHybrid) MapType.HYBRID else MapType.NORMAL,
        ),
        uiSettings = MapUiSettings(
            myLocationButtonEnabled = false,
            zoomControlsEnabled = false,
            compassEnabled = false,
        ),
        onMapClick = { latLng ->
            latestOnMapTap?.invoke()
            latestOnMapClick?.invoke(UserLocationDto(latLng.latitude, latLng.longitude))
        },
    ) {
        val officialIcon = remember { createColoredPinBitmapDescriptor(LahmColors.PinOfficial.toArgb()) }
        val otherIcon = remember { createColoredPinBitmapDescriptor(LahmColors.PinOther.toArgb()) }
        val draftIcon = remember { createColoredPinBitmapDescriptor(DRAFT_PIN_COLOR_INT) }
        val singleIcon = remember { createColoredPinBitmapDescriptor(LahmColors.PinAlert.toArgb()) }

        pins.forEach { pin ->
            val state = rememberUpdatedMarkerState(position = LatLng(pin.latitude, pin.longitude))
            Marker(
                state = state,
                title = pin.title,
                snippet = pin.snippet.ifBlank { null },
                icon = when {
                    pin.isDraft -> draftIcon
                    pin.type == MarkerType.OFFICIAL -> officialIcon
                    else -> otherIcon
                },
                anchor = Offset(0.5f, 1.0f),
                onClick = {
                    onPinClick?.invoke(pin)
                    onPinClick != null
                },
                onInfoWindowClick = { onPinCalloutClick?.invoke(pin) },
            )
        }

        if (singlePin != null) {
            val singleState = rememberUpdatedMarkerState(
                position = LatLng(singlePin.latitude, singlePin.longitude),
            )
            val latestDragEnd by rememberUpdatedState(onSinglePinDragEnd)
            LaunchedEffect(singleState.dragState) {
                if (singlePinDraggable && singleState.dragState == DragState.END) {
                    val pos = singleState.position
                    latestDragEnd?.invoke(UserLocationDto(pos.latitude, pos.longitude))
                }
            }
            Marker(
                state = singleState,
                draggable = singlePinDraggable,
                icon = singleIcon ?: officialIcon,
                anchor = Offset(0.5f, 1.0f),
            )
        }
    }
}

/**
 * Real interactive MapLibre Native vector map (OpenFreeMap Liberty tiles) used automatically
 * as a zero-API-key fallback whenever GOOGLE_MAPS_API_KEY is not configured.
 */
@Composable
private fun MapLibreMapImpl(
    region: RegionDto,
    regionVersion: Int,
    pins: List<MapPin>,
    singlePin: UserLocationDto?,
    singlePinDraggable: Boolean,
    onSinglePinDragEnd: ((UserLocationDto) -> Unit)?,
    onMapClick: ((UserLocationDto) -> Unit)?,
    onPinClick: ((MapPin) -> Unit)?,
    onMapTap: (() -> Unit)?,
    onPinCalloutClick: ((MapPin) -> Unit)?,
    onCameraMove: ((RegionDto) -> Unit)?,
    onCameraMovingChange: ((Boolean) -> Unit)?,
    onRegionChangeComplete: ((RegionDto) -> Unit)?,
    showsUserLocation: Boolean,
    userLocation: UserLocationDto?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = lahmPalette

    remember(context) { MapLibre.getInstance(context) }

    val mapView = remember {
        MlMapView(context).apply { onCreate(null) }
    }

    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var styleReady by remember { mutableStateOf(false) }
    var openCalloutPin by remember { mutableStateOf<MapPin?>(null) }

    val latestPinClick by rememberUpdatedState(onPinClick)
    LaunchedEffect(pins) {
        if (openCalloutPin !in pins) openCalloutPin = null
    }
    val latestPins by rememberUpdatedState(pins)
    val latestSingleDraggable by rememberUpdatedState(singlePinDraggable)
    val latestOnSinglePinDragEnd by rememberUpdatedState(onSinglePinDragEnd)
    val latestOnMapClick by rememberUpdatedState(onMapClick)
    val latestOnMapTap by rememberUpdatedState(onMapTap)
    val latestOnCameraMove by rememberUpdatedState(onCameraMove)
    val latestOnCameraMovingChange by rememberUpdatedState(onCameraMovingChange)
    val latestOnRegionChange by rememberUpdatedState(onRegionChangeComplete)

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            mapView.onStart()
        }
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            mapView.onResume()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { map ->
            mapLibreMap = map
            map.uiSettings.isAttributionEnabled = true
            map.uiSettings.isLogoEnabled = false
            map.uiSettings.isCompassEnabled = false

            val initialZoom = (regionToZoom(region.longitudeDelta) - 1.0f).coerceIn(3f, 18f).toDouble()
            map.cameraPosition = MlCameraPosition.Builder()
                .target(MlLatLng(region.latitude, region.longitude))
                .zoom(initialZoom)
                .build()

            map.setStyle(Style.Builder().fromUri(OPENFREEMAP_STYLE_URL)) { style ->
                style.addImage(ICON_OFFICIAL, createPlaquePinBitmap(LahmColors.PinOfficial.toArgb()))
                style.addImage(ICON_OTHER, createPlaquePinBitmap(LahmColors.PinOther.toArgb()))
                style.addImage(ICON_DRAFT, createPlaquePinBitmap(DRAFT_PIN_COLOR_INT))
                style.addImage(ICON_SINGLE, createPlaquePinBitmap(LahmColors.PinAlert.toArgb()))
                style.addImage(ICON_USER, createUserDotBitmap())

                style.addSource(GeoJsonSource(ML_USER_SOURCE))
                style.addLayer(
                    SymbolLayer(ML_USER_LAYER, ML_USER_SOURCE).withProperties(
                        PropertyFactory.iconImage(ICON_USER),
                        PropertyFactory.iconAllowOverlap(true),
                        PropertyFactory.iconIgnorePlacement(true),
                    ),
                )

                style.addSource(GeoJsonSource(ML_PINS_SOURCE))
                style.addLayer(
                    SymbolLayer(ML_PINS_LAYER, ML_PINS_SOURCE).withProperties(
                        PropertyFactory.iconImage(Expression.get("icon")),
                        PropertyFactory.iconAnchor("bottom"),
                        PropertyFactory.iconAllowOverlap(true),
                        PropertyFactory.iconIgnorePlacement(true),
                    ),
                )
                styleReady = true
            }

            var isUserCameraGesture = false

            map.addOnCameraMoveStartedListener { reason ->
                isUserCameraGesture =
                    reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE
                if (isUserCameraGesture) {
                    latestOnCameraMovingChange?.invoke(true)
                }
            }

            map.addOnCameraMoveListener {
                if (!isUserCameraGesture) return@addOnCameraMoveListener
                val bounds = map.projection.visibleRegion.latLngBounds
                val center = map.cameraPosition.target ?: return@addOnCameraMoveListener
                val latDelta = abs(bounds.latitudeNorth - bounds.latitudeSouth).coerceAtLeast(0.001)
                val lngDelta = abs(bounds.longitudeEast - bounds.longitudeWest).coerceAtLeast(0.001)
                latestOnCameraMove?.invoke(
                    RegionDto(
                        latitude = center.latitude,
                        longitude = center.longitude,
                        latitudeDelta = latDelta,
                        longitudeDelta = lngDelta,
                    ),
                )
            }

            map.addOnCameraIdleListener {
                val wasUserGesture = isUserCameraGesture
                isUserCameraGesture = false
                val bounds = map.projection.visibleRegion.latLngBounds
                val center = map.cameraPosition.target ?: return@addOnCameraIdleListener
                val latDelta = abs(bounds.latitudeNorth - bounds.latitudeSouth).coerceAtLeast(0.001)
                val lngDelta = abs(bounds.longitudeEast - bounds.longitudeWest).coerceAtLeast(0.001)
                val settled = RegionDto(
                    latitude = center.latitude,
                    longitude = center.longitude,
                    latitudeDelta = latDelta,
                    longitudeDelta = lngDelta,
                )
                if (wasUserGesture) {
                    latestOnCameraMovingChange?.invoke(false)
                    latestOnCameraMove?.invoke(settled)
                }
                latestOnRegionChange?.invoke(settled)
            }

            map.addOnMapClickListener { latLng ->
                val mapClickHandler = latestOnMapClick
                if (mapClickHandler != null) {
                    mapClickHandler.invoke(
                        UserLocationDto(latLng.latitude, latLng.longitude),
                    )
                    return@addOnMapClickListener true
                }
                if (latestSingleDraggable) {
                    latestOnSinglePinDragEnd?.invoke(
                        UserLocationDto(latLng.latitude, latLng.longitude),
                    )
                    return@addOnMapClickListener true
                }
                val screenPoint = map.projection.toScreenLocation(latLng)
                val hit = map.queryRenderedFeatures(screenPoint, ML_PINS_LAYER)
                val tappedId = hit.firstOrNull()?.getNumberProperty("id")?.toInt()
                val pin = latestPins.firstOrNull { it.id == tappedId }
                val handler = latestPinClick
                openCalloutPin = if (handler == null) pin else null
                if (pin != null) handler?.invoke(pin)
                if (tappedId != null) return@addOnMapClickListener true
                latestOnMapTap?.invoke()
                latestOnMapTap != null
            }
        }
    }

    var hasAppliedInitialRegion by remember { mutableStateOf(false) }
    LaunchedEffect(regionVersion, mapLibreMap) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val targetZoom = (regionToZoom(region.longitudeDelta) - 1.0f).coerceIn(3f, 18f).toDouble()
        val camera = MlCameraPosition.Builder()
            .target(MlLatLng(region.latitude, region.longitude))
            .zoom(targetZoom)
            .build()
        if (!hasAppliedInitialRegion) {
            hasAppliedInitialRegion = true
            map.moveCamera(MlCameraUpdateFactory.newCameraPosition(camera))
        } else {
            map.animateCamera(MlCameraUpdateFactory.newCameraPosition(camera), 350)
        }
    }

    LaunchedEffect(pins, singlePin, styleReady, mapLibreMap) {
        val style = mapLibreMap?.style ?: return@LaunchedEffect
        if (!styleReady || !style.isFullyLoaded) return@LaunchedEffect
        val source = style.getSourceAs<GeoJsonSource>(ML_PINS_SOURCE) ?: return@LaunchedEffect

        val features = buildList {
            pins.forEach { pin ->
                val feature = Feature.fromGeometry(Point.fromLngLat(pin.longitude, pin.latitude))
                feature.addNumberProperty("id", pin.id)
                feature.addStringProperty(
                    "icon",
                    when {
                        pin.isDraft -> ICON_DRAFT
                        pin.type == MarkerType.OFFICIAL -> ICON_OFFICIAL
                        else -> ICON_OTHER
                    },
                )
                add(feature)
            }
            if (singlePin != null) {
                val feature = Feature.fromGeometry(
                    Point.fromLngLat(singlePin.longitude, singlePin.latitude),
                )
                feature.addStringProperty("icon", ICON_SINGLE)
                add(feature)
            }
        }
        source.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    LaunchedEffect(showsUserLocation, userLocation, styleReady, mapLibreMap) {
        val style = mapLibreMap?.style ?: return@LaunchedEffect
        if (!styleReady || !style.isFullyLoaded) return@LaunchedEffect
        val source = style.getSourceAs<GeoJsonSource>(ML_USER_SOURCE) ?: return@LaunchedEffect
        val features = if (showsUserLocation && userLocation != null) {
            listOf(Feature.fromGeometry(Point.fromLngLat(userLocation.longitude, userLocation.latitude)))
        } else {
            emptyList()
        }
        source.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize(),
        )

        openCalloutPin?.let { pin ->
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 12.dp, start = 16.dp, end = 64.dp)
                    .clickable {
                        val clicked = pin
                        openCalloutPin = null
                        onPinCalloutClick?.invoke(clicked)
                    },
                shape = RoundedCornerShape(14.dp),
                color = palette.surface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, palette.borderSubtle),
                shadowElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MarkerIconPlaque(type = pin.type, size = 24.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = pin.title,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (pin.snippet.isNotBlank()) {
                            Text(
                                text = pin.snippet,
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
