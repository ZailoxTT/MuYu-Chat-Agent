package com.muyuchat.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import com.muyuchat.core.designsystem.McaDialog
import com.muyuchat.core.designsystem.McaIconButton
import com.muyuchat.core.designsystem.McaIcons

private const val ABOUT_AUTHOR = "lyydfys"
private const val ABOUT_REPOSITORY = "lyydfys/MuYu-Chat-Agent"
private const val ABOUT_AUTHOR_URL = "https://github.com/$ABOUT_AUTHOR"
private const val ABOUT_REPOSITORY_URL = "https://github.com/$ABOUT_REPOSITORY"
private const val ABOUT_ISSUES_URL = "$ABOUT_REPOSITORY_URL/issues"
private const val ABOUT_DONATE_URL = "$ABOUT_REPOSITORY_URL/blob/master/docs/DONATE.md"

private const val ABOUT_PREFERENCES = "mca_about_ui"
private const val ABOUT_STAR_DISMISSED_KEY = "star_dismissed"
private const val ABOUT_SKIPPED_VERSION_KEY = "skipped_version"

/**
 * Settings -> About. Reuses the existing app-update owner state; this screen never starts a second
 * update flow or persists update metadata of its own. The two UI-only preferences (star banner and
 * skipped version) stay beside the screen because they do not describe app or model state.
 */
@Composable
internal fun SettingsAboutScreen(
    state: SettingsUiState,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenRelease: () -> Unit,
    onOpenWebPage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val preferences = remember {
        context.getSharedPreferences(ABOUT_PREFERENCES, Context.MODE_PRIVATE)
    }
    var starDismissed by remember {
        mutableStateOf(preferences.getBoolean(ABOUT_STAR_DISMISSED_KEY, false))
    }
    var skippedVersion by remember {
        mutableStateOf(preferences.getString(ABOUT_SKIPPED_VERSION_KEY, "").orEmpty())
    }
    var showSponsor by rememberSaveable { mutableStateOf(false) }
    var showReleaseNotes by rememberSaveable { mutableStateOf(false) }
    var showStarGuide by rememberSaveable { mutableStateOf(false) }

    val update = state.appUpdate
    val currentVersion = update.currentVersionName.ifBlank { "Unknown" }
    val latestVersion = update.latestVersionName
    val status = update.status.uppercase()
    val hasUpdate = aboutHasUpdate(status)
    val readyToInstall = aboutReadyToInstall(status)
    val busy = aboutBusy(status)
    val skipped = hasUpdate && !latestVersion.isNullOrBlank() && skippedVersion == latestVersion

    fun dismissStar() {
        starDismissed = true
        preferences.edit().putBoolean(ABOUT_STAR_DISMISSED_KEY, true).apply()
    }

    fun skipVersion() {
        val latest = latestVersion ?: return
        skippedVersion = latest
        preferences.edit().putString(ABOUT_SKIPPED_VERSION_KEY, latest).apply()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AboutHero(
            currentVersion = currentVersion,
            latestVersion = latestVersion,
            status = aboutStatusLabel(update),
            onCheckUpdate = onCheckUpdate,
            onOpenRelease = {
                if (update.releaseNotes.isNotBlank()) showReleaseNotes = true else onOpenRelease()
            }
        )

        if (hasUpdate && !skipped) {
            AboutUpdateCard(
                update = update,
                currentVersion = currentVersion,
                latestVersion = latestVersion,
                readyToInstall = readyToInstall,
                busy = busy,
                onDownloadUpdate = onDownloadUpdate,
                onInstallUpdate = onInstallUpdate,
                onSkip = ::skipVersion,
                onOpenRelease = onOpenRelease
            )
        } else if (skipped) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Skipped v ${latestVersion.orEmpty()}, you can re-examine it after checking for updates.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    McaButton(style = McaButtonStyle.Text, onClick = onCheckUpdate) {
                        Text("Check for updates")
                    }
                }
            }
        } else if (status == "ERROR") {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        update.message?.takeIf { it.isNotBlank() } ?: "Checking for updates failed, please try again later.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    McaButton(style = McaButtonStyle.Text, onClick = onCheckUpdate) {
                        Text("Retry")
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AboutLinkCard(
                icon = McaIcons.Person,
                title = "Main Author",
                subtitle = ABOUT_AUTHOR,
                modifier = Modifier.weight(1f),
                onClick = { onOpenWebPage(ABOUT_AUTHOR_URL) }
            )
            AboutLinkCard(
                icon = McaIcons.Code,
                title = "Open Source Warehouse",
                subtitle = ABOUT_REPOSITORY,
                modifier = Modifier.weight(1f),
                onClick = { onOpenWebPage(ABOUT_REPOSITORY_URL) }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AboutLinkCard(
                icon = McaIcons.Favorite,
                title = "Sponsoring support",
                subtitle = "Support for ongoing project development",
                modifier = Modifier.weight(1f),
                onClick = { showSponsor = true }
            )
            AboutLinkCard(
                icon = McaIcons.Feedback,
                title = "Feedback",
                subtitle = "Reporting issues or submission of recommendations",
                modifier = Modifier.weight(1f),
                onClick = { onOpenWebPage(ABOUT_ISSUES_URL) }
            )
        }

        if (!starDismissed) {
            AboutStarBanner(
                onOpenGithub = { onOpenWebPage(ABOUT_REPOSITORY_URL) },
                onShowGuide = { showStarGuide = true },
                onDismiss = ::dismissStar
            )
        }

        AboutBuildInfo(
            currentVersion = currentVersion,
            latestVersion = latestVersion,
            lastCheckedText = update.lastCheckedText,
            autoCheckEnabled = update.autoCheckEnabled
        )
    }

    if (showSponsor) {
        AboutSponsorDialog(
            onDismiss = { showSponsor = false },
            onOpenDonatePage = {
                showSponsor = false
                onOpenWebPage(ABOUT_DONATE_URL)
            },
            onOpenGithub = { onOpenWebPage(ABOUT_REPOSITORY_URL) },
            onOpenStarGuide = {
                showSponsor = false
                showStarGuide = true
            },
            onOpenIssues = { onOpenWebPage(ABOUT_ISSUES_URL) }
        )
    }

    if (showStarGuide) {
        AboutStarGuideDialog(
            onOpenRepository = {
                showStarGuide = false
                onOpenWebPage(ABOUT_REPOSITORY_URL)
            },
            onDismiss = { showStarGuide = false }
        )
    }

    if (showReleaseNotes) {
        AboutReleaseNotesDialog(
            notes = update.releaseNotes,
            version = latestVersion ?: currentVersion,
            onOpenRelease = {
                showReleaseNotes = false
                onOpenRelease()
            },
            onDismiss = { showReleaseNotes = false }
        )
    }
}

