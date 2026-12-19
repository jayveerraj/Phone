package com.jayveerraj.phone.ui

import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jayveerraj.phone.R
import com.jayveerraj.phone.app
import com.jayveerraj.phone.data.Messaging
import com.jayveerraj.phone.data.Numbers
import com.jayveerraj.phone.recording.Recording
import com.jayveerraj.phone.recording.RecorderService
import kotlinx.coroutines.launch

/** Plays one recording at a time. */
@Stable
class RecordingPlayer(private val context: android.content.Context) {
    var playing by mutableStateOf<Uri?>(null)
        private set
    private var player: MediaPlayer? = null

    fun toggle(uri: Uri) {
        val wasPlaying = playing == uri
        stop()
        if (wasPlaying) return
        player = runCatching {
            MediaPlayer().apply {
                setDataSource(context, uri)
                setOnCompletionListener { stop() }
                prepare()
                start()
            }
        }.getOrNull()
        playing = if (player != null) uri else null
    }

    fun stop() {
        runCatching { player?.release() }
        player = null
        playing = null
    }
}

@Composable
fun rememberRecordingPlayer(): RecordingPlayer {
    val context = LocalContext.current
    val player = remember { RecordingPlayer(context.applicationContext) }
    DisposableEffect(player) { onDispose { player.stop() } }
    return player
}

@Composable
fun RecordingsScreen(viewModel: MainViewModel, back: () -> Unit) {
    val context = LocalContext.current
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val finished = recordings.filter { it.end > 0 }
    val player = rememberRecordingPlayer()
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf<Recording?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.recordings)) },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } },
            )
        },
    ) { padding ->
        if (finished.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                EmptyState(PhoneIcons.Mic, stringResource(R.string.recordings_empty_title), stringResource(R.string.recordings_empty_text, RecorderService.RELATIVE_PATH))
            }
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Text(
                    stringResource(R.string.recordings_folder, RecorderService.RELATIVE_PATH),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(finished, key = { it.uri.toString() }) { recording ->
                val playing = player.playing == recording.uri
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(onClick = { player.toggle(recording.uri) }) {
                        Icon(if (playing) PhoneIcons.Stop else Icons.Filled.PlayArrow, contentDescription = stringResource(if (playing) R.string.stop else R.string.play_recording))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            recording.name ?: Messaging.format(context, recording.number).ifBlank { stringResource(R.string.unknown_caller) },
                            style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (recording.incoming) PhoneIcons.CallReceived else PhoneIcons.CallMade, contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 4.dp).size(16.dp),
                            )
                            Text(
                                "${dateTime(recording.start)} · ${Numbers.duration(recording.durationSeconds)}",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(onClick = {
                        val share = Intent(Intent.ACTION_SEND).setType("audio/mp4")
                            .putExtra(Intent.EXTRA_STREAM, recording.uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        Dialer.open(context, Intent.createChooser(share, null))
                    }) { Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.share)) }
                    IconButton(onClick = { confirmDelete = recording }) { Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete)) }
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
    }

    confirmDelete?.let { recording ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.delete_recording_title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    if (player.playing == recording.uri) player.stop()
                    scope.launch { context.app.recordings.delete(recording) }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}
