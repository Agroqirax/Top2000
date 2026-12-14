package nl.agroqirax.top2000.core.text

/** One artist in a credit: [name] as written, at [start] until [end] in the credit string. */
data class CreditArtist(val name: String, val start: Int, val end: Int)

/**
 * Splits artist credits ("David Guetta & Sia") into the artists that can be opened on their own.
 *
 * Neither NPO API says who is in a credit (the song page's `artists` list is often empty or
 * incomplete), and "&" doesn't always join two artists ("Suzan & Freek", "Simon & Garfunkel").
 * So a credit only splits where the list itself shows the parts are artists:
 *
 * - Guests after "ft.", "feat.", "x", "vs.", "with" or "met", and names in brackets
 *   ("Silk Sonic (Bruno Mars & Anderson .Paak)"), are always artists of their own.
 * - Names joined by "&", ",", "+", "and" or "en" split only if at least one of them is credited
 *   on its own somewhere in the list, or as a guest: "David Guetta & Sia" splits because Sia has
 *   her own songs, "Suzan & Freek" stays whole. Known groups stay together, so
 *   "Suzan & Freek & Snelle" becomes "Suzan & Freek" and "Snelle".
 * - A bare first name before "&" that isn't an artist itself keeps the credit whole
 *   ("Ike & Tina Turner", "Sam & Dave", "Sonny & Cher"), and so does a band with "The" or "His"
 *   that has no songs of its own ("Tom Petty & The Heartbreakers", "Herman Brood & His Wild
 *   Romance"; but "Cliff Richard & The Shadows" splits).
 *
 * [credits] are all credits in the list; [split] works on any credit, also one not among them.
 */
class ArtistCredits(credits: Collection<String>) {
    private class Atom(val start: Int, val end: Int, val textAfter: String)
    private class Segment(val start: Int, val end: Int, val guest: Boolean)

    /** Normalized names that are artists, with the credits that show it. */
    private val known: Map<String, Set<String>> = HashMap<String, MutableSet<String>>().apply {
        fun add(name: String, credit: String) {
            if (name.isNotEmpty()) getOrPut(name) { HashSet() } += credit
        }
        for (credit in credits) {
            add(TextNormalizer.artist(credit), credit)
            for (segment in segments(credit)) {
                add(TextNormalizer.artist(credit.substring(segment.start, segment.end)), credit)
                if (segment.guest) atoms(credit, segment).forEach { add(key(credit, it, it), credit) }
            }
        }
    }

    /** True when another credit than [credit] shows [name] is an artist: a credit isn't evidence for itself. */
    private fun isKnown(name: String, credit: String) = known[name]?.any { it != credit } == true

    /** The artists in [credit], in order; just the credit itself when it doesn't split. */
    fun split(credit: String): List<CreditArtist> {
        val parts = segments(credit).flatMap { split(credit, it) }
        // One artist: the credit as written, brackets and all, so it finds the artist's own songs.
        if (parts.size <= 1) {
            val trimmed = credit.trim()
            if (trimmed.isEmpty()) return emptyList()
            val start = credit.indexOf(trimmed)
            return listOf(CreditArtist(trimmed, start, start + trimmed.length))
        }
        return parts
    }

    /** Normalized names of the artists in [credit] (see [TextNormalizer.artist]). */
    fun keys(credit: String): Set<String> =
        split(credit).mapTo(LinkedHashSet()) { TextNormalizer.artist(it.name) }.apply { remove("") }

    private fun split(credit: String, segment: Segment): List<CreditArtist> {
        val atoms = atoms(credit, segment)
        if (atoms.isEmpty()) return emptyList()
        val whole = listOf(part(credit, atoms.first(), atoms.last()))
        if (atoms.size == 1) return whole
        val n = atoms.size

        // best[i]: how to split atoms i until n: most atoms in known groups, then fewest groups.
        class Plan(val covered: Int, val groups: Int, val ends: List<Int>)
        val best = arrayOfNulls<Plan>(n + 1)
        best[n] = Plan(0, 0, emptyList())
        for (i in n - 1 downTo 0) {
            for (j in i + 1..n) {
                val size = j - i
                // The lead's whole group is this artist: only parts of it can show it's a collaboration.
                val isKnown = (segment.guest || size < n) && isKnown(key(credit, atoms[i], atoms[j - 1]), credit)
                if (size > 1 && !isKnown) continue
                val rest = best[j]!!
                val plan = Plan(rest.covered + if (isKnown) size else 0, rest.groups + 1, listOf(j) + rest.ends)
                val current = best[i]
                if (current == null || plan.covered > current.covered ||
                    (plan.covered == current.covered && plan.groups < current.groups)
                ) best[i] = plan
            }
        }
        val plan = best[0]!!
        if (!segment.guest && plan.covered == 0) return whole

        var from = 0
        val groups = plan.ends.map { end -> (from until end).also { from = end } }
        if (!segment.guest && groups.any { it.first == it.last && isPartOfName(credit, atoms[it.first]) }) return whole
        return groups.map { part(credit, atoms[it.first], atoms[it.last]) }
    }