@Composable
private fun AboutHero(
    currentVersion: String,
    latestVersion: String?,
    status: String,
    onCheckUpdate: () -> Unit,
    onOpenRelease: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Image(
                painter = painterResource(R.drawable.about_logo),
                contentDescription = null,
                modifier = Modifier.size(64.dp)
            )
            Text(
                "MCA",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                "MuYu Chat Agent, local priority... models and algorithms are in your hands",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        "v$currentVersion",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                McaButton(style = McaButtonStyle.Outlined, onClick = onCheckUpdate) {
                    Icon(McaIcons.Refresh, contentDescription = null)
                    Text("Check for updates", modifier = Modifier.padding(start = 6.dp))
                }
                McaButton(style = McaButtonStyle.Text, onClick = onOpenRelease) {
                    Icon(McaIcons.History, contentDescription = null)
                    Text("Update records", modifier = Modifier.padding(start = 6.dp))
                }
            }
            if (!latestVersion.isNullOrBlank() && latestVersion != currentVersion) {
                Text(
                    "Latest version v $latestVersion",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                status,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AboutUpdateCard(
    update: AppUpdateSettingsUiState,
    currentVersion: String,
    latestVersion: String?,
    readyToInstall: Boolean,
    busy: Boolean,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onSkip: () -> Unit,
    onOpenRelease: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "New version found v ${latestVersion.orEmpty()}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Current v $currentVersion • Newest v ${latestVersion.orEmpty()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            update.latestTitle?.takeIf { it.isNotBlank() }?.let { title ->
                Text(title, fontWeight = FontWeight.SemiBold)
            }
            update.apkSizeText.takeIf { it.isNotBlank() }?.let { size ->
                Text(
                    "Installation package: $size",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            update.message?.takeIf { it.isNotBlank() }?.let { message ->
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (update.releaseNotes.isNotBlank()) {
                ReleaseNotes(update.releaseNotes)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                McaButton(
                    style = McaButtonStyle.Primary,
                    onClick = if (readyToInstall) onInstallUpdate else onDownloadUpdate,
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            if (readyToInstall) McaIcons.InstallMobile else McaIcons.Download,
                            contentDescription = null
                        )
                    }
                    Text(
                        when {
                            readyToInstall -> "Install Updates"
                            busy -> "Processing…"
                            else -> "Update immediately"
                        },
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
                McaButton(style = McaButtonStyle.Outlined, onClick = onSkip, enabled = !busy) {
                    Text("Skip This Version")
                }
            }
            McaButton(style = McaButtonStyle.Text, onClick = onOpenRelease) {
                Icon(McaIcons.OpenInNew, contentDescription = null)
                Text("Open GitHub Release", modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun AboutLinkCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 116.dp)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AboutStarBanner(
    onOpenGithub: () -> Unit,
    onShowGuide: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    McaIcons.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "If MCA helps you,",
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        "Please order at GitHub. It means a lot to us",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                McaIconButton(
                    contentDescription = "Close Star Hint",
                    onClick = onDismiss
                ) {
                    Icon(McaIcons.Close, contentDescription = null)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                McaButton(style = McaButtonStyle.Text, onClick = onShowGuide) {
                    Text("What do you want, Star?")
                }
                McaButton(style = McaButtonStyle.Outlined, onClick = onOpenGithub) {
                    Text("Go ahead, Star")
                }
            }
        }
    }
}

@Composable
private fun AboutBuildInfo(
    currentVersion: String,
    latestVersion: String?,
    lastCheckedText: String,
    autoCheckEnabled: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Version Information", fontWeight = FontWeight.SemiBold)
            AboutInfoRow("Current Version", "v$currentVersion")
            AboutInfoRow("Latest version", latestVersion?.let { "v$it" } ?: "Not yet checked")
            AboutInfoRow("Last Check", lastCheckedText.ifBlank { "—" })
            AboutInfoRow("Autocheck", if (autoCheckEnabled) "On" else "Off")
            AboutInfoRow("Open Source Licence", "Apache-2.0")
        }
    }
}

@Composable
private fun AboutInfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
        )
    }
}

