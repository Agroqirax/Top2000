package nl.agroqirax.top2000.ui.song

import org.junit.Assert.assertEquals
import org.junit.Test

class RankAxisTest {
    @Test
    fun spansTheRoundPositionsAroundTheSongs() {
        assertEquals(20..100, rankAxis(listOf(30, 60, 45)))
        assertEquals(200..1000, rankAxis(listOf(450, 700)))
        assertEquals(2..2000, rankAxis(listOf(3, 1800)))
        assertEquals(1..2000, rankAxis(listOf(1, 1800)))
    }

    @Test
    fun lowerHalfNoLongerSquashed() {
        assertEquals(1000..2000, rankAxis(listOf(1200, 1900)))
        assertEquals(1000..2000, rankAxis(listOf(1600, 1800, 1550)))
    }

    @Test
    fun keepsAtLeastTwoStepsSoSmallMovesStaySmall() {
        assertEquals(1..5, rankAxis(listOf(1)))
        assertEquals(1..5, rankAxis(listOf(1, 2)))
        assertEquals(100..500, rankAxis(listOf(100)))
        // At the bottom it grows upwards instead.
        assertEquals(1000..2000, rankAxis(listOf(1700)))
        assertEquals(1000..2000, rankAxis(listOf(2000)))
    }

    @Test
    fun fullRangeWithoutPositions() {
        assertEquals(1..2000, rankAxis(emptyList()))
    }

    @Test
    fun gridlinesEndsFirstThenRoundest() {
        assertEquals(listOf(1, 2000, 10, 100, 1000, 5, 50, 500, 2, 20, 200, 1500), rankGridCandidates(1..2000))
        assertEquals(listOf(1000, 2000, 1500), rankGridCandidates(1000..2000))
    }
}
