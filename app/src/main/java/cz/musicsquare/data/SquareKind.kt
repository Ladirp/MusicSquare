package cz.musicsquare.data

import cz.musicsquare.data.db.TrackEntity
import cz.musicsquare.data.db.hasCurrentFeatures

/**
 * Druhy čtverců. Svislá osa je u všech stejná (nahoře rychlá / energická, dole pomalá),
 * liší se vodorovná osa.
 */
enum class SquareKind(
    val label: String,
    val leftLabel: String,
    val rightLabel: String,
    val description: String,
) {
    Mood("Nálada", "Tmavá", "Jasná", "Vzrušující, radostná, vášnivá a klidná hudba"),
    Character("Charakter", "Jemná", "Tvrdá", "Rychlá, pomalá, jemná a tvrdá hudba"),
    Complexity("Složitost", "Jednoduchá", "Složitá", "Rychlá, pomalá, jednoduchá a složitá hudba");

    /** Vodorovná souřadnice skladby v tomto čtverci (-1..1). */
    fun xOf(t: TrackEntity): Float = when (this) {
        Mood -> t.moodX
        Character -> t.characterX
        Complexity -> t.complexityX
    }

    /** Skladba má pro tento čtverec platné souřadnice. */
    fun isPlaced(t: TrackEntity): Boolean = when (this) {
        Mood -> t.analyzed
        else -> t.hasCurrentFeatures && !t.analysisFailed
    }
}
