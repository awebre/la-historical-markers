package com.austinwebre.lahistoricalmarkers.android.components

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.austinwebre.lahistoricalmarkers.domain.CoordinateUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil3.compose.AsyncImage
import com.austinwebre.lahistoricalmarkers.android.theme.lahmPalette
import com.austinwebre.lahistoricalmarkers.domain.MarkerTypeHelpers
import com.austinwebre.lahistoricalmarkers.domain.TestIds
import com.austinwebre.lahistoricalmarkers.model.MarkerType

/**
 * Tracked uppercase antique-brass editorial kicker (e.g. "EXPLORE LOUISIANA", "OFFICIAL STATE MARKER").
 */
@Composable
fun EditorialKicker(
    text: String,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    Text(
        text = text.uppercase(),
        color = palette.accent,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.4.sp,
        modifier = modifier,
    )
}

/**
 * Crisp mini-plaque variant of our Louisiana Historical Marker cast-metal pins:
 * rounded cast-metal plaque with arched crown, subtle warm cream/brass rim stroke,
 * tiny brass medallion dot at the crown, and two subtle horizontal inscription lines inside.
 */
@Composable
fun MarkerIconPlaque(
    type: MarkerType,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
) {
    val palette = lahmPalette
    val bodyColor = palette.markerPinColor(type)
    val rimColor = palette.plaqueRim
    val brassColor = palette.plaqueBrass

    Canvas(modifier = modifier.size(size)) {
        val s = minOf(this.size.width / 88f, this.size.height / 82f)
        val ox = (this.size.width - 88f * s) / 2f
        val oy = (this.size.height - 82f * s) / 2f
        fun px(x: Float) = ox + x * s
        fun py(y: Float) = oy + y * s

        val plaquePath = Path().apply {
            moveTo(px(25f), py(21f))
            cubicTo(px(29.5f), py(21f), px(31.5f), py(7f), px(44f), py(7f))
            cubicTo(px(56.5f), py(7f), px(58.5f), py(21f), px(63f), py(21f))
            lineTo(px(66f), py(21f))
            cubicTo(px(74f), py(21f), px(80f), py(27f), px(80f), py(35f))
            lineTo(px(80f), py(61f))
            cubicTo(px(80f), py(69f), px(74f), py(75f), px(66f), py(75f))
            lineTo(px(22f), py(75f))
            cubicTo(px(14f), py(75f), px(8f), py(69f), px(8f), py(61f))
            lineTo(px(8f), py(35f))
            cubicTo(px(8f), py(27f), px(14f), py(21f), px(22f), py(21f))
            close()
        }

        // Outer brass rim drawn underneath cast-metal fill so inner half clips cleanly
        drawPath(
            path = plaquePath,
            color = brassColor,
            style = Stroke(
                width = (6.4f * s).coerceAtLeast(1.4f),
                join = StrokeJoin.Round,
                cap = StrokeCap.Round,
            ),
        )
        drawPath(path = plaquePath, color = bodyColor)

        // Tiny antique-brass medallion dot at the arched crown
        drawCircle(
            color = brassColor,
            radius = (4.3f * s).coerceAtLeast(1.1f),
            center = Offset(px(44f), py(19.5f)),
        )

        // Two horizontal inscription bars inside the plaque
        val lineStroke = (5.0f * s).coerceAtLeast(1.1f)
        val lineColor = rimColor.copy(alpha = 0.85f)

        drawLine(
            color = lineColor,
            start = Offset(px(25f), py(42f)),
            end = Offset(px(63f), py(42f)),
            strokeWidth = lineStroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = lineColor.copy(alpha = 0.78f),
            start = Offset(px(31f), py(54f)),
            end = Offset(px(57f), py(54f)),
            strokeWidth = (4.6f * s).coerceAtLeast(1.0f),
            cap = StrokeCap.Round,
        )
    }
}

