package nl.agroqirax.top2000.core.identity

import nl.agroqirax.top2000.core.text.TextNormalizer

/** One chart entry as input for [TrackMerger]. */
data class MergeInput(
    val position: Int,
    /** Position in the previous edition, 0/null when new or re-entry. */
    val previous: Int?,
    val npoId: String?,
    val artist: String,
    val title: String,
    val historySlug: String?,
)

enum class MatchKind { NPO_ID, PREVIOUS_POSITION, HISTORY_SLUG, NAME, NEW }

data class MergedEntry(val position: Int, val canonicalId: String, val matchedBy: MatchKind)

data class MergeReport(
    val year: Int,
    val entries: List<MergedEntry>,
    /** Entries whose NPO id and `previous` link pointed at different known tracks. */
    val conflicts: List<String>,
    /** Candidates dropped because the songs had nothing in common (NPO data errors). */
    val rejected: List<String>,
) {
    fun count(kind: MatchKind) = entries.count { it.matchedBy == kind }
}

/**
 * Assigns canonical track ids to the entries of one edition.
 *
 * NPO's data has quirks we must survive: track UUIDs change between years, the same UUID is
 * sometimes reused for a different song (Coldplay's "Clocks" and its Rhythms Del Mundo cover
 * shared one in 2022–2023; Papaoutai got Alors On Danse's UUID in 2025), and a few `previous`
 * positions point at the wrong song. So:
 *
 * 1. **Strong evidence** — the known NPO UUID and NPO's `previous` position link each propose a
 *    track. Every proposal is scored by [TrackIndex.affinity] (slug/artist/title agreement),
 *    proposals with nothing in common are dropped, and the best-scoring proposals are claimed
 *    first (ties favour the UUID).
 * 2. the statistics `historyUrl` slug (re-entries), 3. normalized "artist|title",
 * 4. otherwise a new track whose NPO UUID becomes its canonical id.
 *
 * A canonical id is used at most once per edition. The same code runs in the seed tool and in
 * the app, so ids stay consistent between the bundled seed and live imports.
 */
object TrackMerger {

    private class Proposal(val index: Int, val canonical: String, val kind: MatchKind, val score: Int)

    fun merge(index: TrackIndex, year: Int, inputs: List<MergeInput>): MergeReport {
        val previousYear = index.previousYear(year)
        val assigned = arrayOfNulls<MergedEntry>(inputs.size)
        val used = HashSet<String>()
        val conflicts = mutableListOf<String>()
        val rejected = mutableListOf<String>()

        fun claim(i: Int, canonical: String?, kind: MatchKind): Boolean {
            if (canonical == null || assigned[i] != null || canonical in used) return false
            used += canonical
            assigned[i] = MergedEntry(inputs[i].position, canonical, kind)
            return true
        }

        // 1. Strong evidence: UUID and previous-position proposals, best affinity first.
        val proposals = mutableListOf<Proposal>()
        inputs.forEachIndexed { i, e ->
            val byId = e.npoId?.let(index::canonicalForNpoId)
            val byLink = e.previous?.takeIf { it > 0 && previousYear != null }
                ?.let { index.canonicalAt(previousYear!!, it) }
            if (byId != null && byLink != null && byId != byLink) {
                conflicts += "$year #${e.position} ${e.artist} – ${e.title}: id→$byId, previous #${e.previous}→$byLink"
            }
            for ((candidate, kind) in listOf(byId to MatchKind.NPO_ID, byLink to MatchKind.PREVIOUS_POSITION)) {
                if (candidate == null) continue
                val score = index.affinity(candidate, e.historySlug, e.artist, e.title)
                if (score > 0) {
                    proposals += Proposal(i, candidate, kind, score)
                } else {
                    rejected += "$year #${e.position} ${e.artist} – ${e.title}: ${kind.name.lowercase()} → $candidate"
                }
            }
        }
        proposals
            .sortedWith(compareByDescending<Proposal> { it.score }.thenBy { it.kind.ordinal })
            .forEach { claim(it.index, it.canonical, it.kind) }

        // 2. history slug, 3. normalized name
        inputs.forEachIndexed { i, e -> claim(i, index.canonicalForSlug(e.historySlug), MatchKind.HISTORY_SLUG) }
        inputs.forEachIndexed { i, e ->
            claim(i, index.canonicalForNameKey(TextNormalizer.nameKey(e.artist, e.title)), MatchKind.NAME)
        }

        // 4. new tracks: the UUID becomes the canonical id (derived id if missing or taken).
        inputs.forEachIndexed { i, e ->
            if (assigned[i] == null && (e.npoId == null || index.canonicalForNpoId(e.npoId) != null || !claim(i, e.npoId, MatchKind.NEW))) {
                claim(i, "${e.npoId ?: "unknown"}#$year-${e.position}", MatchKind.NEW)
            }
        }

        // Update the index so the next edition can link to this one.
        val byPosition = arrayOfNulls<String>(inputs.maxOfOrNull { it.position } ?: 0)
        inputs.forEachIndexed { i, e ->
            val canonical = assigned[i]!!.canonicalId
            index.register(canonical, listOfNotNull(e.npoId), e.historySlug, e.artist, e.title)
            byPosition[e.position - 1] = canonical
        }
        index.putEdition(year, byPosition)

        return MergeReport(year, assigned.map { it!! }, conflicts, rejected)
    }
}
