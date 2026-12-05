package dev.plhome

import org.junit.Assert.*
import org.junit.Test

class LocaleCoreTest {
    @Test fun everyStoredValueResolvesToEnglish() {
        assertEquals(LocaleCore.ENGLISH, LocaleCore.normalize(null))
        assertEquals(LocaleCore.ENGLISH, LocaleCore.normalize(""))
        assertEquals(LocaleCore.ENGLISH, LocaleCore.normalize("system"))
        assertEquals(LocaleCore.ENGLISH, LocaleCore.normalize("fr-FR"))
        assertEquals(LocaleCore.ENGLISH, LocaleCore.normalize("en-US"))
        // Settings written by earlier versions may still hold Portuguese; it now falls back to English.
        assertEquals(LocaleCore.ENGLISH, LocaleCore.normalize("pt-BR"))
        assertEquals(LocaleCore.ENGLISH, LocaleCore.normalize("pt_br"))
    }

    @Test fun tagIsAlwaysEnglish() {
        assertEquals("en", LocaleCore.tag(null))
        assertEquals("en", LocaleCore.tag("pt-BR"))
        assertEquals("en", LocaleCore.tag(LocaleCore.ENGLISH))
    }

    @Test fun onlyEnglishIsOfferedAndSupported() {
        assertEquals(listOf(LocaleCore.ENGLISH), LocaleCore.offered)
        assertTrue(LocaleCore.supported("en"))
        assertTrue(LocaleCore.supported("en-GB"))
        assertFalse(LocaleCore.supported("pt"))
        assertFalse(LocaleCore.supported("pt-BR"))
        assertFalse(LocaleCore.supported("fr"))
        assertFalse(LocaleCore.supported(null))
    }

    @Test fun englishIsTheDefault() {
        assertEquals(LocaleCore.ENGLISH, LocaleCore.DEFAULT)
        assertEquals("en", LocaleCore.locale(LocaleCore.tag(LocaleCore.DEFAULT)).language)
    }
}