@Composable
fun LahmCard(
    modifier: Modifier = Modifier,
    header: @Composable RowScope.() -> Unit,
    bodyPadding: PaddingValues = PaddingValues(16.dp),
    body: @Composable ColumnScope.() -> Unit,
    footer: @Composable RowScope.() -> Unit,
) {
    val palette = lahmPalette
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(22.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.borderSubtle),
        shadowElevation = 6.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surface)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                content = header,
            )
            LahmDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .padding(bodyPadding),
                content = body,
            )
            LahmDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surfaceSecondary)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                content = footer,
            )
        }
    }
}

@Composable
fun LahmCardBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(palette.badgeBg)
            .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = palette.badgeText,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
        )
    }
}

/**
 * Modern Field Guide rounded pill button.
 */
@Composable
fun LahmButton(
    text: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentColor: Color? = null,
    elevated: Boolean = false,
) {
    val palette = lahmPalette
    val resolvedContentColor = contentColor ?: when (color) {
        palette.primary -> palette.onPrimary
        palette.accent -> palette.onAccent
        palette.goGreen -> palette.onGoGreen
        palette.alert -> palette.onAlert
        palette.tonalButtonBg -> palette.tonalButtonText
        else -> Color(0xFFFAF6F0)
    }

    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = if (elevated) 48.dp else 42.dp),
        shape = RoundedCornerShape(999.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = resolvedContentColor,
            disabledContainerColor = palette.disabledBg,
            disabledContentColor = palette.disabledText,
        ),
        elevation = if (elevated) {
            ButtonDefaults.buttonElevation(
                defaultElevation = 6.dp,
                pressedElevation = 2.dp,
                disabledElevation = 2.dp,
            )
        } else {
            ButtonDefaults.buttonElevation()
        },
        contentPadding = if (elevated) {
            PaddingValues(horizontal = 20.dp, vertical = 12.dp)
        } else {
            PaddingValues(horizontal = 16.dp, vertical = 9.dp)
        },
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp,
            maxLines = 1,
            softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun LahmAlert(
    alertText: String,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        shape = RoundedCornerShape(14.dp),
        color = palette.alert.copy(alpha = if (palette.isDark) 0.20f else 0.12f),
        border = BorderStroke(1.dp, palette.alert.copy(alpha = 0.45f)),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "Looks like something went wrong!",
                fontFamily = FontFamily.Serif,
                color = palette.alert,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = alertText,
                color = palette.textPrimary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            if (onDismiss != null) {
                Spacer(modifier = Modifier.height(10.dp))
                LahmButton(
                    text = "Dismiss",
                    color = palette.alert,
                    onClick = onDismiss,
                )
            }
        }
    }
}

@Composable
fun LahmDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 0.75.dp,
        color = lahmPalette.divider,
    )
}

@Composable
fun FormLabel(text: String, modifier: Modifier = Modifier) {
    val palette = lahmPalette
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = palette.textSecondary,
        letterSpacing = 0.2.sp,
        modifier = modifier.padding(start = 2.dp, bottom = 6.dp),
    )
}

@Composable
fun FormGroup(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    inputTestTag: String? = null,
    placeholder: String = "",
    multiline: Boolean = false,
    minHeight: Dp = if (multiline) 104.dp else 46.dp,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val palette = lahmPalette
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 14.dp),
    ) {
        FormLabel(text = label)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surfaceSecondary)
                .border(1.5.dp, palette.borderSubtle, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = if (multiline) Alignment.TopStart else Alignment.CenterStart,
        ) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(
                    text = placeholder,
                    color = palette.textSecondary.copy(alpha = 0.7f),
                    fontSize = 15.sp,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = !multiline,
                keyboardOptions = keyboardOptions,
                cursorBrush = SolidColor(palette.primary),
                textStyle = TextStyle(
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .let { if (inputTestTag != null) it.testTag(inputTestTag) else it },
            )
        }
    }
}

