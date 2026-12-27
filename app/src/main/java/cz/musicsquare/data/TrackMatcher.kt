package cz.musicsquare.data

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/** Popis skladby nezávislý na telefonu (čísla skladeb v MediaStore jsou na každém telefonu jiná). */
data class TrackRef(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val path: String,
)

/** Hledá skladby ze zálohy mezi skladbami v tomto telefonu. */
object TrackMatcher {
    private const val MAX_DURATION_DIFF_MS = 3_000L

    /** Vrací mapu: číslo skladby v záloze → číslo stejné skladby v telefonu. Nenalezené v ní nejsou. */
    fun match(backup: Map<Long, TrackRef>, device: Map<Long, TrackRef>): Map<Long, Long> {
        val byTitle = device.entries.groupBy { norm(it.value.title) }
        return buildMap {
            for ((oldId, ref) in backup) {
                val best = byTitle[norm(ref.title)].orEmpty()
                    .filter { isSame(ref, it.value) }
                    .maxWithOrNull(
                        compareBy<Map.Entry<Long, TrackRef>> { score(ref, it.value) }
                            .thenBy { it.key == oldId }
                            .thenByDescending { abs(ref.durationMs - it.value.durationMs) },
                    )
                if (best != null) put(oldId, best.key)
            }
        }
    }

    /** Stejný název a délka, k tomu stejný interpret nebo velikost souboru („Neznámý interpret“ se liší podle jazyka). */
    private fun isSame(a: TrackRef, b: TrackRef): Boolean =
        abs(a.durationMs - b.durationMs) <= MAX_DURATION_DIFF_MS &&
            (norm(a.artist) == norm(b.artist) || sameSize(a, b))

    /** Při více kopiích skladby rozhodne totožný soubor, pak složka a album. */
    private fun score(a: TrackRef, b: TrackRef): Int =
        (if (sameSize(a, b)) 4 else 0) +
            (if (a.path == b.path) 2 else 0) +
            (if (norm(a.album) == norm(b.album)) 1 else 0)

    private fun sameSize(a: TrackRef, b: TrackRef) = a.sizeBytes > 0 && a.sizeBytes == b.sizeBytes

    private fun norm(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFC).trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
}
