package cz.musicsquare.playback

import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import cz.musicsquare.R
import cz.musicsquare.widget.PlayerWidget

/**
 * Dlaždice v rychlém nastavení Androidu: jedno klepnutí spustí nebo pozastaví přehrávání
 * i bez otevírání aplikace (naváže na poslední frontu nebo rádio).
 */
class QuickPlayTileService : TileService() {

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                )
            ) updateTile()
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        PlayerHolder.player?.addListener(listener)
        updateTile()
    }

    override fun onStopListening() {
        PlayerHolder.player?.removeListener(listener)
        super.onStopListening()
    }

    @OptIn(UnstableApi::class)
    override fun onClick() {
        super.onClick()
        val player = PlayerHolder.player
        if (player != null) {
            val wasPlaying = player.isPlaying
            if (wasPlaying) {
                player.pause()
            } else {
                if (player.playbackState == Player.STATE_IDLE) player.prepare()
                if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
                player.play()
            }
            updateTile(playingOverride = !wasPlaying)
        } else {
            val media = Intent(Intent.ACTION_MEDIA_BUTTON)
                .setComponent(ComponentName(this, MediaButtonReceiver::class.java))
                .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
            runCatching { MediaButtonReceiver().onReceive(this, media) }
            updateTile(playingOverride = true)
        }
    }

    private fun updateTile(playingOverride: Boolean? = null) {
        val tile = qsTile ?: return
        val player = PlayerHolder.player
        val playing = playingOverride ?: (player?.isPlaying == true)
        val title = when {
            player != null -> {
                val md = player.mediaMetadata
                val radio = isRadioId(player.currentMediaItem?.mediaId)
                (if (radio) md.title?.toString()?.ifBlank { null } ?: md.artist else md.title ?: md.displayTitle)
                    ?.toString()?.trim().orEmpty()
            }
            else -> PlayerWidget.WidgetState.load(this).title.trim()
        }
        tile.label = title.ifBlank { getString(R.string.tile_quick_play) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(if (playing) R.string.tile_playing else R.string.tile_paused)
        }
        tile.icon = Icon.createWithResource(
            this,
            if (playing) R.drawable.ic_w_pause else R.drawable.ic_w_play,
        )
        tile.state = if (playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}