@Composable
private fun AboutSponsorDialog(
    onDismiss: () -> Unit,
    onOpenDonatePage: () -> Unit,
    onOpenGithub: () -> Unit,
    onOpenStarGuide: () -> Unit,
    onOpenIssues: () -> Unit
) {
    val context = LocalContext.current
    var showQr by rememberSaveable { mutableStateOf(false) }

    fun shareProject() {
        val url = ABOUT_REPOSITORY_URL
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "MCA — MuYu Chat Agent\n$url")
        }
        val chooser = Intent.createChooser(send, "Share MCA").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }.onFailure {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("MCA", url))
            Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
        }
    }

    McaDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.about_logo),
                    contentDescription = null,
                    modifier = Modifier.size(40.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("Sponsoring support", fontWeight = FontWeight.Bold)
                    Text(
                        "If MCA helps you,",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                McaIconButton(contentDescription = "Close Sponsorship Support", onClick = onDismiss) {
                    Icon(McaIcons.Close, contentDescription = null)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "The continuous maintenance of the open source project requires every support. You can click Star, share the project or go to GitHub to support ongoing development.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    McaButton(style = McaButtonStyle.Primary, onClick = onOpenDonatePage) {
                        Icon(McaIcons.Favorite, contentDescription = null)
                        Text("To sponsor it", modifier = Modifier.padding(start = 6.dp))
                    }
                    McaButton(style = McaButtonStyle.Outlined, onClick = onOpenGithub) {
                        Icon(McaIcons.Star, contentDescription = null)
                        Text("Go ahead, Star", modifier = Modifier.padding(start = 6.dp))
                    }
                    McaButton(style = McaButtonStyle.Outlined, onClick = ::shareProject) {
                        Icon(McaIcons.Share, contentDescription = null)
                        Text("Share items", modifier = Modifier.padding(start = 6.dp))
                    }
                    McaButton(style = McaButtonStyle.Outlined, onClick = onOpenIssues) {
                        Icon(McaIcons.Feedback, contentDescription = null)
                        Text("Feedback", modifier = Modifier.padding(start = 6.dp))
                    }
                }
                Text(
                    "The sponsorship is entirely voluntary and does not affect any function. Thank you for every support!",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                McaButton(style = McaButtonStyle.Text, onClick = onOpenStarGuide) {
                    Text("I don't know how, Star? Check the tutorial")
                }
                McaButton(style = McaButtonStyle.Text, onClick = { showQr = !showQr }) {
                    Text(if (showQr) "Zoom out of line" else "Scanning sponsorship (in-country direct connection)")
                }
                if (showQr) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AboutQrCode(
                            drawable = R.drawable.about_alipay_qr,
                            label = "Pay the treasure",
                            modifier = Modifier.weight(1f)
                        )
                        AboutQrCode(
                            drawable = R.drawable.about_wechat_qr,
                            label = "Micro-credit payments",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        "GitHub can directly use the upper offline acclaim code when visiting instability.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            McaButton(style = McaButtonStyle.Outlined, onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun AboutStarGuideDialog(
    onOpenRepository: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    fun copyRepositoryLink() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("MCA GitHub", ABOUT_REPOSITORY_URL))
        Toast.makeText(context, "Repository Link Copyed", Toast.LENGTH_SHORT).show()
    }

    McaDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    McaIcons.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text("MCA. Order Star", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    "Star is completely free of charge, with only one GitHub account. Three steps can be completed: ",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AboutStarStep(
                    index = 1,
                    title = "Open Project Home Page",
                    detail = "The bottom button opens the GitHub official repository; if loads are slow, try again later."
                )
                AboutStarStep(
                    index = 2,
                    title = "Login or Register GitHub",
                    detail = "There is no account number to register on site, only one mailbox."
                )
                AboutStarStep(
                    index = 3,
                    title = "Click on the top right corner, Star",
                    detail = "The button becomes Starred, which means Star is successful."
                )
                Text(
                    "Point Star only needs to log in to GitHub, not to change the code, and not to incur any cost.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            McaButton(style = McaButtonStyle.Primary, onClick = onOpenRepository) {
                Icon(McaIcons.Star, contentDescription = null)
                Text("Open the warehouse and do it, Star", modifier = Modifier.padding(start = 6.dp))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                McaButton(style = McaButtonStyle.Text, onClick = ::copyRepositoryLink) {
                    Text("Copy Link")
                }
                McaButton(style = McaButtonStyle.Text, onClick = onDismiss) {
                    Text("Close")
                }
            }
        }
    )
}

