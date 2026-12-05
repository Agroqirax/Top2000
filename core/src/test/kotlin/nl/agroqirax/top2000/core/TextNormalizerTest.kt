package nl.agroqirax.top2000.core

import nl.agroqirax.top2000.core.text.TextNormalizer.artistParts
import nl.agroqirax.top2000.core.text.TextNormalizer.nameKey
import kotlin.test.Test
import kotlin.test.assertEquals

class TextNormalizerTest {
    @Test
    fun `common spelling variants are equal`() {
        assertEquals(nameKey("Simon & Garfunkel", "The Boxer"), nameKey("Simon and Garfunkel", "Boxer"))
        assertEquals(nameKey("Eagles", "Hotel California"), nameKey("The Eagles", "Hotel California - 2013 Remaster"))
        assertEquals(nameKey("Beyoncé", "Halo"), nameKey("Beyonce", "Halo"))
        assertEquals(nameKey("Queen", "Bohemian Rhapsody"), nameKey("Queen", "Bohemian Rhapsody (Remastered 2011)"))
        assertEquals(nameKey("Coldplay", "Clocks"), nameKey("Coldplay", "Clocks (Albumversie)"))
    }

    @Test
    fun `credits split into artists`() {
        assertEquals(listOf("queen", "david bowie"), artistParts("Queen & David Bowie"))
        assertEquals(listOf("ed sheeran", "andrea bocelli"), artistParts("Ed Sheeran feat. Andrea Bocelli"))
        assertEquals(listOf("ac dc"), artistParts("AC/DC"))
        assertEquals(listOf("simon and garfunkel"), artistParts("Simon and Garfunkel"))
        assertEquals(listOf("andre hazes", "gerard joling"), artistParts("André Hazes met Gerard Joling"))
        assertEquals(listOf("davina michelle", "snelle"), artistParts("Davina Michelle x Snelle"))
    }
}
