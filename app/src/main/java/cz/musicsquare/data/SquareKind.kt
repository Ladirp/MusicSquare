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
    Character(R.string.sq_char, R.string.sq_char_left, R.string.sq_char_right, R.string.sq_char_desc),
    /** Žánry v oblastech čtverce; uvnitř oblasti nahoře energičtější, dole klidnější skladby. */
    Genre(R.string.sq_genre, R.string.sq_genre, R.string.sq_genre, R.string.sq_genre_desc);

    val label: String get() = str(labelRes)
    val leftLabel: String get() = str(leftRes)
    val rightLabel: String get() = str(rightRes)
    val description: String get() = str(descriptionRes)

    /** Vodorovná souřadnice skladby v tomto čtverci (-1..1). */
    fun xOf(t: TrackEntity): Float = when (this) {
        Mood -> t.moodX
        Character -> t.characterX
        Genre -> GenreLayout.x(t)
    }

    /** Svislá souřadnice skladby v tomto čtverci (-1..1). */
    fun yOf(t: TrackEntity): Float = when (this) {
        Genre -> GenreLayout.y(t)
        else -> t.moodY
    }

    /** Skladba má pro tento čtverec platné souřadnice. */
    fun isPlaced(t: TrackEntity): Boolean = when (this) {
        Mood -> t.analyzed
        Character -> t.hasCurrentFeatures && !t.analysisFailed
        Genre -> GenreLayout.anchorOf(t) != null
    }
}

/**
 * Rozmístění žánrů ve čtverci: šest oblastí ve dvou řadách.
 * Nahoře energičtější (rock, pop, elektronická), dole klidnější (klasická, jazz, hip-hop).
 * Uvnitř oblasti se skladba posune podle vlastní energie (nahoru/dolů) a barvy zvuku (vlevo/vpravo),
 * takže i v rámci žánru jde vybrat svižnější nebo klidnější hudbu.
 */
object GenreLayout {
    private const val SPREAD = 0.27f

    val anchors: List<Pair<cz.musicsquare.scan.Genre, Pair<Float, Float>>> = listOf(
        cz.musicsquare.scan.Genre.Rock to (-0.667f to 0.5f),
        cz.musicsquare.scan.Genre.Pop to (0f to 0.5f),
        cz.musicsquare.scan.Genre.Electronic to (0.667f to 0.5f),
        cz.musicsquare.scan.Genre.Classical to (-0.667f to -0.5f),
        cz.musicsquare.scan.Genre.Jazz to (0f to -0.5f),
        cz.musicsquare.scan.Genre.HipHop to (0.667f to -0.5f),
    )

    fun anchorOf(t: TrackEntity): Pair<Float, Float>? {
        val g = cz.musicsquare.scan.Genre.of(t.genre) ?: return null
        return anchors.firstOrNull { it.first == g }?.second
    }

    /** Odchylka uvnitř oblasti: podle analýzy, jinak stabilní „náhodná“ podle ID skladby. */
    private fun offset(t: TrackEntity): Pair<Float, Float> =
        if (t.analyzed) t.moodX.coerceIn(-1f, 1f) to t.moodY.coerceIn(-1f, 1f)
        else {
            val h = (t.id * 2654435761L).toInt()
            ((h and 0xFFFF) / 32767.5f - 1f) to (((h ushr 16) and 0xFFFF) / 32767.5f - 1f)
        }

    fun x(t: TrackEntity): Float = (anchorOf(t)?.first ?: 0f) + offset(t).first * SPREAD
    fun y(t: TrackEntity): Float = (anchorOf(t)?.second ?: 0f) + offset(t).second * SPREAD

    /** Žánr nejbližší bodu (pro popisek výběru). */
    fun nearest(x: Float, y: Float): cz.musicsquare.scan.Genre =
        anchors.minBy { (_, a) -> (a.first - x) * (a.first - x) + (a.second - y) * (a.second - y) }.first
}