@Composable
fun MarkerTypeSelector(
    selectedType: MarkerType,
    onSelect: (MarkerType) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    var expanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 14.dp),
    ) {
        FormLabel(text = "Marker Type:")
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surfaceSecondary)
                .border(1.5.dp, palette.borderSubtle, RoundedCornerShape(12.dp))
                .clickable(enabled = enabled) { expanded = true }
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag(TestIds.MARKER_TYPE_PICKER),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MarkerIconPlaque(type = selectedType, size = 22.dp)
                    Text(
                        text = MarkerTypeHelpers.description(selectedType),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textPrimary,
                    )
                }
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Choose marker type",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = palette.surface,
            ) {
                MarkerType.entries.forEach { type ->
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                MarkerIconPlaque(type = type, size = 22.dp)
                                Text(
                                    text = MarkerTypeHelpers.description(type),
                                    color = palette.textPrimary,
                                    fontSize = 15.sp,
                                )
                            }
                        },
                        onClick = {
                            onSelect(type)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun CenteredTargetMapPin(
    type: MarkerType,
    isMoving: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    val liftOffset by animateDpAsState(
        targetValue = if (isMoving) (-8).dp else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "centerPinLift",
    )
    val haloSize by animateDpAsState(
        targetValue = if (isMoving) 18.dp else 12.dp,
        label = "centerPinHalo",
    )

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        // Target crosshair dot anchored directly at the center point (0, 0)
        Box(
            modifier = Modifier
                .size(haloSize)
                .clip(CircleShape)
                .background(palette.primary.copy(alpha = if (isMoving) 0.24f else 0.14f)),
        )
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(palette.primary),
        )

        // Heritage roadside sign pin anchored with its post tip directly over the center dot
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.offset(y = (-21).dp + liftOffset),
        ) {
            MarkerIconPlaque(type = type, size = 34.dp)
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(10.dp)
                    .clip(RoundedCornerShape(bottomStart = 2.dp, bottomEnd = 2.dp))
                    .background(palette.primary),
            )
        }
    }
}

@Composable
fun CoordinateInputFields(
    latitude: Double,
    longitude: Double,
    onCoordinateChange: (latitude: Double, longitude: Double) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onValidityChange: ((Boolean) -> Unit)? = null,
) {
    val palette = lahmPalette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var latText by remember { mutableStateOf(CoordinateUtils.format(latitude)) }
    var lngText by remember { mutableStateOf(CoordinateUtils.format(longitude)) }
    var lastEmittedLat by remember { mutableStateOf<Double?>(null) }
    var lastEmittedLng by remember { mutableStateOf<Double?>(null) }
    var isValid by remember { mutableStateOf(true) }
    var pasteFeedback by remember { mutableStateOf<String?>(null) }
    var pasteFeedbackJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(latitude, longitude) {
        val emittedLat = lastEmittedLat
        val emittedLng = lastEmittedLng
        if (emittedLat != null &&
            emittedLng != null &&
            abs(latitude - emittedLat) < 1e-7 &&
            abs(longitude - emittedLng) < 1e-7
        ) {
            return@LaunchedEffect
        }
        lastEmittedLat = null
        lastEmittedLng = null
        latText = CoordinateUtils.format(latitude)
        lngText = CoordinateUtils.format(longitude)
        if (!isValid) {
            isValid = true
            onValidityChange?.invoke(true)
        }
    }

    fun handleUserEdit(newLatText: String, newLngText: String) {
        latText = newLatText
        lngText = newLngText
        val parsedLat = CoordinateUtils.parseLatitude(newLatText)
        val parsedLng = CoordinateUtils.parseLongitude(newLngText)
        val valid = parsedLat != null && parsedLng != null
        if (isValid != valid) {
            isValid = valid
            onValidityChange?.invoke(valid)
        }
        if (parsedLat != null && parsedLng != null) {
            lastEmittedLat = parsedLat
            lastEmittedLng = parsedLng
            if (abs(parsedLat - latitude) > 1e-7 || abs(parsedLng - longitude) > 1e-7) {
                onCoordinateChange(parsedLat, parsedLng)
            }
        }
    }

    fun showPasteFeedback(message: String) {
        pasteFeedbackJob?.cancel()
        pasteFeedback = message
        pasteFeedbackJob = scope.launch {
            delay(2500)
            pasteFeedback = null
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FormGroup(
                label = "Latitude:",
                value = latText,
                onValueChange = { input -> handleUserEdit(input, lngText) },
                inputTestTag = TestIds.MANUAL_LAT_INPUT,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )

            FormGroup(
                label = "Longitude:",
                value = lngText,
                onValueChange = { input -> handleUserEdit(latText, input) },
                inputTestTag = TestIds.MANUAL_LNG_INPUT,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val raw = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    val pair = CoordinateUtils.parsePair(raw)
                    if (pair == null) {
                        showPasteFeedback("Clipboard doesn't contain a valid lat, lng pair")
                    } else {
                        latText = CoordinateUtils.format(pair.latitude)
                        lngText = CoordinateUtils.format(pair.longitude)
                        lastEmittedLat = pair.latitude
                        lastEmittedLng = pair.longitude
                        if (!isValid) {
                            isValid = true
                            onValidityChange?.invoke(true)
                        }
                        onCoordinateChange(pair.latitude, pair.longitude)
                        showPasteFeedback("Coordinates pasted")
                    }
                },
                enabled = enabled,
                shape = CircleShape,
                color = palette.surfaceSecondary,
                border = BorderStroke(1.dp, palette.borderSubtle),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentPaste,
                        contentDescription = "Paste coordinates",
                        tint = palette.primary,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = "Paste lat, lng",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primary,
                    )
                }
            }

            if (pasteFeedback != null) {
                Text(
                    text = pasteFeedback!!,
                    fontSize = 11.5.sp,
                    color = palette.textSecondary,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (!isValid) {
            Text(
                text = "Enter a valid latitude (-90 to 90) and longitude (-180 to 180).",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = palette.alert,
            )
        }
    }
}

