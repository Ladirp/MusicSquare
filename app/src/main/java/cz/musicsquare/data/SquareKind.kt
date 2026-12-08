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
 * Rozmístění žánrů ve čtverci (souřadnice -1..1, osa y nahoru).
 * Každý žánr, který má v knihovně aspoň jednu skladbu, dostane výseč od středu k okraji čtverce
 * a „svůj“ úsek hrany (při čtyřech žánrech přesně jednu stranu). Žánry bez skladeb se nezobrazují,
 * takže nevzniká prázdné místo. U středu jsou klidnější skladby, u okraje energičtější;
 * napříč výsečí se skladby rozprostřou podle barvy zvuku.
 */
object GenreLayout {
    /** Pořadí žánrů po směru hodinových ručiček, první nahoře. */
    private val ORDER = listOf(
        cz.musicsquare.scan.Genre.Pop,
        cz.musicsquare.scan.Genre.Electronic,
        cz.musicsquare.scan.Genre.HipHop,
        cz.musicsquare.scan.Genre.Jazz,
        cz.musicsquare.scan.Genre.Classical,
        cz.musicsquare.scan.Genre.Rock,
    )

    /** Body končí kousek před okrajem, aby na kraji zbylo místo pro názvy žánrů. */
    const val MAX_R = 0.84f
    private const val MIN_R = 0.16f

    /** Žánr a úhel středu jeho výseče ve stupních (0° = vpravo, proti směru hodinových ručiček). */
    @Volatile var sectors: List<Pair<cz.musicsquare.scan.Genre, Float>> = layout(ORDER)
        private set

    /** Šířka jedné výseče ve stupních. */
    val width: Float get() = 360f / sectors.size.coerceAtLeast(1)

    private fun layout(list: List<cz.musicsquare.scan.Genre>): List<Pair<cz.musicsquare.scan.Genre, Float>> {
        val step = 360f / list.size
        return list.mapIndexed { i, g -> g to (((90f - i * step) % 360f) + 360f) % 360f }
    }

    /** Nastaví žánry, které mají aspoň jednu skladbu (volá obrazovka čtverce při změně knihovny). */
    fun setPresent(present: Set<cz.musicsquare.scan.Genre>) {
        val list = ORDER.filter { it in present }.ifEmpty { ORDER }
        if (list != sectors.map { it.first }) sectors = layout(list)
    }

    /** Měřítko, kterým paprsek pod úhlem [deg] dosáhne okraje čtverce. */
    fun edgeScale(deg: Float): Float {
        val rad = Math.toRadians(deg.toDouble())
        return (1.0 / maxOf(kotlin.math.abs(kotlin.math.cos(rad)), kotlin.math.abs(kotlin.math.sin(rad)))).toFloat()
    }

    /** Bod na okraji čtverce pod úhlem [deg], vynásobený [r] (1 = přímo na hraně). */
    fun edgePoint(deg: Float, r: Float = 1f): Pair<Float, Float> {
        val rad = Math.toRadians(deg.toDouble())
        val s = edgeScale(deg) * r
        return (kotlin.math.cos(rad) * s).toFloat() to (kotlin.math.sin(rad) * s).toFloat()
    }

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

    private fun point(t: TrackEntity): Pair<Float, Float> {
        val center = sectorOf(t) ?: return 0f to 0f
        val (ox, oy) = offset(t)
        val angle = center + ox * width * 0.38f
        val r = MIN_R + (MAX_R - MIN_R) * (oy + 1f) / 2f
        return edgePoint(angle, r)
    }

    fun x(t: TrackEntity): Float = point(t).first
    fun y(t: TrackEntity): Float = point(t).second

    /** Žánr, do jehož výseče bod padne. */
    fun nearest(x: Float, y: Float): cz.musicsquare.scan.Genre {
        val deg = ((Math.toDegrees(kotlin.math.atan2(y.toDouble(), x.toDouble())) + 360.0) % 360.0).toFloat()
        return sectors.minBy { (_, c) -> val d = kotlin.math.abs(deg - c) % 360f; minOf(d, 360f - d) }.first
    }

    /** Relativní vzdálenost od středu (0 = střed, 1 = okraj oblasti bodů). */
    fun energyOf(x: Float, y: Float): Float = maxOf(kotlin.math.abs(x), kotlin.math.abs(y)) / MAX_R
}
