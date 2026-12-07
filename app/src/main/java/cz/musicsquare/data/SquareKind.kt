package cz.musicsquare.data

import cz.musicsquare.R
import cz.musicsquare.str

import cz.musicsquare.data.db.TrackEntity
import cz.musicsquare.data.db.hasCurrentFeatures

/**
 * Druhy čtverců. Svislá osa je u všech stejná (nahoře rychlá / energická, dole pomalá),
 * liší se vodorovná osa.
 */
enum class SquareKind(
    private val labelRes: Int,
    private val leftRes: Int,
    private val rightRes: Int,
    private val descriptionRes: Int,
) {
    Mood(R.string.sq_mood, R.string.sq_mood_left, R.string.sq_mood_right, R.string.sq_mood_desc),
    Character(R.string.sq_char, R.string.sq_char_left, R.string.sq_char_right, R.string.sq_char_desc);

    val label: String get() = str(labelRes)
    val leftLabel: String get() = str(leftRes)
    val rightLabel: String get() = str(rightRes)
    val description: String get() = str(descriptionRes)

    /** Vodorovná souřadnice skladby v tomto čtverci (-1..1). */
    fun xOf(t: TrackEntity): Float = when (this) {
        Mood -> t.moodX
        Character -> t.characterX
    }

    /** Skladba má pro tento čtverec platné souřadnice. */
    fun isPlaced(t: TrackEntity): Boolean = when (this) {
        Mood -> t.analyzed
        else -> t.hasCurrentFeatures && !t.analysisFailed
    }
}
