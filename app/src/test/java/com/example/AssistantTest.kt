package com.example

import com.example.voice.matchesWake
import com.example.ui.screens.normalized
import org.junit.Assert.*
import org.junit.Test

class AssistantTest {
    @Test fun extractionMustBeGrounded() {
        assertEquals("کوتاه جواب بده",verifiedExcerpt("لطفاً کوتاه جواب بده","کوتاه جواب بده"))
        assertNull(verifiedExcerpt("سلام","یک ادعای ساختگی"))
        assertNull(verifiedExcerpt("کد ۱۲۳۴۵","کد ۱۲۳۴۵"))
        assertNull(verifiedExcerpt("NONE!","NONE"))
    }
    @Test fun wakeRequiresBoundary() {
        assertTrue(matchesWake("جارویس، سلام", "جارویس"))
        assertTrue(matchesWake("جارویس", "جارویس"))
        assertFalse(matchesWake("جارویسم", "جارویس"))
        assertFalse(matchesWake("سلام جارویس", "جارویس"))
    }
    @Test fun searchUnifiesDigitsAndLetters() {
        assertEquals("کیان 123", normalized(" كيان ۱٢3 "))
    }
}
