package com.austinwebre.lahistoricalmarkers.android.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.austinwebre.lahistoricalmarkers.android.components.EditorialKicker
import com.austinwebre.lahistoricalmarkers.android.components.LahmButton
import com.austinwebre.lahistoricalmarkers.android.components.MarkerIconPlaque
import com.austinwebre.lahistoricalmarkers.android.theme.lahmPalette
import com.austinwebre.lahistoricalmarkers.domain.TestIds
import com.austinwebre.lahistoricalmarkers.model.MarkerType
import com.austinwebre.lahistoricalmarkers.storage.TermsRepository

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TermsAndConditionsModal(
    termsRepository: TermsRepository,
    termsUrl: String,
) {
    val isAccepted by termsRepository.isAccepted.collectAsState()
    if (isAccepted) return

    val context = LocalContext.current
    val palette = lahmPalette

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp)
                .semantics { testTagsAsResourceId = true }
                .testTag(TestIds.TERMS_MODAL),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.borderSubtle),
                shadowElevation = 10.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Cast-bronze plaque icon emblem
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(CircleShape)
                            .background(palette.badgeBg)
                            .border(1.5.dp, palette.accent.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        MarkerIconPlaque(
                            type = MarkerType.OFFICIAL,
                            size = 48.dp,
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    EditorialKicker(text = "LOUISIANA HISTORICAL MARKERS")

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Read and Accept the Terms and Conditions to Continue",
                        fontFamily = FontFamily.Serif,
                        fontSize = 23.sp,
                        lineHeight = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        textAlign = TextAlign.Center,
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Explore Louisiana's cast-bronze heritage markers, save sites you've visited, and contribute new discoveries to the guide.",
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        color = palette.textSecondary,
                        textAlign = TextAlign.Center,
                    )

                    Spacer(modifier = Modifier.height(28.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LahmButton(
                            text = "Read",
                            color = palette.tonalButtonBg,
                            contentColor = palette.tonalButtonText,
                            onClick = { openInAppBrowser(context, termsUrl) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag(TestIds.TERMS_READ_BUTTON),
                        )
                        LahmButton(
                            text = "Accept",
                            color = palette.primary,
                            onClick = { termsRepository.acceptTerms() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag(TestIds.TERMS_ACCEPT_BUTTON),
                        )
                    }
                }
            }
        }
    }
}

fun openInAppBrowser(context: Context, url: String) {
    val uri = Uri.parse(url)
    runCatching {
        val customTabs = CustomTabsIntent.Builder().build()
        customTabs.launchUrl(context, uri)
    }.onFailure {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        }
    }
}
