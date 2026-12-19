package cz.musicsquare.widget

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import cz.musicsquare.playback.PlayerHolder

/**
 * Tlačítka widgetu. Když služba přehrávání běží, ovládá se přehrávač přímo.
 * Když neběží, tlačítko Přehrát ji spustí přes MediaButtonReceiver a obnoví poslední frontu.
 */
class WidgetActionReceiver : BroadcastReceiver() {

    @OptIn(UnstableApi::class)
    override fun onReceive(context: Context, intent: Intent) {
        val player = PlayerHolder.player
        if (player != null) {
            when (intent.action) {
                ACTION_PLAY_PAUSE -> if (player.isPlaying) player.pause() else {
                    if (player.playbackState == Player.STATE_IDLE) player.prepare()
                    if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
                    player.play()
                }
                ACTION_NEXT -> player.seekToNext()
                ACTION_PREVIOUS -> player.seekToPrevious()
            }
            return
        }
        if (intent.action == ACTION_PLAY_PAUSE) {
            val media = Intent(Intent.ACTION_MEDIA_BUTTON)
                .setComponent(ComponentName(context, MediaButtonReceiver::class.java))
                .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
            runCatching { MediaButtonReceiver().onReceive(context, media) }
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "cz.musicsquare.widget.PLAY_PAUSE"
        const val ACTION_NEXT = "cz.musicsquare.widget.NEXT"
        const val ACTION_PREVIOUS = "cz.musicsquare.widget.PREVIOUS"
    }
}
