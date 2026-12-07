package com.tvtools.app.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tvtools.app.R
import com.tvtools.app.data.Announcement
import com.tvtools.app.data.AnnouncementFeed
import com.tvtools.app.data.currentAnnouncement
import com.tvtools.app.ui.common.AnnouncementCard as LocalNoticeCard
import java.io.IOException
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private sealed interface AnnouncementsState {
    data object Loading : AnnouncementsState
    data object Unavailable : AnnouncementsState
    data class Loaded(val notices: List<Announcement>) : AnnouncementsState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnouncementsScreen(onBack: () -> Unit) {
    var refresh by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<AnnouncementsState>(AnnouncementsState.Loading) }
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val localNotice = remember(context) { currentAnnouncement(context.resources) }
    var localDismissed by remember { mutableStateOf(false) }
    val reload = {
        state = AnnouncementsState.Loading
        refresh += 1
    }
    LaunchedEffect(refresh) {
        state = try {
            AnnouncementsState.Loaded(AnnouncementFeed.load())
        } catch (_: IOException) {
            AnnouncementsState.Unavailable
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.announcements_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = reload, enabled = state !is AnnouncementsState.Loading) {
                        Icon(Icons.Default.Refresh, stringResource(R.string.announcements_refresh))
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (localNotice != null && !localDismissed) {
                    item {
                        LocalNoticeCard(
                            announcement = localNotice,
                            onJoin = { runCatching { uriHandler.openUri(localNotice.url) } },
                            onDismiss = { localDismissed = true },
                        )
                    }
                }
                when (val current = state) {
                    AnnouncementsState.Loading -> item {
                        AnnouncementStatus(R.string.announcements_loading) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                    AnnouncementsState.Unavailable -> item {
                        AnnouncementStatus(R.string.announcements_unavailable) {
                            TextButton(onClick = reload) { Text(stringResource(R.string.retry)) }
                        }
                    }
                    is AnnouncementsState.Loaded -> {
                        if (current.notices.isEmpty()) {
                            if (localNotice == null || localDismissed) {
                                item { AnnouncementStatus(R.string.announcements_empty) }
                            }
                        } else {
                            items(current.notices) { notice -> AnnouncementCard(notice) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnnouncementStatus(message: Int, content: @Composable () -> Unit = {}) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(message),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        content()
    }
}

@Composable
private fun AnnouncementCard(notice: Announcement) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = notice.title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = dateFormat.format(notice.publishedOn),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(notice.message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
