@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tvtools.app.ui.about

import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tvtools.app.BuildConfig
import com.tvtools.app.R
import com.tvtools.app.ui.common.BrandMark
import kotlinx.coroutines.launch

private const val GitHub = "https://github.com/Avithegod2010"
private const val Project = "$GitHub/TV-Tools"
private const val BugReport = "$Project/issues/new?template=bug_report.yml"
private const val FeatureRequest = "$Project/issues/new?template=feature_request.yml"
private const val Improvement = "$FeatureRequest&title=%5Bimprovement%5D%20"
private const val Tellyscope = "https://github.com/man15h/tellyscope"

@Composable
fun SupportSettingsEntry(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.secondaryContainer,
        contentColor = colors.onSecondaryContainer,
    ) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.about_support_title)) },
            supportingContent = { Text(stringResource(R.string.about_support_summary)) },
            leadingContent = { Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null) },
            trailingContent = {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            },
            colors = ListItemDefaults.colors(
                containerColor = Color.Transparent,
                headlineColor = colors.onSecondaryContainer,
                supportingColor = colors.onSecondaryContainer,
                leadingIconColor = colors.onSecondaryContainer,
                trailingIconColor = colors.onSecondaryContainer,
            ),
        )
    }
}

@Composable
fun SupportScreen(
    onBack: () -> Unit,
    onOpenReleaseNotes: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenAnnouncements: () -> Unit,
    onOpenDiagnostics: () -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    val openLink = rememberOpenLink(snackbar)
    val context = LocalContext.current
    val telegramChannel = stringResource(R.string.telegram_channel_url)
    AboutPage(R.string.about_support_title, onBack, snackbar) {
        CommunityHero(onJoin = { openLink(telegramChannel) })

        SectionTitle(R.string.community_feedback_development)
        AboutRow(
            title = stringResource(R.string.community_report_bug),
            detail = stringResource(R.string.community_report_bug_detail),
            icon = Icons.Default.BugReport,
            onClick = onOpenDiagnostics,
        )
        AboutRow(
            title = stringResource(R.string.community_suggest_feature),
            detail = stringResource(R.string.community_suggest_feature_detail),
            icon = Icons.Default.Lightbulb,
            external = true,
            onClick = { openLink(FeatureRequest) },
        )
        AboutRow(
            title = stringResource(R.string.community_contact_developer),
            detail = stringResource(R.string.community_contact_developer_detail),
            icon = Icons.Default.Email,
            external = true,
            onClick = { openLink(GitHub) },
        )
        AboutRow(
            title = stringResource(R.string.community_discussions),
            detail = stringResource(R.string.community_discussions_detail),
            icon = Icons.Default.ChatBubbleOutline,
            external = true,
            onClick = { openLink("$Project/discussions") },
        )

        SectionTitle(R.string.community_support_project)
        AboutRow(
            title = stringResource(R.string.community_star_github),
            detail = stringResource(R.string.community_star_github_detail),
            icon = Icons.Default.Star,
            external = true,
            onClick = { openLink(Project) },
        )
        AboutRow(
            title = stringResource(R.string.community_view_source),
            detail = stringResource(R.string.community_view_source_detail),
            icon = Icons.Default.Code,
            external = true,
            onClick = { openLink(Project) },
        )
        AboutRow(
            title = stringResource(R.string.community_more_projects),
            detail = stringResource(R.string.community_more_projects_detail),
            icon = Icons.Default.Public,
            external = true,
            onClick = { openLink(GitHub) },
        )
        AboutRow(
            title = stringResource(R.string.about_tellyscope_title),
            detail = stringResource(R.string.about_tellyscope_detail),
            icon = Icons.Default.Public,
            external = true,
            onClick = { openLink(Tellyscope) },
        )
        AboutRow(
            title = stringResource(R.string.community_share),
            detail = stringResource(R.string.community_share_detail),
            icon = Icons.Default.Share,
        ) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "$Project")
            }
            context.startActivity(Intent.createChooser(send, null))
        }

        SectionTitle(R.string.community_app)
        AboutRow(
            title = stringResource(R.string.community_updates),
            detail = stringResource(R.string.community_updates_detail),
            icon = Icons.Default.SystemUpdate,
            onClick = onOpenUpdates,
        )
        AboutRow(
            title = stringResource(R.string.announcements_title),
            detail = stringResource(R.string.announcements_summary),
            icon = Icons.Default.Campaign,
            onClick = onOpenAnnouncements,
        )
        AboutRow(
            title = stringResource(R.string.community_release_notes),
            detail = stringResource(R.string.community_release_notes_detail),
            icon = Icons.Default.History,
            onClick = onOpenReleaseNotes,
        )

        Spacer(Modifier.size(14.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                Icons.Default.Favorite,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                stringResource(R.string.community_footer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CommunityHero(onJoin: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = colors.primaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .background(Brush.linearGradient(listOf(colors.primaryContainer, colors.secondaryContainer)))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Default.Groups,
                contentDescription = null,
                tint = colors.onPrimaryContainer,
                modifier = Modifier.size(30.dp),
            )
            Text(
                stringResource(R.string.community_hero_title),
                style = MaterialTheme.typography.headlineSmall,
                color = colors.onPrimaryContainer,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.community_hero_body),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onPrimaryContainer,
            )
            Button(onClick = onJoin, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.community_join_telegram))
            }
            Text(
                stringResource(R.string.telegram_channel_handle),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onPrimaryContainer,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
fun ReleaseNotesScreen(onBack: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    val openLink = rememberOpenLink(snackbar)
    AboutPage(R.string.about_release_notes_title, onBack, snackbar) {
        CurrentReleaseNotes(openLink)
        ReleaseTimeline()
        FeedbackLinks(openLink)
    }
}

@Composable
fun PublicReleaseNotesSheet(onDismiss: () -> Unit, onOpenSupport: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    val openLink = rememberOpenLink(snackbar)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CurrentReleaseNotes(openLink)
                SupportDevelopmentCard(onClick = onOpenSupport)
                FeedbackLinks(openLink)
                Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.done))
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun AboutPage(
    @StringRes title: Int,
    onBack: () -> Unit,
    snackbar: SnackbarHostState,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(
            Modifier.fillMaxWidth().padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
}

/** One card at the bottom of the update sheet, before the long feedback list. */
@Composable
private fun SupportDevelopmentCard(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                Icons.Default.Favorite,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.whatsnew_support_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    stringResource(R.string.whatsnew_support_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CurrentReleaseNotes(openLink: (String) -> Unit) {
    VersionCard(
        title = stringResource(R.string.about_whats_new),
        subtitle = stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
    )
    val highlights = ReleaseHistory.currentHighlights
    if (highlights.isEmpty()) {
        AboutRow(
            title = stringResource(R.string.about_public_notes),
            detail = stringResource(R.string.about_public_notes_detail),
            icon = Icons.Default.History,
            external = true,
            onClick = { openLink("$Project/releases") },
        )
    }
    for (highlight in highlights) {
        AboutRow(
            title = stringResource(highlight.title),
            detail = stringResource(highlight.detail),
            icon = Icons.Default.CheckCircle,
        )
    }
}

@Composable
private fun VersionCard(title: String, subtitle: String) {
    val colors = MaterialTheme.colorScheme
    val beta = ReleaseHistory.currentIsBeta
    Surface(shape = RoundedCornerShape(28.dp), color = colors.primaryContainer) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(colors.primaryContainer, colors.secondaryContainer)))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(shape = RoundedCornerShape(16.dp), color = colors.surface) {
                BrandMark(
                    size = 52.dp,
                    modifier = Modifier.padding(6.dp),
                )
            }
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                color = colors.onPrimaryContainer,
                modifier = Modifier.semantics { heading() },
            )
            Text(subtitle, style = MaterialTheme.typography.titleMedium, color = colors.onPrimaryContainer)
            if (beta) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    contentColor = colors.onSurface,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(Icons.Default.Science, contentDescription = null, modifier = Modifier.size(19.dp))
                        Text(stringResource(R.string.about_beta_warning), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseTimeline() {
    SectionTitle(R.string.about_beta_timeline)
    val currentVersion = BuildConfig.VERSION_NAME
    val beta = ReleaseHistory.currentIsBeta
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            TimelineEntry(
                title = stringResource(R.string.about_beta_version, ReleaseHistory.firstBetaVersion),
                detail = stringResource(R.string.about_timeline_beta),
                icon = Icons.Default.Science,
                first = true,
                last = false,
            )
            if (beta && currentVersion != ReleaseHistory.firstBetaVersion) {
                TimelineEntry(
                    title = stringResource(R.string.about_beta_version, currentVersion),
                    detail = stringResource(R.string.about_timeline_current_beta),
                    icon = Icons.Default.Science,
                    first = false,
                    last = false,
                )
            }
            TimelineEntry(
                title = stringResource(
                    if (beta) R.string.about_planned_version else R.string.about_public_version,
                    if (beta) ReleaseHistory.nextPublicVersion else currentVersion,
                ),
                detail = stringResource(if (beta) R.string.about_timeline_planned else R.string.about_timeline_public),
                icon = if (beta) Icons.Default.Flag else Icons.Default.CheckCircle,
                first = false,
                last = true,
            )
        }
    }
}

