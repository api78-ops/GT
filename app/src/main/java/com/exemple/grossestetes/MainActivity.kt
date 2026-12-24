package com.exemple.grossestetes

import android.content.Context
import android.os.Bundle
import android.text.Html
import android.util.Xml
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay15
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.net.URL

data class Episode(
    val id: String,
    val title: String,
    val pubDate: String,
    val audioUrl: String,
    val societaires: List<String>,
    val isBestOf: Boolean
)

class MainActivity : ComponentActivity() {
    private var player: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        player = ExoPlayer.Builder(this).build()

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                GrossesTetes143App(player = player!!)
            }
        }
    }

    override fun onDestroy() {
        player?.release()
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GrossesTetes143App(player: ExoPlayer) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("gt_prefs", Context.MODE_PRIVATE) }

    var episodes by remember { mutableStateOf<List<Episode>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var query by remember { mutableStateOf("") }
    var selectedSocietaires by remember { mutableStateOf<Set<String>>(emptySet()) }
    var matchAll by remember { mutableStateOf(true) } // true = ET, false = OU
    var showSocietairesSheet by remember { mutableStateOf(false) }

    var currentEpisode by remember { mutableStateOf<Episode?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var listenedIds by remember {
        mutableStateOf(prefs.getStringSet("listened", emptySet())?.toSet() ?: emptySet())
    }

    LaunchedEffect(Unit) {
        try {
            episodes = withContext(Dispatchers.IO) { fetchAndParseRss() }
        } catch (e: Exception) {
            errorMsg = "Erreur RSS : ${e.localizedMessage}"
        } finally {
            isLoading = false
        }
    }

    val allSocietaires = remember(episodes) {
        episodes.flatMap { it.societaires }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
    }

    val filteredEpisodes = remember(episodes, query, selectedSocietaires, matchAll) {
        episodes.filter { ep ->
            val matchesQuery = query.isBlank() ||
                ep.title.contains(query, ignoreCase = true) ||
                ep.societaires.any { it.contains(query, ignoreCase = true) }

            val matchesCast = if (selectedSocietaires.isEmpty()) {
                true
            } else if (matchAll) {
                selectedSocietaires.all { it in ep.societaires }
            } else {
                selectedSocietaires.any { it in ep.societaires }
            }
            matchesQuery && matchesCast
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Les Grosses Têtes", fontWeight = FontWeight.Bold)
                        Text(
                            "Intégrale RTL • Style 1.4.3",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showSocietairesSheet = true }) {
                        Icon(Icons.Default.FilterList, contentDescription = "Tous les sociétaires")
                    }
                }
            )
        },
        bottomBar = {
            currentEpisode?.let { ep ->
                Surface(tonalElevation = 10.dp) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    ep.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    ep.societaires.joinToString(", "),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            IconButton(onClick = {
                                player.seekTo((player.currentPosition - 15_000).coerceAtLeast(0))
                            }) {
                                Icon(Icons.Default.Replay30, contentDescription = "-15s")
                            }
                            IconButton(onClick = {
                                if (player.isPlaying) {
                                    player.pause()
                                    isPlaying = false
                                } else {
                                    player.play()
                                    isPlaying = true
                                }
                            }) {
                                Icon(
                                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Lecture"
                                )
                            }
                            IconButton(onClick = {
                                player.seekTo(player.currentPosition + 30_000)
                            }) {
                                Icon(Icons.Default.Forward30, contentDescription = "+30s")
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                placeholder = { Text("Rechercher un épisode ou un sociétaire") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                FilterChip(
                    selected = matchAll,
                    onClick = { matchAll = true },
                    label = { Text("Tous cochés (ET)") },
                    modifier = Modifier.padding(end = 8.dp)
                )
                FilterChip(
                    selected = !matchAll,
                    onClick = { matchAll = false },
                    label = { Text("Au moins un (OU)") }
                )
            }

            if (allSocietaires.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 6.dp)
                ) {
                    if (selectedSocietaires.isNotEmpty()) {
                        item {
                            AssistChip(
                                onClick = { selectedSocietaires = emptySet() },
                                label = { Text("Reset (${selectedSocietaires.size})") }
                            )
                        }
                    }
                    items(allSocietaires.take(30)) { name ->
                        val active = name in selectedSocietaires
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedSocietaires = if (active) selectedSocietaires - name
                                else selectedSocietaires + name
                            },
                            label = { Text(name) }
                        )
                    }
                }
            }

            when {
                isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                errorMsg != null -> Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
                else -> {
                    Text(
                        "${filteredEpisodes.size} épisode(s)",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filteredEpisodes, key = { it.id }) { ep ->
                            val isListened = ep.id in listenedIds
                            ElevatedCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        currentEpisode = ep
                                        val updated = listenedIds + ep.id
                                        listenedIds = updated
                                        prefs.edit().putStringSet("listened", updated).apply()

                                        player.setMediaItem(MediaItem.fromUri(ep.audioUrl))
                                        player.prepare()
                                        player.play()
                                        isPlaying = true
                                    }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            ep.title,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (isListened) {
                                            Text(
                                                "Écouté",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                    }
                                    Text(ep.pubDate, style = MaterialTheme.typography.bodySmall)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = when {
                                            ep.societaires.isNotEmpty() -> ep.societaires.joinToString(" • ")
                                            ep.isBestOf -> "Best-of (casting non listé)"
                                            else -> "Casting non détecté"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSocietairesSheet) {
        ModalBottomSheet(onDismissRequest = { showSocietairesSheet = false }) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(
                    "Cocher les sociétaires",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(allSocietaires) { name ->
                        val checked = name in selectedSocietaires
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedSocietaires = if (checked) selectedSocietaires - name
                                    else selectedSocietaires + name
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Spacer(Modifier.width(8.dp))
                            Text(name)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

fun fetchAndParseRss(): List<Episode> {
    val rssUrl = "https://feeds.audiomeans.fr/feed/1028e2fd-0c0e-4e7b-ba81-3db1f003e10a.xml"
    val episodes = mutableListOf<Episode>()
    URL(rssUrl).openStream().use { input ->
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, "UTF-8")

        var inItem = false
        var title = ""
        var pubDate = ""
        var description = ""
        var audioUrl = ""

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "item" -> {
                        inItem = true
                        title = ""; pubDate = ""; description = ""; audioUrl = ""
                    }
                    "title" -> if (inItem) title = parser.nextText().trim()
                    "pubDate" -> if (inItem) pubDate = parser.nextText().trim()
                    "description" -> if (inItem) description = parser.nextText().trim()
                    "enclosure" -> if (inItem) {
                        audioUrl = parser.getAttributeValue(null, "url") ?: ""
                    }
                }
                XmlPullParser.END_TAG -> if (parser.name == "item" && inItem) {
                    if (audioUrl.isNotEmpty()) {
                        val plainDesc = Html.fromHtml(description, Html.FROM_HTML_MODE_LEGACY).toString()
                        episodes.add(
                            Episode(
                                id = audioUrl,
                                title = title,
                                pubDate = pubDate.take(16),
                                audioUrl = audioUrl,
                                societaires = extractSocietaires(plainDesc),
                                isBestOf = title.contains("Best of", ignoreCase = true)
                            )
                        )
                    }
                    inItem = false
                }
            }
            eventType = parser.next()
        }
    }
    return episodes
}

fun extractSocietaires(desc: String): List<String> {
    val regex = Regex("""Avec\s+([^.!]+?)(?:!|\.|\s+Retrouvez)""", RegexOption.IGNORE_CASE)
    val match = regex.find(desc)?.groupValues?.get(1) ?: return emptyList()

    val normalizedMap = mapOf(
        "karina marmimon" to "Karina Marimon",
        "christhophe beaugrand" to "Christophe Beaugrand",
        "frank ferrand" to "Franck Ferrand"
    )

    return match
        .replace(Regex("""comme invité.*$""", RegexOption.IGNORE_CASE), "")
        .split(Regex(""",|\set\s"""))
        .map { it.trim().trimEnd('!', '.', ' ') }
        .filter { it.length in 2..35 }
        .map { raw -> normalizedMap[raw.lowercase()] ?: raw }
        .distinct()
}