@Composable
private fun AboutStarStep(index: Int, title: String, detail: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(24.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "$index",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AboutQrCode(drawable: Int, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Image(
            painter = painterResource(drawable),
            contentDescription = "${label} paycode",
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Fit
        )
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AboutReleaseNotesDialog(
    notes: String,
    version: String,
    onOpenRelease: () -> Unit,
    onDismiss: () -> Unit
) {
    McaDialog(
        onDismissRequest = onDismiss,
        title = { Text("Update records. v $version", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (notes.isBlank()) {
                    Text("The release note was not filled in.", style = MaterialTheme.typography.bodySmall)
                } else {
                    ReleaseNotes(notes)
                }
            }
        },
        confirmButton = {
            McaButton(style = McaButtonStyle.Text, onClick = onOpenRelease) {
                Text("Open GitHub Release")
            }
        },
        dismissButton = {
            McaButton(style = McaButtonStyle.Text, onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

private fun aboutHasUpdate(status: String): Boolean =
    status == "AVAILABLE" || status == "DOWNLOADING" || status == "VERIFYING" ||
        status == "READY_TO_INSTALL" || status == "READY" || (status.contains("可更新") || status.contains("update available", ignoreCase = true))

private fun aboutReadyToInstall(status: String): Boolean =
    status == "READY_TO_INSTALL" || status == "READY" || (status.contains("可安装") || status.contains("ready to install", ignoreCase = true))

private fun aboutBusy(status: String): Boolean =
    status == "CHECKING" || status == "DOWNLOADING" || status == "VERIFYING" ||
        (status.contains("检查中") || status.contains("checking", ignoreCase = true)) || (status.contains("下载中") || status.contains("downloading", ignoreCase = true)) || (status.contains("校验中") || status.contains("verifying", ignoreCase = true))

private fun aboutStatusLabel(update: AppUpdateSettingsUiState): String {
    val status = update.status.uppercase()
    val latest = update.latestVersionName
    return when {
        status == "IDLE" || status.isBlank() -> "No update check yet"
        status == "CHECKING" -> "Checking GitHub Releases…"
        status == "UP_TO_DATE" -> "Updated V ${latest ?: update.currentVersionName.ifBlank { "—" }}"
        status == "AVAILABLE" -> "New version found v ${latest.orEmpty()}"
        status == "DOWNLOADING" -> "Downloading update…"
        status == "VERIFYING" -> "Verifying update package…"
        status == "READY_TO_INSTALL" || status == "READY" -> "Update ready to install"
        status == "ERROR" -> update.message?.takeIf { it.isNotBlank() } ?: "Update check failed"
        else -> update.message?.takeIf { it.isNotBlank() } ?: update.status
    }
}
