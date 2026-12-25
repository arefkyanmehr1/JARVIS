package com.example

import com.example.voice.WakePattern
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class WakePatternTest {
    private fun sample(order:List<Int>,duration:Int=9,volume:Int=2300) =
        WakePattern.features(order.flatMap { freq -> List(duration) {
            ShortArray(320) { i -> (sin(2*PI*i*freq/16000)*volume).toInt().toShort() }
        } })
    @Test fun localTemplateSurvivesChangingTempoAndVolume() {
        val tones=listOf(320,1200,800,2600)
        val samples=listOf(sample(tones), sample(tones,10), sample(tones,8))
        assertTrue(WakePattern.accepts(samples,sample(tones,11,900)))
        assertFalse(WakePattern.accepts(samples,sample(listOf(3100,3600,2450,2200))))
        assertFalse(WakePattern.accepts(samples,sample(tones.reversed())))
        assertFalse(WakePattern.accepts(samples,WakePattern.features(List(20){ShortArray(320)})))
    }
    @Test fun rejectClickAndLongBackgroundNoise() {
        assertTrue(sample(listOf(600),5).isEmpty())
        assertTrue(sample(listOf(600),140).isEmpty())
    }
}
