package cz.musicsquare.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder

/**
 * Přehrávač ze služby. Aplikace i služba běží v jednom procesu, takže frontu lze upravit
 * přímo (synchronně) – to je potřeba pro „Hrát další“ i v náhodném pořadí.
 */
object PlayerHolder {
    @Volatile var player: ExoPlayer? = null
}

/** Úpravy fronty „Hrát další“ / „Přidat do fronty“ (běží na hlavním vlákně). */
@OptIn(UnstableApi::class)
object QueueOps {

    /**
     * Vloží [items] hned za aktuální skladbu ([next] = true) nebo na konec fronty.
     * Při náhodném pořadí se nové skladby zařadí do náhodného pořadí na stejné místo,
     * takže „Hrát další“ opravdu hraje jako další.
     */
    fun insert(p: Player, items: List<MediaItem>, next: Boolean) {
        if (items.isEmpty()) return
        if (p.mediaItemCount == 0) {
            p.setMediaItems(items)
            p.prepare()
            p.play()
            return
        }
        val at = if (next) p.currentMediaItemIndex + 1 else p.mediaItemCount
        p.addMediaItems(at, items)
        if (p is ExoPlayer && p.shuffleModeEnabled) {
            val inserted = (at until at + items.size).toList()
            val order = shuffledOrder(p).filterNot { it in inserted.toSet() }
            val cur = order.indexOf(p.currentMediaItemIndex)
            val newOrder = if (next && cur >= 0) {
                order.take(cur + 1) + inserted + order.drop(cur + 1)
            } else order + inserted
            if (newOrder.size == p.mediaItemCount) {
                p.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(newOrder.toIntArray(), System.nanoTime()))
            }
        }
    }

    /** Přesune položku fronty o jedno místo v pořadí přehrávání (nahoru = dřív). */
    fun moveEarlier(p: Player, index: Int) {
        if (p is ExoPlayer && p.shuffleModeEnabled) {
            val order = shuffledOrder(p).toMutableList()
            val pos = order.indexOf(index)
            if (pos <= 0) return
            order.add(pos - 1, order.removeAt(pos))
            p.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order.toIntArray(), System.nanoTime()))
        } else if (index > 0) {
            p.moveMediaItem(index, index - 1)
        }
    }

    /** Přesune položku [fromIndex] na pozici [toIndex] v pořadí přehrávání (i při náhodném pořadí). */
    fun moveItem(p: Player, fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        if (fromIndex !in 0 until p.mediaItemCount || toIndex !in 0 until p.mediaItemCount) return
        if (p is ExoPlayer && p.shuffleModeEnabled) {
            val order = shuffledOrder(p).toMutableList()
            val fromPos = order.indexOf(fromIndex)
            val toPos = order.indexOf(toIndex)
            if (fromPos < 0 || toPos < 0 || fromPos == toPos) return
            order.add(toPos, order.removeAt(fromPos))
            p.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order.toIntArray(), System.nanoTime()))
        } else {
            p.moveMediaItem(fromIndex, toIndex)
        }
    }

    /** Odstraní všechny následující skladby ve frontě, aktuálně hranou nechá hrát. */
    fun clearUpcoming(p: Player) {
        val order = shuffledOrder(p)
        val cur = order.indexOf(p.currentMediaItemIndex)
        if (cur < 0) return
        // Od nejvyššího indexu, aby se zbývající neposunuly; už přehrané skladby zůstanou
        order.drop(cur + 1).sortedDescending().forEach { p.removeMediaItem(it) }
    }

    /** Indexy fronty v pořadí, v jakém budou hrát (s ohledem na náhodné pořadí). */
    fun shuffledOrder(p: Player): List<Int> {
        val tl = p.currentTimeline
        if (tl.isEmpty) return emptyList()
        val out = ArrayList<Int>(tl.windowCount)
        var i = tl.getFirstWindowIndex(p.shuffleModeEnabled)
        while (i != C.INDEX_UNSET && out.size < tl.windowCount) {
            out += i
            i = tl.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled)
        }
        return out
    }
}
