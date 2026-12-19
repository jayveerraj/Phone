package com.jayveerraj.phone.recording

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.jayveerraj.phone.R
import com.jayveerraj.phone.app
import com.jayveerraj.phone.call.CallActivity
import com.jayveerraj.phone.telecom.CallActionReceiver
import com.jayveerraj.phone.telecom.Notifications
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Records a call from the microphone into the shared Recordings folder. A foreground service of
 * the microphone type, because Android only lets apps use the microphone in the background from one.
 *
 * Android gives call audio itself only to the phone maker's own apps. What the microphone hears
 * during a call depends on the phone: some deliver both voices, some mostly the user's, some only
 * silence. The service watches for silence and reports it, so the call screen can say so.
 */
class RecorderService : Service() {
    private var recorder: MediaRecorder? = null
    private var output: ParcelFileDescriptor? = null
    private var uri: Uri? = null
    private var startedAt = 0L
    private var heardSound = false
    private val handler = Handler(Looper.getMainLooper())

    private val monitor = object : Runnable {
        override fun run() {
            val rec = recorder ?: return
            val amplitude = runCatching { rec.maxAmplitude }.getOrDefault(0)
            if (amplitude > 0) heardSound = true
            val silencedByAndroid = runCatching { rec.activeRecordingConfiguration?.isClientSilenced == true }.getOrDefault(false)
            val silent = silencedByAndroid || (!heardSound && System.currentTimeMillis() - startedAt > SILENCE_AFTER_MS)
            val current = state.value
            if (current is RecorderState.Recording && current.silenced != silent) state.value = current.copy(silenced = silent)
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> if (recorder == null) begin(intent) else Unit
            ACTION_STOP -> finish()
            else -> if (recorder == null) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun begin(intent: Intent) {
        val number = intent.getStringExtra(EXTRA_NUMBER).orEmpty()
        val name = intent.getStringExtra(EXTRA_NAME).orEmpty()
        val incoming = intent.getBooleanExtra(EXTRA_INCOMING, false)
        // The microphone type exists from Android 11, the first version that limits background microphone use.
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        try {
            ServiceCompat.startForeground(this, Notifications.ID_RECORDING, notification(name), type)
        } catch (_: RuntimeException) {
            fail(RecorderState.Reason.BACKGROUND)
            return
        }
        startedAt = System.currentTimeMillis()
        val target = createFile(name, number, incoming)
        if (target == null) {
            fail(RecorderState.Reason.ERROR)
            return
        }
        uri = target
        val source = app.settings.current.recordSource.audioSource
        val started = startRecorder(target, source) || (source != MediaRecorder.AudioSource.MIC && startRecorder(target, MediaRecorder.AudioSource.MIC))
        if (!started) {
            runCatching { contentResolver.delete(target, null, null) }
            uri = null
            fail(RecorderState.Reason.ERROR)
            return
        }
        app.recordings.add(Recording(target, number, name.takeIf { it.isNotBlank() && it != number }, startedAt, 0, incoming))
        heardSound = false
        state.value = RecorderState.Recording(startedAt, silenced = false)
        handler.postDelayed(monitor, 1000)
    }

    private fun startRecorder(target: Uri, source: Int): Boolean {
        releaseRecorder()
        return try {
            val pfd = contentResolver.openFileDescriptor(target, "rw") ?: return false
            output = pfd
            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()
            recorder = rec
            rec.setAudioSource(source)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioChannels(1)
            rec.setAudioSamplingRate(44_100)
            rec.setAudioEncodingBitRate(96_000)
            rec.setOutputFile(pfd.fileDescriptor)
            rec.prepare()
            rec.start()
            true
        } catch (_: Exception) {
            releaseRecorder()
            false
        }
    }

    private fun createFile(name: String, number: String, incoming: Boolean): Uri? {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.US).format(Date(startedAt))
        val who = listOf(name, number).filter { it.isNotBlank() }.distinct().joinToString(" ")
            .replace(Regex("[\\\\/:*?\"<>|]"), "")
            .ifBlank { getString(R.string.unknown_caller) }
        val direction = if (incoming) "in" else "out"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$stamp $who $direction.m4a")
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, RELATIVE_PATH)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            put(MediaStore.MediaColumns.TITLE, who)
        }
        return runCatching {
            contentResolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
        }.getOrNull()
    }

    private fun finish() {
        handler.removeCallbacks(monitor)
        val target = uri
        val stopped = runCatching { recorder?.stop() }.isSuccess
        releaseRecorder()
        if (target != null) {
            if (stopped) {
                runCatching {
                    contentResolver.update(target, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                }
                app.recordings.finish(target, System.currentTimeMillis())
            } else {
                // Stopped before any audio was written: the file would not play.
                runCatching { contentResolver.delete(target, null, null) }
                app.recordings.remove(target)
            }
        }
        uri = null
        state.value = RecorderState.Idle
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun fail(reason: RecorderState.Reason) {
        state.value = RecorderState.Failed(reason)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseRecorder() {
        runCatching { recorder?.release() }
        recorder = null
        runCatching { output?.close() }
        output = null
    }

    override fun onDestroy() {
        if (recorder != null) finish()
        handler.removeCallbacks(monitor)
        super.onDestroy()
    }

    private fun notification(name: String): Notification {
        val open = PendingIntent.getActivity(this, 0, CallActivity.intent(this), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getBroadcast(
            this, 4, Intent(this, CallActionReceiver::class.java).setAction(CallActionReceiver.ACTION_STOP_RECORDING),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, Notifications.CHANNEL_RECORDING)
            .setSmallIcon(R.drawable.ic_stat_record)
            .setContentTitle(getString(R.string.recording_notification_title))
            .setContentText(name)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setUsesChronometer(true)
            .addAction(0, getString(R.string.stop_recording), stop)
            .build()
    }

    companion object {
        const val ACTION_START = "com.jayveerraj.phone.recording.START"
        const val ACTION_STOP = "com.jayveerraj.phone.recording.STOP"
        const val EXTRA_NUMBER = "number"
        const val EXTRA_NAME = "name"
        const val EXTRA_INCOMING = "incoming"
        private const val SILENCE_AFTER_MS = 5_000L

        val RELATIVE_PATH: String =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "${Environment.DIRECTORY_RECORDINGS}/Phone"
            else "${Environment.DIRECTORY_MUSIC}/Call recordings"

        val state = MutableStateFlow<RecorderState>(RecorderState.Idle)
    }
}
