package nl.agroqirax.top2000.core.live

import nl.agroqirax.top2000.core.text.TextNormalizer

/** NPO's stream titles look like "Queen - Bohemian Rhapsody", spelled as in their playout system. */
object IcyTitle {
    /** Whether the stream title [icy] is about the song titled [title] (loosely: case, accents, brackets). */
    fun matches(icy: String, title: String): Boolean {
        val song = compact(title)
        if (song.isEmpty()) return false
        val stream = compact(icy)
        // Very short titles ("One") must be the whole part after the dash, not just any substring.
        if (song.length < 5) return stream.endsWith(song)
        return stream.contains(song)
    }

    private fun compact(s: String) = TextNormalizer.title(s).replace(" ", "")
}
