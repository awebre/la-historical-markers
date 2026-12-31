package com.austinwebre.lahistoricalmarkers.android.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.austinwebre.lahistoricalmarkers.domain.Locations
import com.austinwebre.lahistoricalmarkers.model.UserLocationDto
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

fun hasLocationPermission(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED
    return fine || coarse
}

@SuppressLint("MissingPermission")
fun fetchCurrentLocation(
    context: Context,
    forceFresh: Boolean = false,
    onLocation: (UserLocationDto) -> Unit,
) {
    if (!hasLocationPermission(context)) return
    val client = LocationServices.getFusedLocationProviderClient(context)
    val cancellation = CancellationTokenSource()

    fun requestFreshFix() {
        runCatching {
            client.getCurrentLocation(
                com.google.android.gms.location.CurrentLocationRequest.Builder()
                    .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                    .apply { if (forceFresh) setMaxUpdateAgeMillis(0) }
                    .build(),
                cancellation.token,
            )
                .addOnSuccessListener { location ->
                    if (location != null) {
                        onLocation(UserLocationDto(location.latitude, location.longitude))
                    } else if (!forceFresh) {
                        client.lastLocation.addOnSuccessListener { last ->
                            if (last != null) {
                                onLocation(UserLocationDto(last.latitude, last.longitude))
                            }
                        }
                    }
                }
                .addOnFailureListener {
                    if (forceFresh) return@addOnFailureListener
                    client.lastLocation.addOnSuccessListener { last ->
                        if (last != null) {
                            onLocation(UserLocationDto(last.latitude, last.longitude))
                        }
                    }
                }
        }
    }

    if (forceFresh) {
        requestFreshFix()
        return
    }

    // Use a recent cached fix (< 2 min old) immediately so recentering never stalls indoors.
    runCatching {
        client.lastLocation
            .addOnSuccessListener { last ->
                val ageMs = if (last != null) System.currentTimeMillis() - last.time else Long.MAX_VALUE
                if (last != null && ageMs in 0..120_000L) {
                    onLocation(UserLocationDto(last.latitude, last.longitude))
                } else {
                    requestFreshFix()
                }
            }
            .addOnFailureListener {
                requestFreshFix()
            }
    }
}

@SuppressLint("MissingPermission")
@Composable
fun LocationWatcherEffect(
    enabled: Boolean,
    onLocationUpdate: (UserLocationDto) -> Unit,
) {
    val context = LocalContext.current
    val currentCallback by rememberUpdatedState(onLocationUpdate)

    DisposableEffect(context, enabled) {
        if (!enabled || !hasLocationPermission(context)) {
            return@DisposableEffect onDispose { }
        }
        val client = LocationServices.getFusedLocationProviderClient(context)
        val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 10_000L)
            .setMinUpdateDistanceMeters(Locations.LOCATION_WATCH_DISTANCE_METERS)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                currentCallback(UserLocationDto(loc.latitude, loc.longitude))
            }
        }

        val started = runCatching {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        }.isSuccess

        onDispose {
            if (started) {
                runCatching { client.removeLocationUpdates(callback) }
            }
        }
    }
}