@Composable
fun LocationEntrySwitch(
    useDeviceLocation: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "I would like to use my location",
            fontSize = 15.sp,
            color = palette.textPrimary,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        )
        Switch(
            checked = useDeviceLocation,
            onCheckedChange = onToggle,
            modifier = Modifier.testTag(TestIds.LOCATION_ENTRY_SWITCH),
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
fun LocationNavigationButton(
    latitude: Double,
    longitude: Double,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = lahmPalette
    Surface(
        onClick = { openExternalNavigation(context, latitude, longitude) },
        modifier = modifier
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
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 0.6.sp,
            )
        }
    }
}

fun openExternalNavigation(context: Context, latitude: Double, longitude: Double) {
    val geoUri = Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude")
    val geoIntent = Intent(Intent.ACTION_VIEW, geoUri)
    val webUri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$latitude,$longitude")
    val webIntent = Intent(Intent.ACTION_VIEW, webUri)

    val openedGeo = runCatching {
        if (geoIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(Intent.createChooser(geoIntent, "Open in Maps"))
            true
        } else {
            false
        }
    }.getOrDefault(false)

    if (!openedGeo) {
        runCatching { context.startActivity(webIntent) }
    }
}

fun openGoogleStreetView(context: Context, latitude: Double, longitude: Double) {
    val streetViewUri = Uri.parse("google.streetview:cbll=$latitude,$longitude")
    val appIntent = Intent(Intent.ACTION_VIEW, streetViewUri).apply {
        setPackage("com.google.android.apps.maps")
    }
    val openedApp = runCatching {
        if (appIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(appIntent)
            true
        } else {
            false
        }
    }.getOrDefault(false)

    if (!openedApp) {
        val webUri = Uri.parse(
            "https://www.google.com/maps/@?api=1&map_action=pano&viewpoint=$latitude,$longitude",
        )
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, webUri)) }
    }
}

enum class IconBadgeKind(val icon: ImageVector) {
    EXPAND(Icons.Filled.OpenInFull),
    TRASH(Icons.Filled.Delete),
    WARNING(Icons.Filled.Warning),
    REFRESH(Icons.Filled.Refresh),
}

