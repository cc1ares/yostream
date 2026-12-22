package id.suarastream.app

import android.app.DownloadManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var controller by mutableStateOf<MediaController?>(null)

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        future.addListener({ controller = future.get() }, MoreExecutors.directExecutor())
    }

    override fun onStop() {
        controller?.release()
        controller = null
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SuaraStreamApp(controller)
                }
            }
        }
    }
}

@Composable
fun SuaraStreamApp(controller: MediaController?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var source by remember { mutableStateOf(SourceType.YOUTUBE) }
    var input by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Pilih sumber YouTube atau Spotify.") }
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var currentTrack by remember { mutableStateOf<Track?>(null) }
    var isPlaying by remember { mutableStateOf(false) }

    fun playTrack(track: Track) {
        if (track.streamUrl.isBlank()) {
            if (!track.externalUrl.isNullOrBlank()) {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(track.externalUrl)))
                status = "Membuka lagu penuh di Spotify..."
            } else {
                status = "Pratinjau audio tidak tersedia untuk lagu ini."
            }
            return
        }
        currentTrack = track
        val item = MediaItem.Builder()
            .setUri(track.streamUrl)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .build()
            )
            .build()
        controller?.setMediaItem(item)
        controller?.prepare()
        controller?.play()
        isPlaying = true
        status = "Memutar di background: ${track.title}"
    }

    fun downloadTrack(track: Track) {
        val url = track.downloadUrl ?: return
        val req = DownloadManager.Request(Uri.parse(url))
            .setTitle(track.title)
            .setDescription("Mengunduh MP3...")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(
                Environment.DIRECTORY_MUSIC,
                "${track.title.replace(Regex("[^a-zA-Z0-9 _-]"), "")}.mp3"
            )
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        dm.enqueue(req)
        status = "Mengunduh ${track.title}.mp3 ke folder Music..."
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("SuaraStream", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))

        TabRow(selectedTabIndex = if (source == SourceType.YOUTUBE) 0 else 1) {
            Tab(
                selected = source == SourceType.YOUTUBE,
                onClick = { source = SourceType.YOUTUBE; input = ""; status = "Tempel tautan YouTube." },
                text = { Text("YouTube") }
            )
            Tab(
                selected = source == SourceType.SPOTIFY,
                onClick = { source = SourceType.SPOTIFY; input = ""; status = "Cari lagu di Spotify." },
                text = { Text("Spotify") }
            )
        }

        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = {
                    Text(if (source == SourceType.YOUTUBE) "Link YouTube" else "Judul lagu / artis")
                }
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                if (input.isBlank()) return@Button
                scope.launch {
                    status = "Memuat..."
                    try {
                        if (source == SourceType.YOUTUBE) {
                            val track = ApiClient.loadYouTubeUrl(input)
                            tracks = listOf(track) + tracks.filter { it.id != track.id }
                            playTrack(track)
                        } else {
                            tracks = ApiClient.searchSpotify(input)
                            status = "Ditemukan ${tracks.size} lagu Spotify."
                        }
                    } catch (e: Exception) {
                        status = e.message ?: "Terjadi kesalahan."
                    }
                }
            }) {
                Text(if (source == SourceType.YOUTUBE) "Putar" else "Cari")
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.height(12.dp))

        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tracks, key = { "${it.source}-${it.id}" }) { track ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { playTrack(track) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${track.artist} • ${track.source.name}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (track.downloadUrl != null) {
                            IconButton(onClick = { downloadTrack(track) }) {
                                Icon(Icons.Default.Download, contentDescription = "Unduh MP3")
                            }
                        }
                    }
                }
            }
        }

        currentTrack?.let { now ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(now.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(now.artist, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = {
                        if (isPlaying) controller?.pause() else controller?.play()
                        isPlaying = !isPlaying
                    }) {
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause"
                        )
                    }
                }
            }
        }
    }
}
