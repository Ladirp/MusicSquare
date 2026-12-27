package cz.musicsquare.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import cz.musicsquare.MainActivity
import cz.musicsquare.R

/**
 * Widget na plochu: obal, název a interpret, tlačítka předchozí / přehrát‑pauza / další.
 * Tlačítka fungují i když aplikace neběží – Přehrát pak pokračuje tam, kde uživatel skončil.
 */
class PlayerWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val live = cz.musicsquare.playback.PlayerHolder.player
        val last = WidgetState.load(context).copy(playing = live?.isPlaying == true)
        manager.updateAppWidget(ids, build(context, last, null))
    }

    data class Info(val title: String, val artist: String, val playing: Boolean)

    object WidgetState {
        private const val PREFS = "widget"
        fun load(c: Context): Info {
            val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return Info(
                p.getString("title", "") ?: "",
                p.getString("artist", "") ?: "",
                p.getBoolean("playing", false),
            )
        }

        fun save(c: Context, i: Info) {
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("title", i.title)
                .putString("artist", i.artist)
                .putBoolean("playing", i.playing)
                .apply()
        }
    }

    companion object {
        /** Překreslí všechny widgety (volá PlaybackService při změně skladby / stavu). */
        fun push(context: Context, info: Info, cover: Bitmap?) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, PlayerWidget::class.java))
            if (ids.isEmpty()) return
            WidgetState.save(context, info)
            manager.updateAppWidget(ids, build(context, info, cover))
        }

        fun hasWidgets(context: Context): Boolean =
            AppWidgetManager.getInstance(context)
                .getAppWidgetIds(ComponentName(context, PlayerWidget::class.java)).isNotEmpty()

        private fun build(context: Context, info: Info, cover: Bitmap?): RemoteViews =
            RemoteViews(context.packageName, R.layout.widget_player).apply {
                setTextViewText(R.id.widget_title, info.title.ifBlank { context.getString(R.string.app_name) })
                setTextViewText(R.id.widget_artist, info.artist.ifBlank { context.getString(R.string.widget_tap_to_play) })
                if (cover != null) setImageViewBitmap(R.id.widget_cover, cover)
                else setImageViewResource(R.id.widget_cover, R.drawable.ic_w_note)
                setImageViewResource(R.id.widget_play, if (info.playing) R.drawable.ic_w_pause else R.drawable.ic_w_play)
                setContentDescription(
                    R.id.widget_play,
                    context.getString(if (info.playing) R.string.pause else R.string.play),
                )
                setOnClickPendingIntent(R.id.widget_play, action(context, WidgetActionReceiver.ACTION_PLAY_PAUSE, 1))
                setOnClickPendingIntent(R.id.widget_next, action(context, WidgetActionReceiver.ACTION_NEXT, 2))
                setOnClickPendingIntent(R.id.widget_prev, action(context, WidgetActionReceiver.ACTION_PREVIOUS, 3))
                setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(
                        context, 0,
                        Intent(context, MainActivity::class.java)
                            .setAction(MainActivity.ACTION_OPEN_PLAYER)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            }

        private fun action(context: Context, action: String, code: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context, code,
                Intent(context, WidgetActionReceiver::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}