@Composable
fun IconBadge(
    kind: IconBadgeKind,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    val bgColor = when (kind) {
        IconBadgeKind.EXPAND -> Color(0xB817120D)
        IconBadgeKind.TRASH -> palette.alert
        IconBadgeKind.WARNING -> palette.warning
        IconBadgeKind.REFRESH -> palette.textSecondary
    }
    Box(
        modifier = modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(bgColor)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = kind.icon,
            contentDescription = kind.name,
            tint = Color(0xFFFAF6F0),
            modifier = Modifier.size(16.dp),
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ImagePreviewBox(
    model: Any,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    var fullScreen by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceSecondary)
            .border(BorderStroke(1.dp, palette.borderSubtle), RoundedCornerShape(14.dp)),
    ) {
        AsyncImage(
            model = model,
            contentDescription = "Marker Photo",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        IconBadge(
            kind = IconBadgeKind.EXPAND,
            onClick = { fullScreen = true },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .testTag(TestIds.PHOTO_EXPAND_BUTTON),
        )
    }

    if (fullScreen) {
        FullscreenPhotoLightboxDialog(
            model = model,
            onDismiss = { fullScreen = false },
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun FullscreenPhotoLightboxDialog(
    model: Any,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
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
                .background(Color(0xFF0E0B08)),
        ) {
            AsyncImage(
                model = model,
                contentDescription = "Fullscreen Marker Photo",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 12.dp, end = 16.dp)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xA617120D))
                    .clickable(onClick = onDismiss)
                    .testTag(TestIds.PHOTO_FULLSCREEN_CLOSE),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Close",
                    tint = Color(0xFFFAF6F0),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
fun PhotoCarousel(
    photoUrls: List<String>,
    modifier: Modifier = Modifier,
    height: Dp = 210.dp,
) {
    if (photoUrls.isEmpty()) return
    val palette = lahmPalette
    val pagerState = rememberPagerState(pageCount = { photoUrls.size })

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HorizontalPager(
            state = pagerState,
            pageSpacing = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
        ) { page ->
            ImagePreviewBox(
                model = photoUrls[page],
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (photoUrls.size > 1) {
            Row(
                modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(photoUrls.size) { index ->
                    val isCurrent = pagerState.currentPage == index
                    val indicatorWidth by animateDpAsState(
                        targetValue = if (isCurrent) 22.dp else 7.dp,
                        label = "carouselIndicatorWidth",
                    )
                    Box(
                        modifier = Modifier
                            .height(7.dp)
                            .width(indicatorWidth)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (isCurrent) palette.primary else palette.accent.copy(alpha = 0.42f),
                            ),
                    )
                }
            }
        }
    }
}

@Composable
fun ConfirmDialog(
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = lahmPalette
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        title = {
            Text(
                text = "Confirm",
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
            )
        },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onConfirm()
            }) {
                Text("Yes", color = palette.alert, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("No", color = palette.primary, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

@Composable
fun EdgeToEdgeDialogWindowEffect() {
    val view = LocalView.current
    val isDark = lahmPalette.isDark
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setDimAmount(0f)
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        WindowInsetsControllerCompat(window, view).apply {
            isAppearanceLightStatusBars = !isDark
            isAppearanceLightNavigationBars = !isDark
        }
    }
}

@Composable
fun DetachedFloatingOrb(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(48.dp),
        shape = CircleShape,
        color = palette.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, palette.borderSubtle),
        shadowElevation = 6.dp,
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) tint else palette.disabledText,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
fun DetachedFloatingCluster(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val palette = lahmPalette
    Surface(
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(999.dp),
        color = palette.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, palette.borderSubtle),
        shadowElevation = 6.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
fun FloatingActionBar(
    modifier: Modifier = Modifier,
    scrimColor: Color = lahmPalette.background,
    bottomPadding: Dp = 12.dp,
    horizontalPadding: Dp = 18.dp,
    content: @Composable RowScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        scrimColor.copy(alpha = 0.68f),
                        scrimColor.copy(alpha = 0.92f),
                    ),
                ),
            )
            .padding(
                start = horizontalPadding,
                end = horizontalPadding,
                top = 18.dp,
                bottom = bottomPadding,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
fun ToastBanner(
    message: String?,
    modifier: Modifier = Modifier,
) {
    if (message.isNullOrBlank()) return
    val palette = lahmPalette
    Surface(
        modifier = modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        shape = RoundedCornerShape(999.dp),
        color = palette.toastBg,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f)),
    ) {
        Text(
            text = message,
            color = palette.toastText,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
        )
    }
}
