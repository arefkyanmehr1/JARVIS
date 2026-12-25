package com.example.voice

import kotlin.math.*

/** 20 ms, 16 kHz mono frames. Only the short spectral template is persisted. */
internal object WakePattern {
    const val N = 320
    private const val BANDS = 20
    private val window = DoubleArray(N) { 0.54 - 0.46 * cos(2*PI*it/(N-1)) }
    private val bins = (2..78).map { 2*cos(2*PI*it/N) }
    private val band = IntArray(bins.size) { ((ln(1+(it+2)*50.0/700)/ln(1+4000.0/700))*BANDS).toInt().coerceIn(0,BANDS-1) }
    private val dct = Array(12) { k -> DoubleArray(BANDS) { cos(PI*(k+1)*(it+.5)/BANDS) } }

    fun rms(frame:ShortArray) = sqrt(frame.sumOf { it.toDouble()*it }/N)
    private fun vector(frame:ShortArray):FloatArray {
        val x=DoubleArray(N) { i -> (frame[i] - if(i==0) 0.0 else .95*frame[i-1])*window[i] }
        val power=DoubleArray(BANDS)
        for(b in bins.indices) {
            val coeff=bins[b]
            var a=0.0
            var prev=0.0
            for(v in x) {
                val now=v+coeff*a-prev
                prev=a
                a=now
            }
            power[band[b]]+=max(0.0,a*a+prev*prev-coeff*a*prev)
        }
        val floor=power.sum()*1e-6+1
        val logs=DoubleArray(BANDS) { ln(power[it]+floor) }
        val out=FloatArray(dct.size) { k -> logs.indices.sumOf { logs[it]*dct[k][it] }.toFloat() }
        val norm=sqrt(out.sumOf { it.toDouble()*it }).coerceAtLeast(1.0)
        return FloatArray(out.size) { (out[it]/norm).toFloat() }
    }

    fun features(frames:List<ShortArray>):Array<FloatArray> {
        val levels=frames.map(::rms)
        val gate=max(55.0,(levels.maxOrNull() ?: 0.0)*.055)
        val start=levels.indexOfFirst { it>gate }
        val end=levels.indexOfLast { it>gate }
        if(start<0 || end-start<10 || end-start>120) return emptyArray()
        return Array(end-start+1) { vector(frames[it+start]) }
    }

    // Dynamic time warping with a width limit and penalty for repeated frames.
    fun distance(a:Array<FloatArray>,b:Array<FloatArray>):Double {
        val n=a.size
        val m=b.size
        if(n<11 || m<11 || max(n,m)>min(n,m)*1.8) return 1.0
        var last=DoubleArray(m+1){1e6}
        last[0]=0.0
        for(i in 1..n) {
            val row=DoubleArray(m+1){1e6}
            for(j in 1..m) {
                if(abs(i.toDouble()/n-j.toDouble()/m)>.27) continue
                var dot=0.0
                for(k in a[i-1].indices) dot+=a[i-1][k]*b[j-1][k]
                row[j]=(1-dot.coerceIn(-1.0,1.0))+minOf(last[j-1],last[j]+.06,row[j-1]+.06)
            }
            last=row
        }
        return last[m]/max(n,m)
    }

    fun accepts(samples:List<Array<FloatArray>>, candidate:Array<FloatArray>):Boolean {
        if(samples.size!=3 || candidate.isEmpty()) return false
        val baseline=samples.indices.map { distance(samples[it],samples[(it+1)%3]) }.sorted()[1]
        val scores=samples.map { distance(it,candidate) }.sorted()
        return scores[0] <= (baseline*1.4+.035).coerceIn(.12,.31) && scores[1] <= (baseline*1.6+.045).coerceIn(.16,.36)
    }
}
