package com.austinwebre.lahistoricalmarkers.android.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.austinwebre.lahistoricalmarkers.AppContainer
import com.austinwebre.lahistoricalmarkers.android.auth.AndroidPasskeyProvider
import com.austinwebre.lahistoricalmarkers.android.auth.PasskeyCancelledException
import com.austinwebre.lahistoricalmarkers.android.auth.currentAndroidDeviceLabel
import com.austinwebre.lahistoricalmarkers.android.components.DetachedFloatingOrb
import com.austinwebre.lahistoricalmarkers.android.components.EdgeToEdgeDialogWindowEffect
import com.austinwebre.lahistoricalmarkers.android.components.EditorialKicker
import com.austinwebre.lahistoricalmarkers.android.components.FloatingActionBar
import com.austinwebre.lahistoricalmarkers.android.components.FormGroup
import com.austinwebre.lahistoricalmarkers.android.components.FormLabel
import com.austinwebre.lahistoricalmarkers.android.components.LahmAlert
import com.austinwebre.lahistoricalmarkers.android.components.LahmButton
import com.austinwebre.lahistoricalmarkers.android.components.LahmDivider
import com.austinwebre.lahistoricalmarkers.android.theme.lahmPalette
import com.austinwebre.lahistoricalmarkers.domain.TestIds
import com.austinwebre.lahistoricalmarkers.model.AuthUserDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AuthModal(
    container: AppContainer,
    initialInviteCode: String? = null,
    startInInviteMode: Boolean = false,
    onDismiss: () -> Unit,
    onSignedIn: (AuthUserDto) -> Unit,
) {
    val palette = lahmPalette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val passkeyProvider = remember { AndroidPasskeyProvider() }

    var isInviteMode by remember {
        mutableStateOf(startInInviteMode || !initialInviteCode.isNullOrBlank())
    }
    var inviteCode by remember { mutableStateOf(normalizeInviteCodeBody(initialInviteCode.orEmpty())) }
    var userName by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var anonymousDisplayName by remember { mutableStateOf("") }
    var isBusy by remember { mutableStateOf(false) }
    var busyLabel by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(initialInviteCode, startInInviteMode) {
        if (!initialInviteCode.isNullOrBlank()) {
            inviteCode = normalizeInviteCodeBody(initialInviteCode)
            isInviteMode = true
        } else if (startInInviteMode) {
            isInviteMode = true
        }
    }

    val isLocalDevApi = remember(container.config.apiUrl) {
        val lower = container.config.apiUrl.lowercase()
        lower.contains("localhost") || lower.contains("127.0.0.1") || lower.contains("10.0.2.2")
    }

    fun handlePasskeySignIn() {
        scope.launch {
            errorMessage = null
            isBusy = true
            busyLabel = "Signing in..."
            try {
                val options = container.authApi.requestPasskeyLoginOptions()
                val credentialJson = passkeyProvider.authenticate(
                    activityContext = context,
                    optionsJson = options.optionsJson,
                )
                val tokenResponse = container.authSession.completePasskeyLogin(
                    challengeId = options.challengeId,
                    credentialJson = credentialJson,
                    deviceLabel = currentAndroidDeviceLabel(),
                )
                onSignedIn(tokenResponse.user)
            } catch (_: PasskeyCancelledException) {
                // User cancelled biometric / passkey prompt — stay quiet.
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                errorMessage = t.message?.takeIf { it.isNotBlank() }
                    ?: "Passkey sign-in failed. Please try again."
            } finally {
                isBusy = false
                busyLabel = null
            }
        }
    }

    fun handleCreateAnonymousAccount() {
        scope.launch {
            errorMessage = null
            isBusy = true
            busyLabel = "Creating account..."
            try {
                val options = container.authApi.requestAnonymousPasskeyRegisterOptions(
                    displayName = anonymousDisplayName.trim().ifBlank { null },
                )
                val credentialJson = passkeyProvider.register(
                    activityContext = context,
                    optionsJson = options.optionsJson,
                )
                val tokenResponse = container.authSession.completeAnonymousPasskeyRegistration(
                    challengeId = options.challengeId,
                    credentialJson = credentialJson,
                    deviceLabel = currentAndroidDeviceLabel(),
                )
                onSignedIn(tokenResponse.user)
            } catch (_: PasskeyCancelledException) {
                // User cancelled biometric / passkey prompt — stay quiet.
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                errorMessage = t.message?.takeIf { it.isNotBlank() }
                    ?: "Passkeys require a device screen lock and passkey provider. You can still submit markers without an account."
            } finally {
                isBusy = false
                busyLabel = null
            }
        }
    }

    fun handlePasskeyRegister() {
        val trimmedCode = inviteCode.trim()
        if (trimmedCode.isBlank()) {
            errorMessage = "Enter your invite or device link code to continue."
            return
        }
        scope.launch {
            errorMessage = null
            isBusy = true
            busyLabel = "Creating passkey..."
            try {
                val options = container.authApi.requestPasskeyRegisterOptions(
                    inviteCode = "LAHM-$trimmedCode",
                    userName = userName.trim().ifBlank { null },
                    displayName = displayName.trim().ifBlank { null },
                )
                val credentialJson = passkeyProvider.register(
                    activityContext = context,
                    optionsJson = options.optionsJson,
                )
                val tokenResponse = container.authSession.completePasskeyRegistration(
                    challengeId = options.challengeId,
                    credentialJson = credentialJson,
                    deviceLabel = currentAndroidDeviceLabel(),
                )
                onSignedIn(tokenResponse.user)
            } catch (_: PasskeyCancelledException) {
                // User cancelled biometric / passkey prompt — stay quiet.
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                errorMessage = t.message?.takeIf { it.isNotBlank() }
                    ?: "Could not create passkey. Check your invite code and try again."
            } finally {
                isBusy = false
                busyLabel = null
            }
        }
    }

    fun handleLocalDevSignIn(moderator: Boolean = false) {
        scope.launch {
            errorMessage = null
            isBusy = true
            busyLabel = "Signing in..."
            try {
                val response = if (moderator) {
                    container.authSession.devSignIn("Moderator", "local-moderator", "Local Dev Moderator")
                } else {
                    container.authSession.devSignIn(role = "Admin")
                }
                onSignedIn(response.user)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                errorMessage = t.message?.takeIf { it.isNotBlank() }
                    ?: "Local dev sign-in failed."
            } finally {
                isBusy = false
                busyLabel = null
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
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
                .background(palette.background),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    shadowElevation = 8.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(palette.badgeBg)
                                .border(1.5.dp, palette.accent.copy(alpha = 0.5f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isInviteMode) Icons.Filled.Key else Icons.Filled.Shield,
                                contentDescription = null,
                                tint = palette.primary,
                                modifier = Modifier.size(30.dp),
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        EditorialKicker(
                            text = if (isInviteMode) "INVITE REDEMPTION" else "FIELD GUIDE ACCOUNT",
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = if (isInviteMode) {
                                "Create Your Passkey"
                            } else {
                                "Account & Passkeys"
                            },
                            fontFamily = FontFamily.Serif,
                            fontSize = 24.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            textAlign = TextAlign.Center,
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = if (isInviteMode) {
                                "Enter your invite or device link code to register a passkey on this device."
                            } else {
                                "Sign in or create an anonymous passkey account — no email needed — to track markers you submit."
                            },
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = palette.textSecondary,
                            textAlign = TextAlign.Center,
                        )

                        if (!errorMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            LahmAlert(
                                alertText = errorMessage.orEmpty(),
                                onDismiss = { errorMessage = null },
                            )
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        AnimatedContent(
                            targetState = isInviteMode,
                            label = "authModalMode",
                        ) { inviteMode ->
                            if (!inviteMode) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    LahmButton(
                                        text = if (isBusy) (busyLabel ?: "Signing in...") else "Sign In with Passkey",
                                        color = palette.primary,
                                        enabled = !isBusy,
                                        elevated = true,
                                        onClick = { handlePasskeySignIn() },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag(TestIds.AUTH_SIGN_IN_PASSKEY_BUTTON),
                                    )

                                    Spacer(modifier = Modifier.height(10.dp))

                                    FormGroup(
                                        label = "Display Name (optional):",
                                        value = anonymousDisplayName,
                                        onValueChange = { anonymousDisplayName = it },
                                        placeholder = "e.g. BayouExplorer (optional)",
                                        enabled = !isBusy,
                                    )

                                    Spacer(modifier = Modifier.height(8.dp))

                                    LahmButton(
                                        text = if (isBusy) (busyLabel ?: "Working...") else "Create Anonymous Account",
                                        color = palette.goGreen,
                                        enabled = !isBusy,
                                        elevated = false,
                                        onClick = { handleCreateAnonymousAccount() },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag(TestIds.AUTH_CREATE_ANONYMOUS_BUTTON),
                                    )

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Text(
                                        text = "Uses only a passkey — no email or personal info stored.",
                                        fontSize = 12.sp,
                                        color = palette.textSecondary,
                                        textAlign = TextAlign.Center,
                                    )

                                    Spacer(modifier = Modifier.height(8.dp))

                                    TextButton(
                                        onClick = {
                                            errorMessage = null
                                            isInviteMode = true
                                        },
                                        enabled = !isBusy,
                                        modifier = Modifier.testTag(TestIds.AUTH_HAVE_INVITE_BUTTON),
                                    ) {
                                        Text(
                                            text = "Have an invite code?",
                                            color = palette.primary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 14.dp),
                                    ) {
                                        FormLabel(text = "Invite or Device Link Code:")
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 46.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(palette.surfaceSecondary)
                                                .border(1.5.dp, palette.borderSubtle, RoundedCornerShape(12.dp))
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "LAHM-",
                                                color = palette.textSecondary,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                fontFamily = FontFamily.Monospace,
                                            )
                                            Box(
                                                modifier = Modifier.weight(1f),
                                                contentAlignment = Alignment.CenterStart,
                                            ) {
                                                if (inviteCode.isEmpty()) {
                                                    Text(
                                                        text = "XXXX-XXXX",
                                                        color = palette.textSecondary.copy(alpha = 0.7f),
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontFamily = FontFamily.Monospace,
                                                    )
                                                }
                                                BasicTextField(
                                                    value = inviteCode,
                                                    onValueChange = { inviteCode = normalizeInviteCodeBody(it) },
                                                    enabled = !isBusy,
                                                    singleLine = true,
                                                    visualTransformation = InviteCodeVisualTransformation,
                                                    keyboardOptions = KeyboardOptions(
                                                        capitalization = KeyboardCapitalization.Characters,
                                                        autoCorrectEnabled = false,
                                                    ),
                                                    cursorBrush = SolidColor(palette.primary),
                                                    textStyle = TextStyle(
                                                        color = palette.textPrimary,
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontFamily = FontFamily.Monospace,
                                                    ),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag(TestIds.AUTH_INVITE_CODE_INPUT),
                                                )
                                            }
                                        }
                                    }

                                    FormGroup(
                                        label = "Handle / Username:",
                                        value = userName,
                                        onValueChange = { userName = it },
                                        inputTestTag = TestIds.AUTH_USERNAME_INPUT,
                                        placeholder = "louisiana_archivist",
                                        enabled = !isBusy,
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Ascii,
                                            autoCorrectEnabled = false,
                                        ),
                                    )

                                    FormGroup(
                                        label = "Display Name:",
                                        value = displayName,
                                        onValueChange = { displayName = it },
                                        inputTestTag = TestIds.AUTH_DISPLAY_NAME_INPUT,
                                        placeholder = "Alex Thibodeaux",
                                        enabled = !isBusy,
                                        keyboardOptions = KeyboardOptions(
                                            capitalization = KeyboardCapitalization.Words,
                                        ),
                                    )

                                    Spacer(modifier = Modifier.height(8.dp))

                                    Text(
                                        text = "Linking an existing account? Only the device link code is required.",
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        color = palette.textSecondary,
                                        textAlign = TextAlign.Start,
                                        modifier = Modifier.fillMaxWidth(),
                                    )

                                    Spacer(modifier = Modifier.height(18.dp))

                                    LahmButton(
                                        text = if (isBusy) (busyLabel ?: "Creating passkey...") else "Create Passkey",
                                        color = palette.primary,
                                        enabled = !isBusy && inviteCode.isNotBlank(),
                                        elevated = true,
                                        onClick = { handlePasskeyRegister() },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag(TestIds.AUTH_CREATE_PASSKEY_BUTTON),
                                    )

                                    Spacer(modifier = Modifier.height(8.dp))

                                    TextButton(
                                        onClick = {
                                            errorMessage = null
                                            isInviteMode = false
                                        },
                                        enabled = !isBusy,
                                    ) {
                                        Text(
                                            text = "Already have a passkey? Sign in",
                                            color = palette.textSecondary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }

                        if (isLocalDevApi) {
                            Spacer(modifier = Modifier.height(14.dp))
                            LahmDivider()
                            Spacer(modifier = Modifier.height(14.dp))

                            EditorialKicker(text = "LOCAL DEVELOPMENT")
                            Spacer(modifier = Modifier.height(8.dp))

                            LahmButton(
                                text = if (isBusy) "Signing in..." else "Local Dev Admin Sign In",
                                color = palette.tonalButtonBg,
                                contentColor = palette.tonalButtonText,
                                enabled = !isBusy,
                                onClick = { handleLocalDevSignIn() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(TestIds.AUTH_DEV_LOGIN_BUTTON),
                            )
                            LahmButton(
                                text = if (isBusy) "Signing in..." else "Local Dev Moderator Sign In",
                                color = palette.tonalButtonBg,
                                contentColor = palette.tonalButtonText,
                                enabled = !isBusy,
                                onClick = { handleLocalDevSignIn(moderator = true) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(TestIds.AUTH_DEV_MODERATOR_BUTTON),
                            )
                        }
                    }
                }
            }

            FloatingActionBar(
                scrimColor = palette.background,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .imePadding()
                    .navigationBarsPadding(),
            ) {
                DetachedFloatingOrb(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close",
                    tint = palette.primary,
                    enabled = !isBusy,
                    onClick = onDismiss,
                )
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

private fun normalizeInviteCodeBody(raw: String): String {
    val alnum = buildString(raw.length) {
        for (ch in raw.uppercase()) {
            if ((ch in 'A'..'Z') || (ch in '0'..'9')) append(ch)
        }
    }
    val stripped = if (alnum.startsWith("LAHM")) alnum.drop(4) else alnum
    return stripped.take(8)
}

private object InviteCodeVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text.take(8)
        val formatted = if (raw.length > 4) "${raw.substring(0, 4)}-${raw.substring(4)}" else raw
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                val clamped = offset.coerceIn(0, raw.length)
                return if (clamped > 4) clamped + 1 else clamped
            }

            override fun transformedToOriginal(offset: Int): Int {
                val clamped = offset.coerceIn(0, formatted.length)
                return if (clamped > 4) (clamped - 1).coerceAtMost(raw.length) else clamped
            }
        }
        return TransformedText(AnnotatedString(formatted), mapping)
    }
}
