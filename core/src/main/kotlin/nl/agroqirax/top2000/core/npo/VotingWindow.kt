package nl.agroqirax.top2000.core.npo

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.MonthDay

/** When people can vote for a Top 2000, epoch seconds. */
data class VotingWindow(val opens: Long, val closes: Long) {
    enum class Notice { OPEN, ENDS_SOON }

    /** The morning before the day it closes. */
    val remindAt: Long
        get() = Instant.ofEpochSecond(closes).atZone(AMSTERDAM).toLocalDate().minusDays(1).atTime(REMIND_HOUR, 0).atZone(AMSTERDAM).toEpochSecond()

    /** What to tell at [now], if anything. That it's open isn't news anymore once it ends soon. */
    fun noticeAt(now: Long): Notice? = when {
        now < opens || now >= closes -> null
        now >= remindAt -> Notice.ENDS_SOON
        else -> Notice.OPEN
    }

    /** When there's something new to tell after [now]; null when that was all. */
    fun nextAfter(now: Long): Long? = listOf(opens, remindAt).filter { it > now }.minOrNull()

    companion object {
        private const val REMIND_HOUR = 10

        /** Voting opened on 1 December 2025 and 30 November 2026; NPO made the 2026 page five days before. */
        private val LOOK_FROM = MonthDay.of(11, 22)
        private val LOOK_UNTIL = MonthDay.of(12, 10)

        /** Whether it makes sense to ask NPO about this year's voting on [date]. */
        fun mayBeAnnounced(date: LocalDate): Boolean = MonthDay.from(date) in LOOK_FROM..LOOK_UNTIL

        fun url(year: Int): String = "https://npo.nl/luister/stem/${slug(year)}"

        private fun slug(year: Int) = "npo-radio-2-top-2000-$year"

        /** From the voting page ([url]) of [year]; null when it doesn't say. */
        fun parse(html: String, year: Int): VotingWindow? {
            val flight = VoteListPage.flightText(html)
            val at = flight.indexOf(ROUND).takeIf { it >= 0 } ?: return null
            val json = VoteListPage.jsonObjectAt(flight, at + ROUND.length) ?: return null
            val round = runCatching { NpoJson.decodeFromString<Round>(json) }.getOrNull()?.takeIf { it.slug == slug(year) } ?: return null
            val opens = seconds(round.publishedAt) ?: return null
            val closes = seconds(round.votingUnpublishedAt) ?: return null
            return VotingWindow(opens, closes).takeIf { opens < closes }
        }

        private const val ROUND = "\"roundData\":"

        private fun seconds(time: String?): Long? = runCatching { Instant.parse(time).epochSecond }.getOrNull()
    }

    @Serializable
    private class Round(val slug: String? = null, val publishedAt: String? = null, val votingUnpublishedAt: String? = null)
}