@Composable
private fun TimelineEntry(
    title: String,
    detail: String,
    icon: ImageVector,
    first: Boolean,
    last: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        modifier = Modifier.fillMaxWidth().drawBehind {
            val x = if (isRtl) size.width - 20.dp.toPx() else 20.dp.toPx()
            val nodeY = 32.dp.toPx()
            drawLine(
                color = colors.outline,
                start = Offset(x, if (first) nodeY else 0f),
                end = Offset(x, if (last) nodeY else size.height),
                strokeWidth = 2.dp.toPx(),
            )
        }.padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        IconTile(icon)
        RowText(title, detail, Modifier.weight(1f))
    }
}

@Composable
private fun FeedbackLinks(
    openLink: (String) -> Unit,
    showProjectLink: Boolean = true,
    onReportBug: (() -> Unit)? = null,
) {
    SectionTitle(R.string.about_feedback)
    Text(
        stringResource(R.string.about_feedback_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    AboutRow(stringResource(R.string.about_bug), null, Icons.Default.BugReport, external = onReportBug == null) {
        if (onReportBug == null) openLink(BugReport) else onReportBug()
    }
    AboutRow(stringResource(R.string.about_feature), null, Icons.Default.Lightbulb, true) {
        openLink(FeatureRequest)
    }
    AboutRow(stringResource(R.string.about_improvement), null, Icons.Default.Tune, true) {
        openLink(Improvement)
    }
    if (showProjectLink) {
        AboutRow(stringResource(R.string.about_source), null, Icons.Default.Code, true) {
            openLink(Project)
        }
    }
}

@Composable
private fun SectionTitle(@StringRes text: Int) {
    Text(
        stringResource(text),
        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp).semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
    )
}

@Composable
private fun AboutRow(
    title: String,
    detail: String?,
    icon: ImageVector,
    external: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTile(icon)
            RowText(title, detail, Modifier.weight(1f))
            if (external) {
                Icon(
                    Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = stringResource(R.string.about_opens_github),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    val shape = RoundedCornerShape(18.dp)
    val color = MaterialTheme.colorScheme.surfaceVariant
    if (onClick == null) {
        Surface(shape = shape, color = color, content = content)
    } else {
        Surface(onClick = onClick, shape = shape, color = color, content = content)
    }
}

@Composable
private fun IconTile(icon: ImageVector) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
private fun RowText(title: String, detail: String?, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (detail != null) {
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun rememberOpenLink(snackbar: SnackbarHostState): (String) -> Unit {
    val handler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val error = stringResource(R.string.about_link_error)
    return remember(handler, scope, snackbar, error) {
        { url ->
            try {
                handler.openUri(url)
            } catch (_: IllegalArgumentException) {
                scope.launch { snackbar.showSnackbar(error) }
            }
        }
    }
}
