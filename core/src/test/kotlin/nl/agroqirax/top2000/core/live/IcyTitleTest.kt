package nl.agroqirax.top2000.core.live

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IcyTitleTest {
    @Test
    fun matchesLoosely() {
        assertTrue(IcyTitle.matches("Queen - Bohemian Rhapsody", "Bohemian Rhapsody"))
        assertTrue(IcyTitle.matches("ANDRE HAZES - ZIJ GELOOFT IN MIJ", "Zij Gelooft In Mij (2004)"))
        assertTrue(IcyTitle.matches("U2 - One", "One"))
        assertFalse(IcyTitle.matches("Metallica - Nothing Else Matters", "One"))
        assertFalse(IcyTitle.matches("Eagles - Hotel California", "Bohemian Rhapsody"))
        assertFalse(IcyTitle.matches("NPO Radio 2", ""))
    }
}