    /** An unknown single atom that more likely names part of a duo or band than an artist. */
    private fun isPartOfName(credit: String, atom: Atom): Boolean {
        val name = key(credit, atom, atom)
        if (isKnown(name, credit)) return false
        val firstName = ' ' !in name && atom.textAfter.trim().let { it == "&" || it == "+" || it.equals("and", true) || it.equals("en", true) }
        return firstName || BACKING_BAND.containsMatchIn(credit.substring(atom.start, atom.end))
    }

    private fun key(credit: String, first: Atom, last: Atom) = TextNormalizer.artist(credit.substring(first.start, last.end))

    private fun part(credit: String, first: Atom, last: Atom) =
        CreditArtist(credit.substring(first.start, last.end), first.start, last.end)

    companion object {
        /** Guests: "ft. X" (also "ft.X"), "feat X", "featuring", "x", "vs.", "with", "met". */
        private val HARD = Regex(
            """\s+(?:feat|ft)\.\s*|\s+(?:feat|ft|featuring|x|vs\.?|with|met)\s+""",
            RegexOption.IGNORE_CASE,
        )

        /** Between names that may or may not be one artist. A comma before "Jr." isn't one. */
        private val SOFT = Regex(
            """\s*(?:,(?!\s*[JS]r\b)|&|\+|\s(?:and|en)\s)\s*""",
            RegexOption.IGNORE_CASE,
        )
        private val BRACKET = Regex("""[(\[{]([^)\]}]*)[)\]}]""")
        private val SEPARATOR_START = Regex("""^\s*(?:&|\+|,|and\s|en\s|feat|ft\b|featuring\s|with\s|met\s|x\s|vs\b)""", RegexOption.IGNORE_CASE)
        private val TRIM = charArrayOf(' ', '\t', '(', ')', '[', ']', '{', '}', ',')
        /** "The Heartbreakers", "His Wild Romance": a band that's only ever with its leader. */
        private val BACKING_BAND = Regex("""^(?:the|de|het|his|her|zijn|haar)\s""", RegexOption.IGNORE_CASE)

        /**
         * The lead and guest parts of [credit], as ranges in it. Brackets holding names are
         * guests ("Silk Sonic (Bruno Mars & …)"); those that continue the credit
         * ("Smokey Robinson (& The Miracles)") are read as if they weren't there.
         */
        private fun segments(credit: String): List<Segment> {
            val guestBrackets = BRACKET.findAll(credit).filter { m ->
                val inside = m.groupValues[1]
                inside.isNotBlank() && !SEPARATOR_START.containsMatchIn(inside)
            }.toList()
            val result = mutableListOf<Segment>()
            var from = 0
            var lead = true
            for (m in guestBrackets) {
                hard(credit, from, m.range.first, guest = !lead, into = result)
                lead = false
                hard(credit, m.range.first + 1, m.range.last, guest = true, into = result)
                from = m.range.last + 1
            }
            hard(credit, from, credit.length, guest = !lead, into = result)
            return result
        }

        private fun hard(credit: String, start: Int, end: Int, guest: Boolean, into: MutableList<Segment>) {
            if (start >= end) return
            var from = start
            var isGuest = guest
            for (m in HARD.findAll(credit.substring(start, end))) {
                addTrimmed(credit, from, start + m.range.first, isGuest, into)
                from = start + m.range.last + 1
                isGuest = true
            }
            addTrimmed(credit, from, end, isGuest, into)
        }

        private fun addTrimmed(credit: String, start: Int, end: Int, guest: Boolean, into: MutableList<Segment>) {
            var s = start
            var e = end
            while (s < e && credit[s] in TRIM) s++
            while (e > s && credit[e - 1] in TRIM) e--
            if (s < e) into += Segment(s, e, guest)
        }

        private fun atoms(credit: String, segment: Segment): List<Atom> {
            val text = credit.substring(segment.start, segment.end)
            val bounds = mutableListOf<Pair<Int, Int>>()
            val after = mutableListOf<String>()
            var from = 0
            for (m in SOFT.findAll(text)) {
                bounds += from to m.range.first
                after += m.value
                from = m.range.last + 1
            }
            bounds += from to text.length
            after += ""
            return bounds.mapIndexedNotNull { i, (s0, e0) ->
                var s = s0
                var e = e0
                while (s < e && text[s] in TRIM) s++
                while (e > s && text[e - 1] in TRIM) e--
                if (s < e) Atom(segment.start + s, segment.start + e, after[i]) else null
            }
        }
    }
}
