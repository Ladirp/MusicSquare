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
 * Rozmístění žánrů v šestiúhelníku (souřadnice -1..1, osa y nahoru).
 * Šestiúhelník má ploché hrany nahoře a dole; každý žánr má jednu výseč od středu k hraně:
 * Pop nahoře, Elektronická vpravo nahoře, Hip-hop vpravo dole, Jazz dole, Klasická vlevo dole, Rock vlevo nahoře.
 * U středu jsou klidnější skladby, u okraje energičtější; napříč výsečí se skladby rozprostřou podle barvy zvuku.
 */
object GenreLayout {
    /** Poloměr šestiúhelníku (střed → roh). */
    const val RADIUS = 0.86f
    /** Vzdálenost středu od hrany. */
    val APOTHEM = RADIUS * 0.8660254f

    /** Žánr a úhel středu jeho výseče ve stupních (0° = vpravo, proti směru hodinových ručiček). */
    val sectors: List<Pair<cz.musicsquare.scan.Genre, Float>> = listOf(
        cz.musicsquare.scan.Genre.Pop to 90f,
        cz.musicsquare.scan.Genre.Electronic to 30f,
        cz.musicsquare.scan.Genre.HipHop to 330f,
        cz.musicsquare.scan.Genre.Jazz to 270f,
        cz.musicsquare.scan.Genre.Classical to 210f,
        cz.musicsquare.scan.Genre.Rock to 150f,
    )

    fun angleOf(g: cz.musicsquare.scan.Genre): Float = sectors.first { it.first == g }.second

    private fun sectorOf(t: TrackEntity): Float? {
        val g = cz.musicsquare.scan.Genre.of(t.genre) ?: return null
        return sectors.firstOrNull { it.first == g }?.second
    }

    fun anchorOf(t: TrackEntity): Float? = sectorOf(t)

    /** Odchylka uvnitř výseče: podle analýzy, jinak stabilní „náhodná“ podle ID skladby. */
    private fun offset(t: TrackEntity): Pair<Float, Float> =
        if (t.analyzed) t.moodX.coerceIn(-1f, 1f) to t.moodY.coerceIn(-1f, 1f)
        else {
            val h = (t.id * 2654435761L).toInt()
            ((h and 0xFFFF) / 32767.5f - 1f) to (((h ushr 16) and 0xFFFF) / 32767.5f - 1f)
        }

    private fun polar(t: TrackEntity): Pair<Float, Float> {
        val center = sectorOf(t) ?: return 0f to 0f
        val (ox, oy) = offset(t)
        val angle = center + ox * 22f
        val r = APOTHEM * (0.2f + 0.72f * (oy + 1f) / 2f)
        return angle to r
    }

    fun x(t: TrackEntity): Float = polar(t).let { (a, r) -> r * kotlin.math.cos(Math.toRadians(a.toDouble())).toFloat() }
    fun y(t: TrackEntity): Float = polar(t).let { (a, r) -> r * kotlin.math.sin(Math.toRadians(a.toDouble())).toFloat() }

    /** Žánr, do jehož výseče bod padne. */
    fun nearest(x: Float, y: Float): cz.musicsquare.scan.Genre {
        val deg = ((Math.toDegrees(kotlin.math.atan2(y.toDouble(), x.toDouble())) + 360.0) % 360.0).toFloat()
        return sectors.minBy { (_, c) -> val d = kotlin.math.abs(deg - c) % 360f; minOf(d, 360f - d) }.first
    }

    /** Relativní vzdálenost od středu (0 = střed, 1 = hrana). */
    fun energyOf(x: Float, y: Float): Float = kotlin.math.sqrt(x * x + y * y) / APOTHEM
}
