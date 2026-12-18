package ru.lumen.curtain

import kotlin.math.*

// Sixteen logarithmically spaced bands. At 16 kHz a 100 ms block contains
// exactly 1600 samples. The Hann window reduces leakage around band edges.
class Spectrum {
    private val bins = intArrayOf(6,8,11,15,20,27,36,49,66,89,120,162,219,296,400,540,730)
    private val window = DoubleArray(1600) { .5-.5*cos(TAU*it/1599) }
    private val smoothed = DoubleArray(16)
    private var peak = .02

    fun read(pcm: ShortArray): DoubleArray {
        require(pcm.size==1600)
        val levels = DoubleArray(16)
        // Goertzel at three frequencies per band, for short, fixed blocks.
        for (b in levels.indices) for (sample in 0..2) {
            val bin = bins[b]+(bins[b+1]-bins[b])*sample/3
            val coeff = 2*cos(TAU*bin/pcm.size)
            var q1 = 0.0
            var q2 = 0.0
            for (i in pcm.indices) {
                val v = window[i]*pcm[i]/32768.0+coeff*q1-q2
                q2=q1
                q1=v
            }
            val energy = sqrt(max(0.0,q1*q1+q2*q2-coeff*q1*q2))*4/pcm.size
            levels[b]=max(levels[b],energy)
        }
        peak = maxOf(.005,peak*.94,levels.max())
        return DoubleArray(16) {
            val level = sqrt((levels[it]/peak).coerceIn(0.0,1.0))
            smoothed[it]=max(level,smoothed[it]*.72)
            smoothed[it]
        }
    }
}

private val hues = intArrayOf(0xff174b,0xff920a,0xffea32,0x12f773,0x08dfff,0x514bff,0xd631ff,0xff174b)
private fun neon(hue: Double,light: Double=1.0): Int {
    val p = (hue-floor(hue))*7
    val i = p.toInt().coerceIn(0,6)
    return mixColor(0,mixColor(hues[i],hues[i+1],p-i),light)
}

enum class Visual(val title: String) {
    ANALYZER("Анализатор"), PLASMA("Плазма"), SCOPE("Осциллограф"), TUNNEL("Гипертоннель"),
    BLOOM("Калейдоскоп"), ORBITS("Орбиты"), WATERFALL("Сонограмма"), STARS("Звёздный полёт");

    fun render(i: Int,history: List<DoubleArray>): Frame {
        val t = TAU*i/history.size
        val s = history[i]
        val bass=(s[0]+s[1]+s[2]+s[3])*.25
        val high=(s[11]+s[12]+s[13]+s[14]+s[15])*.2
        val power=s.average()
        val canvas=Scene()
        with(canvas) {
            when (this@Visual) {
                ANALYZER -> {
                    for (x in 0..15) {
                        val h=(s[x]*15).roundToInt()
                        for (y in 0 until h) this[x+1,16-y] = when {
                            y>11 -> 0xff2342
                            y>8 -> 0xffbf22
                            else -> neon(.42-y*.012,.6+.04*y)
                        }
                        this[x+1,15-h]=0xedfcff
                    }
                }
                SCOPE -> {
                    for (x in 0..18 step 3) for (y in 0..16 step 4) this[x,y]=0x16387b
                    for (trail in 3 downTo 0) {
                        val k=(i-trail+history.size)%history.size
                        val a=TAU*k/history.size
                        fun y(x: Int): Int {
                            val e = history[k][x*15/18]
                            return 8+((1+6*e)*sin(a*2+x*.72)+e*cos(x*2-a)).roundToInt()
                        }
                        for (x in 1..18) line(x-1,y(x-1),x,y(x),neon(.42+.15*trail,1.0-trail*.25))
                    }
                }
                ORBITS -> {
                    for (arm in 0..2) for (j in 48 downTo 0) {
                        val a = t+arm*TAU/3-j*.04
                        val b = arm*TAU/3
                        val u = (5+4*bass)*cos(a*2)
                        val v = (2+4*high)*sin(a*2)
                        val x = 9+(u*cos(b)-v*sin(b)).roundToInt()
                        val y = 8+(u*sin(b)+v*cos(b)).roundToInt()
                        this[x,y]=neon(arm/3.0+t/TAU,1-j/60.0)
                        if (j==0) star(x,y,neon(arm/3.0+t/TAU))
                    }
                    disk(9,8,.95+2*bass,0xffcc66)
                }
                STARS -> {
                    for (k in 0..39) {
                        val a = k*2.39996+.25*sin(t)
                        val r = ((i+k*7)%history.size)/history.size.toDouble()
                        val d = r*r*(11+s[k%16]*4)
                        val x = 9+(d*cos(a)).roundToInt()
                        val y = 8+(d*sin(a)).roundToInt()
                        val c = neon(.45+.28*s[k%16]+.09*sin(t),.1+.9*r)
                        line(9+(.77*d*cos(a)).roundToInt(),8+(.77*d*sin(a)).roundToInt(),x,y,c)
                        if (r>.73) this[x,y]=0xd5f8ff
                    }
                }
                WATERFALL -> fill { x,y ->
                    val level = history[(i-y+history.size)%history.size][x*15/18]
                    neon(.72-.68*level,level.pow(1.35)*(1-y*.023))
                }
                else -> fill { x,y ->
                    val u=x-9.0
                    val v=y-8.0
                    val r=hypot(u,v)
                    val a=atan2(v,u)
                    when (this@Visual) {
                        PLASMA -> {
                            val q = sin(u*.55+t*2)+cos(v*.58-t)+sin(.6*r-t*2+power*3)+
                                cos(.33*(u+v)+t+high*3)
                            neon(.49+.17*q+.12*sin(t),(.32+power)*(.62+.38*cos(q*2)))
                        }
                        TUNNEL -> {
                            val p = 2.8*ln(1+r)-t*3+bass
                            val light = (.5+.5*cos(p*2)).pow(3)+.45*(.5+.5*cos(a*8+t)).pow(5)
                            if (r<1) 0 else neon(.1*p+.45+high*.18,light*(.4+power))
                        }
                        BLOOM -> {
                            val petals=cos(6*a+t*2)
                            val edge=4.5+petals*(1+2*high)+1.5*sin(t*3)+bass
                            val energy=exp(-abs(r-edge)*1.5)+.6*exp(-abs(r-edge*.5)*2)
                            neon(.57+.05*r+.24*petals+t/TAU,energy*(.65+power))
                        }
                        else -> 0
                    }
                }
            }
        }
        return Frame(canvas.pixels,100)
    }

    fun project(history: List<DoubleArray> = demo): Project =
        Project(title,history.indices.map { render(it,history) })

    companion object {
        val demo = List(32) { i ->
            val t=TAU*i/32
            DoubleArray(16) { b ->
                (.08+.41*(1+cos(3*t-.58*b))*(.55+.45*cos(t+b))+
                    .38*(.5+.5*cos(4*t+b*.38)).pow(4)).coerceAtMost(1.0)
            }
        }
    }
}
