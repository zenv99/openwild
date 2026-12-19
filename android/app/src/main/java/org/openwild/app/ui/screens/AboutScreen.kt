@file:OptIn(ExperimentalMaterial3Api::class)

package org.openwild.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.openwild.app.BuildConfig
import org.openwild.app.R
import org.openwild.app.ui.AppViewModel
import org.openwild.app.ui.Contribute
import org.openwild.app.ui.OnlineSearchAboutBlock
import org.openwild.app.ui.Footer
import org.openwild.app.ui.Screen
import org.openwild.app.ui.ScrollColumn
import org.openwild.app.ui.SectionCard
import org.openwild.app.ui.SubmitSettings
import org.openwild.app.ui.ThemeMode
import org.openwild.app.ui.UiState
import org.openwild.app.ui.WarningBox
import org.openwild.app.ui.theme.HeroGradient
import org.openwild.app.ui.theme.Leaf
import org.openwild.app.ui.theme.Lime

/** Version and updates first, then safety, appearance, feedback, support, credits and privacy. */
@Composable
fun AboutScreen(state: UiState, vm: AppViewModel) {
    val context = LocalContext.current
    ScrollColumn {
        // 1. App name and version
        Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(HeroGradient).padding(horizontal = 20.dp, vertical = 24.dp)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, color = Color.White)
                Text(
                    stringResource(R.string.about_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(stringResource(R.string.created_by), color = Lime, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
            }
        }

        // 2. App updates
        SectionCard(stringResource(R.string.updates_title), Icons.Filled.Update, MaterialTheme.colorScheme.primary) {
            Text(stringResource(R.string.updates_body))
            Text(BuildConfig.REPO_URL, fontWeight = FontWeight.Bold)
        }

        // Online search unlock ($4.99 beta); offline OpenWild stays 100% free
        SectionCard(stringResource(R.string.paywall_title), Icons.Filled.Cloud, MaterialTheme.colorScheme.primary) {
            OnlineSearchAboutBlock(vm.onlineUnlock)
        }

        // Donate: Bitcoin and Monero, each with a QR code and a copy button
        if (BuildConfig.SHOW_DONATIONS) {
            BitcoinDonateSection()
        }

        // 3. Safety
        SectionCard(stringResource(R.string.about_safety_title), Icons.Filled.Shield, MaterialTheme.colorScheme.error) {
            WarningBox(stringResource(R.string.results_safety_note))
        }

        // 4. Appearance
        SectionCard(stringResource(R.string.appearance), Icons.Filled.Palette, MaterialTheme.colorScheme.primary) {
            val modes = listOf(ThemeMode.DARK to R.string.theme_dark, ThemeMode.LIGHT to R.string.theme_light, ThemeMode.SYSTEM to R.string.theme_system)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                modes.forEachIndexed { i, (m, label) ->
                    SegmentedButton(
                        selected = state.themeMode == m,
                        onClick = { vm.setThemeMode(m) },
                        shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                    ) { Text(stringResource(label)) }
                }
            }
        }

        // 5. Feedback and support
        SectionCard(stringResource(R.string.feedback_title), Icons.Filled.Feedback, MaterialTheme.colorScheme.primary) {
            Text(stringResource(R.string.feedback_body))
            val errors = org.openwild.app.ui.rememberErrorReporter(state, vm, org.openwild.app.core.ErrorReport.Screen.ABOUT)
            Button(onClick = { errors.open() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.err_button))
            }
            Text(stringResource(R.string.err_about_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { Contribute.sendFeedback(context) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.feedback_send))
            }
        }

        // 6. Help make it better
        SectionCard(stringResource(R.string.contribute_title), Icons.Filled.Groups, MaterialTheme.colorScheme.primary) {
            Text(stringResource(R.string.contribute_body))
            AboutLink(Icons.Filled.VerifiedUser, stringResource(R.string.contribute_review)) {
                Contribute.open(context, "${BuildConfig.REPO_URL}/blob/main/CONTRIBUTING.md")
            }
            AboutLink(Icons.Filled.Translate, stringResource(R.string.contribute_translate)) {
                Contribute.open(context, "${BuildConfig.REPO_URL}/blob/main/CONTRIBUTING.md#ways-to-help")
            }
            AboutLink(Icons.Filled.Info, stringResource(R.string.contribute_inat)) {
                Contribute.open(context, "https://www.inaturalist.org")
            }
            AboutLink(Icons.Filled.Code, stringResource(R.string.source_code)) {
                Contribute.open(context, BuildConfig.REPO_URL)
            }
        }

        // 7. Credits and licenses
        SectionCard(stringResource(R.string.about_credits_licenses_title), Icons.Filled.PhotoLibrary, Leaf) {
            Text(stringResource(R.string.about_photo_credits_body), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = { vm.go(Screen.Credits) }, enabled = vm.pack != null, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.credits))
            }
            HorizontalDivider()
            AboutLink(Icons.Filled.Code, stringResource(R.string.about_license_link)) {
                Contribute.open(context, "${BuildConfig.REPO_URL}/blob/main/LICENSE")
            }
        }

        // 8. Privacy
        SectionCard(stringResource(R.string.privacy_title), Icons.Filled.Lock, Leaf) {
            Text(stringResource(R.string.privacy_body))
        }

        // 8b. Sending photos: photo sharing, precise location and background (same switches as the send screen)
        SectionCard(stringResource(R.string.sub_settings_title), Icons.Filled.PhotoLibrary, Leaf) {
            SubmitSettings()
        }

        // 9. About the project (moved from the top card)
        SectionCard(stringResource(R.string.about_project_title), Icons.Filled.Info, MaterialTheme.colorScheme.primary) {
            Text(stringResource(R.string.creator_bio))
            Text(stringResource(R.string.gift_line), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Footer()
    }
}

/** A full-width list row that opens a link: icon, label, chevron. */
@Composable
private fun AboutLink(icon: ImageVector, label: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(label, Modifier.weight(1f), textAlign = TextAlign.Start)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp))
        }
    }
}
