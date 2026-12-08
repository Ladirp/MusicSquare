package cz.musicsquare.alarm

import cz.musicsquare.R
import cz.musicsquare.str

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.util.Log
import androidx.core.app.NotificationCompat
import cz.musicsquare.MusicSquareApp
import cz.musicsquare.data.db.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Budík: spustí hudbu (rádio, rozposlouchanou frontu nebo oblíbenou skladbu), zobrazí
 * celoobrazovkové upozornění se Zastavit / Odložit a naplánuje další zazvonění.
 * Po restartu telefonu budík znovu naplánuje.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as MusicSquareApp
        val c = app.container
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
            -> AlarmScheduler.reschedule(context, c.alarmStore.state.value)

            ACTION_STOP -> {
                c.playerConnection.pause()
                cancelNotification(context)
            }

            ACTION_SNOOZE -> {
                c.playerConnection.pause()
                cancelNotification(context)
                val s = c.alarmStore.update { it.copy(snoozeAt = System.currentTimeMillis() + SNOOZE_MIN * 60_000L) }
                AlarmScheduler.reschedule(context, s)
            }

            ACTION_FIRE -> {
                val pending = goAsync()
                // Další zazvonění: jednorázový budík se vypne, opakovaný se posune na další den
                val s = c.alarmStore.update {
                    val snooze = intent.getBooleanExtra(EXTRA_SNOOZE, false)
                    when {
                        snooze -> it.copy(snoozeAt = 0L)
                        it.days.isEmpty() -> it.copy(enabled = false, snoozeAt = 0L)
                        else -> it.copy(snoozeAt = 0L)
                    }
                }
                AlarmScheduler.reschedule(context, s)
                showNotification(context)
                c.appScope.launch {
                    try {
                        ring(context, s)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    /** Spustí hudbu, souběžně zesilování a pojistku, že opravdu hraje. */
    private suspend fun ring(context: Context, s: AlarmSettings) {
        val c = (context.applicationContext as MusicSquareApp).container
        try {
            startMusic(context, s)
        } catch (e: Exception) {
            Log.w(TAG, "Budík: spuštění hudby selhalo", e)
        }
        // Zesilování hned od začátku (dřív začínalo až po 20 s pojistky, takže budík byl skoro potichu)
        c.appScope.launch { fadeIn(context, s) }
        // Pojistka: když po 12 s nic nehraje (např. rádio bez internetu), pustí se hudba z telefonu
        delay(12_000)
        if (!c.playerConnection.state.value.isPlaying) {
            Log.w(TAG, "Budík: po 12 s nic nehraje, pouštím hudbu z telefonu")
            runCatching { playRandom(context) }
            c.playerConnection.setVolume(1f)
        }
    }

    private suspend fun startMusic(context: Context, s: AlarmSettings) {
        val c = (context.applicationContext as MusicSquareApp).container
        val player = c.playerConnection
        // Aby budík nebyl potichu: hlasitost hudby aspoň na 40 %
        runCatching {
            val am = context.getSystemService(AudioManager::class.java)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val min = (max * 0.4f).toInt().coerceAtLeast(1)
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) < min) am.setStreamVolume(AudioManager.STREAM_MUSIC, min, 0)
        }
        player.setVolume(if (s.fadeIn) START_VOLUME else 1f)

        val started = when (s.source) {
            AlarmSource.RADIO -> c.radioRepository.byUuid(s.radioUuid)?.let { player.playRadio(it); true } ?: false
            AlarmSource.TRACK -> c.trackRepository.getByIds(listOf(s.trackId)).firstOrNull()?.let { t ->
                // Oblíbená skladba a po ní hudba stejné nálady
                val rest = withContext(Dispatchers.Default) {
                    cz.musicsquare.data.TrackRepository.nearestTo(c.trackRepository.getAll(), t.moodX, t.moodY, 40)
                        .filter { it.id != t.id }
                }
                player.playTracks(listOf(t) + rest, 0); true
            } ?: false
            AlarmSource.RESUME -> resume(context)
        }
        if (!started) playRandom(context)
    }

    private suspend fun resume(context: Context): Boolean {
        val c = (context.applicationContext as MusicSquareApp).container
        if (withTimeoutOrNull(5_000) { c.playerConnection.resumeIfQueued() } == true) return true
        val r = c.playbackMemory.restore() ?: return false
        c.playerConnection.playItems(
            r.items.mediaItems, r.items.startIndex,
            if (r.items.startPositionMs > 0) r.items.startPositionMs else 0L,
            r.shuffle, r.repeatMode,
        )
        return true
    }

    private suspend fun playRandom(context: Context) {
        val c = (context.applicationContext as MusicSquareApp).container
        val all: List<TrackEntity> = c.trackRepository.getAll()
        if (all.isNotEmpty()) c.playerConnection.playTracks(all.shuffled().take(50), 0)
    }

    private suspend fun fadeIn(context: Context, s: AlarmSettings) {
        if (!s.fadeIn) return
        val player = (context.applicationContext as MusicSquareApp).container.playerConnection
        for (i in 1..20) {
            delay(1_000)
            player.setVolume(START_VOLUME + (1f - START_VOLUME) * i / 20f)
        }
    }

    companion object {
        private const val TAG = "AlarmReceiver"
        const val ACTION_FIRE = "cz.musicsquare.alarm.FIRE"
        const val ACTION_STOP = "cz.musicsquare.alarm.STOP"
        const val ACTION_SNOOZE = "cz.musicsquare.alarm.SNOOZE"
        const val EXTRA_SNOOZE = "snooze"
        const val SNOOZE_MIN = 10
        private const val START_VOLUME = 0.35f

        /**
         * Záloha z obrazovky budíku: běží v popředí, takže smí přehrávání spustit vždy.
         * Když po pár sekundách nic nehraje, spustí hudbu znovu.
         */
        fun ensurePlaying(context: Context) {
            val c = (context.applicationContext as MusicSquareApp).container
            c.appScope.launch {
                delay(4_000)
                if (!c.playerConnection.state.value.isPlaying) {
                    Log.w(TAG, "Budík: z obrazovky budíku spouštím hudbu znovu")
                    AlarmReceiver().ring(context, c.alarmStore.state.value.copy(fadeIn = false))
                }
            }
        }
        private const val CHANNEL = "alarm"
        private const val NOTIF_ID = 7100

        private fun action(context: Context, action: String, req: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context, req,
                Intent(context, AlarmReceiver::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        fun showNotification(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, str(R.string.alarm), NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null) // zvuk obstará hudba
                }
            )
            val full = PendingIntent.getActivity(
                context, 7110,
                Intent(context, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(str(R.string.alarm_ringing))
                .setContentText(str(R.string.alarm_ringing_text))
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setOngoing(true)
                .setFullScreenIntent(full, true)
                .setContentIntent(full)
                .addAction(0, str(R.string.alarm_snooze, SNOOZE_MIN), action(context, ACTION_SNOOZE, 7111))
                .addAction(0, str(R.string.alarm_stop), action(context, ACTION_STOP, 7112))
                .build()
            runCatching { nm.notify(NOTIF_ID, n) }
        }

        fun cancelNotification(context: Context) {
            context.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)
        }
    }
}
