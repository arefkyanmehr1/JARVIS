package com.example

import com.example.voice.matchesWake
import com.example.ui.screens.normalized
import org.junit.Assert.*
import org.junit.Test

class AssistantTest {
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
