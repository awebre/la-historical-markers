package com.austinwebre.lahistoricalmarkers.android.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnsupportedException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.exceptions.publickeycredential.CreatePublicKeyCredentialDomException
import androidx.credentials.exceptions.publickeycredential.GetPublicKeyCredentialDomException

class PasskeyCancelledException(cause: Throwable? = null) :
    Exception("Passkey prompt was cancelled.", cause)

class PasskeyAuthException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/**
 * Native Jetpack [CredentialManager] wrapper for FIDO2/WebAuthn passkey registration & sign-in.
 */
class AndroidPasskeyProvider {

    suspend fun register(activityContext: Context, optionsJson: String): String {
        val resolvedContext = activityContext.findActivity() ?: activityContext
        val credentialManager = CredentialManager.create(resolvedContext)
        val request = CreatePublicKeyCredentialRequest(requestJson = optionsJson)

        return try {
            val result = credentialManager.createCredential(
                context = resolvedContext,
                request = request,
            )
            val response = result as? CreatePublicKeyCredentialResponse
                ?: throw PasskeyAuthException("Unexpected credential response type during passkey creation.")
            response.registrationResponseJson
        } catch (e: CreateCredentialCancellationException) {
            throw PasskeyCancelledException(e)
        } catch (e: CreateCredentialUnsupportedException) {
            throw PasskeyAuthException(
                "Passkeys are not supported on this device or Google Play services is unavailable.",
                e,
            )
        } catch (e: CreatePublicKeyCredentialDomException) {
            throw PasskeyAuthException(
                e.errorMessage?.toString()?.takeIf { it.isNotBlank() }
                    ?: "Passkey creation could not be completed (${e.domError.type}).",
                e,
            )
        } catch (e: CreateCredentialException) {
            throw PasskeyAuthException(
                e.errorMessage?.toString()?.takeIf { it.isNotBlank() }
                    ?: "Failed to create passkey. Please try again.",
                e,
            )
        }
    }

    suspend fun authenticate(activityContext: Context, optionsJson: String): String {
        val resolvedContext = activityContext.findActivity() ?: activityContext
        val credentialManager = CredentialManager.create(resolvedContext)
        val request = GetCredentialRequest(
            credentialOptions = listOf(
                GetPublicKeyCredentialOption(requestJson = optionsJson),
            ),
        )

        return try {
            val result = credentialManager.getCredential(
                context = resolvedContext,
                request = request,
            )
            val credential = result.credential as? PublicKeyCredential
                ?: throw PasskeyAuthException("Unexpected credential type returned during passkey sign-in.")
            credential.authenticationResponseJson
        } catch (e: GetCredentialCancellationException) {
            throw PasskeyCancelledException(e)
        } catch (e: NoCredentialException) {
            throw PasskeyAuthException(
                "No passkey was found on this device. Redeem an invite or device link code to register one.",
                e,
            )
        } catch (e: GetCredentialUnsupportedException) {
            throw PasskeyAuthException(
                "Passkeys are not supported on this device or Google Play services is unavailable.",
                e,
            )
        } catch (e: GetPublicKeyCredentialDomException) {
            throw PasskeyAuthException(
                e.errorMessage?.toString()?.takeIf { it.isNotBlank() }
                    ?: "Passkey sign-in could not be completed (${e.domError.type}).",
                e,
            )
        } catch (e: GetCredentialException) {
            throw PasskeyAuthException(
                e.errorMessage?.toString()?.takeIf { it.isNotBlank() }
                    ?: "Failed to sign in with passkey. Please try again.",
                e,
            )
        }
    }
}

fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

fun currentAndroidDeviceLabel(): String {
    val manufacturer = Build.MANUFACTURER.orEmpty().trim()
    val model = Build.MODEL.orEmpty().trim()
    if (model.isBlank()) return "Android Device"
    return if (manufacturer.isNotBlank() && !model.startsWith(manufacturer, ignoreCase = true)) {
        "${manufacturer.replaceFirstChar { it.uppercase() }} $model"
    } else {
        model.replaceFirstChar { it.uppercase() }
    }
}
