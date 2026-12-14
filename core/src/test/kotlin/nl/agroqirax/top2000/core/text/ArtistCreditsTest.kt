package nl.agroqirax.top2000.core.text

import kotlin.test.Test
import kotlin.test.assertEquals

class ArtistCreditsTest {
    /** Real credits from the list (spellings as NPO has them). */
    private val credits = ArtistCredits(
        listOf(
            "Sia", "David Guetta & Sia", "Suzan & Freek", "Suzan & Freek & Snelle", "Snelle",
            "Suzan & Freek & Claude", "Simon & Garfunkel", "Earth, Wind & Fire", "Earth & Fire",
            "Earth Wind & Fire ft. The Emotions", "Earth, Wind & Fire & The Emotions", "Tina Turner",
            "Ike & Tina Turner", "Dave", "Gordon", "Sam & Dave", "Peter & Gordon", "Cher", "Sonny & Cher",
            "Herman Brood", "Herman Brood & His Wild Romance", "Tom Petty", "Tom Petty & The Heartbreakers",
            "Cliff Richard", "The Shadows", "Cliff Richard & The Shadows", "Mumford & Sons", "Bruno Mars",
            "Silk Sonic (Bruno Mars & Anderson .Paak)", "Smokey Robinson (& The Miracles)",
            "Daft Punk ft. Pharrell & Nile Rodgers", "Daft Punk", "Coldplay", "Coldplay x BTS",
            "Coldplay, Little Simz, Burna Boy, Elyanna, TINI", "Swedish House Mafia ft.The Weeknd",
            "The Weeknd", "Bill Withers", "Bill Withers & Grover Washington, Jr.", "Acda en De Munnik",
            "Macklemore & Ryan Lewis ft. Ray Dalton", "Macklemore ft. Ryan Lewis", "AC/DC",
            "Crosby, Stills, Nash & Young", "Crosby, Stills & Nash", "Of Monsters And Men",
        ),
    )

    private fun names(credit: String) = credits.split(credit).map { it.name }

    @Test fun `splits when a part is an artist of its own`() {
        assertEquals(listOf("David Guetta", "Sia"), names("David Guetta & Sia"))
        assertEquals(listOf("Earth, Wind & Fire", "The Emotions"), names("Earth, Wind & Fire & The Emotions"))
        assertEquals(listOf("Cliff Richard", "The Shadows"), names("Cliff Richard & The Shadows"))
    }

    @Test fun `keeps duos and bands whole`() {
        for (credit in listOf(
            "Suzan & Freek", "Simon & Garfunkel", "Earth, Wind & Fire", "Earth & Fire", "Mumford & Sons",
            "Acda en De Munnik", "AC/DC", "Crosby, Stills, Nash & Young", "Of Monsters And Men",
        )) assertEquals(listOf(credit), names(credit))
    }

    @Test fun `keeps known groups together`() {
        assertEquals(listOf("Suzan & Freek", "Snelle"), names("Suzan & Freek & Snelle"))
        assertEquals(listOf("Suzan & Freek", "Claude"), names("Suzan & Freek & Claude"))
        assertEquals(listOf("Macklemore", "Ryan Lewis", "Ray Dalton"), names("Macklemore & Ryan Lewis ft. Ray Dalton"))
    }

    @Test fun `first names and backing bands keep the credit whole`() {
        for (credit in listOf("Ike & Tina Turner", "Sam & Dave", "Peter & Gordon", "Sonny & Cher", "Herman Brood & His Wild Romance",
            "Tom Petty & The Heartbreakers",
        ))
            assertEquals(listOf(credit), names(credit))
    }

    @Test fun `guests always split`() {
        assertEquals(listOf("Daft Punk", "Pharrell", "Nile Rodgers"), names("Daft Punk ft. Pharrell & Nile Rodgers"))
        assertEquals(listOf("Coldplay", "BTS"), names("Coldplay x BTS"))
        assertEquals(listOf("Swedish House Mafia", "The Weeknd"), names("Swedish House Mafia ft.The Weeknd"))
        assertEquals(listOf("Silk Sonic", "Bruno Mars", "Anderson .Paak"), names("Silk Sonic (Bruno Mars & Anderson .Paak)"))
    }

    @Test fun `lists and suffixes`() {
        assertEquals(listOf("Coldplay", "Little Simz", "Burna Boy", "Elyanna", "TINI"), names("Coldplay, Little Simz, Burna Boy, Elyanna, TINI"))
        assertEquals(listOf("Bill Withers", "Grover Washington, Jr."), names("Bill Withers & Grover Washington, Jr."))
        assertEquals(listOf("Smokey Robinson (& The Miracles)"), names("Smokey Robinson (& The Miracles)"))
    }

    @Test fun `positions point into the credit`() {
        val credit = "Silk Sonic (Bruno Mars & Anderson .Paak)"
        for (part in credits.split(credit)) assertEquals(part.name, credit.substring(part.start, part.end))
    }

    @Test fun `a single artist is the whole credit`() {
        assertEquals(listOf(CreditArtist("Sia", 0, 3)), credits.split("Sia"))
        assertEquals(setOf("david guetta", "sia"), credits.keys("David Guetta & Sia"))
    }
}
