package nl.agroqirax.top2000.core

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
}
