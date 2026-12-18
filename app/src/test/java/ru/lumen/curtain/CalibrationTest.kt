package ru.lumen.curtain

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class CalibrationTest {
    @Test fun physicalAddressingMatchesP01Exactly() {
        for (project in Gallery.all) {
            val calibrated = p01.adapt(project.sprite().frames)
            project.frames.zip(calibrated).forEach { (old,now) ->
                assertArrayEquals(heartProfile.render(old.pixels),p01.map.render(now.pixels))
            }
        }
        assertEquals(373,p01.map.mapping!!.first())
        assertEquals(749,p01.map.mapping!!.last())
    }

    @Test fun allPresetsFitAllFramesAndStayInBounds() {
        for (c in calibrationPresets) for (project in Gallery.all+Gallery.music) {
            val frames = c.adapt(project.sprite().frames)
            assertTrue(c.label,c.map.covers(frames))
            assertTrue(c.label,frames.size*2*c.map.count!!<=BYTE_LIMIT)
            assertTrue(c.label,frames.all { it.pixels.any { rgb -> rgb!=0 } })
            assertEquals(project.frames.sumOf { it.ms },frames.sumOf { it.ms })
        }
    }

    @Test fun physicalShapesAndTransforms() {
        for (n in 0..15) {
            val p=wired(7,11,rows=n and 1>0,flipX=n and 2>0,flipY=n and 4>0,snake=n and 8>0,
                start=9,pitch=13,count=150)
            assertEquals(77,p.mapping!!.toSet().size)
            assertEquals("HYPOTHESIS",p.status)
            assertEquals("VERIFIED",p.copy(verified=(0 until 77).toSet()).status)
            assertEquals(7,pattern(Pattern.ROW,75,7,11).single().count { it!=0 })
            assertEquals(11,pattern(Pattern.COLUMN,15,7,11).single().count { it!=0 })
            assertEquals(300,p.render(pattern(Pattern.DOT,15,7,11).single()).size)
            assertEquals(77,Probe(150,0).preview(p).single().size)
        }
        assertEquals(listOf(0,5,1,4,2,3),wired(2,3,snake=true).mapping)
        assertThrows(IllegalArgumentException::class.java) { wired(5,9,start=3) }
        assertThrows(IllegalArgumentException::class.java) { wired(30,23,pitch=20,count=900) }
        assertThrows(IllegalArgumentException::class.java) { wired(0,19) }
        assertThrows(IllegalArgumentException::class.java) { wired(70,70) }
    }

    @Test fun allFitModesAndAdaptiveFrameLimit() {
        val f=Frame(intArrayOf(1,2),100,2)
        assertArrayEquals(intArrayOf(1,2,0,0),f.resize(2,2,Fit.CONTAIN).pixels)
        assertArrayEquals(intArrayOf(1,2,1,2),f.resize(2,2,Fit.STRETCH).pixels)
        assertArrayEquals(intArrayOf(1,1,2,1,1,2,1,1,2),f.resize(3,3,Fit.COVER).pixels)
        val frames=Calibration("64",wired(64,64)).adapt(List(32) { f })
        assertEquals(12,frames.size)
        assertEquals(3200,frames.sumOf { it.ms })
        assertTrue(frames.all { it.w==64 && it.h==64 })
        assertEquals(1,f.pixels.first())
    }

    @Test fun realAudioDrivesPatterns() {
        fun peak(f: Int) = Spectrum().read(ShortArray(1600) { (30000*sin(it*TAU*f/16000)).toInt().toShort() })
        val low=peak(80)
        val high=peak(4000)
        assertTrue(low[1]>.95 && low[14]<.01)
        assertTrue(high[14]>.95 && high[1]<.01)
        assertTrue(Spectrum().read(ShortArray(1600)).all { it==0.0 })
        for (v in Visual.entries) {
            val l=v.project(List(32) { low })
            val h=v.project(List(32) { high })
            assertTrue(v.title,l.frames.zip(h.frames).any { (x,y) -> !x.pixels.contentEquals(y.pixels) })
            assertTrue(v.title,v.project().frames.map { it.pixels.toList() }.distinct().size>=16)
        }
    }

    @Test fun experimentalMusicCommand() {
        val m=C2.music(false,100,3,100)
        assertEquals(54,m.size)
        assertEquals("e105006403000064",m.take(8).toByteArray().hex())
        assertEquals(1,C2.music(true,10,1,70).u(2))
        assertEquals(6,m.u(29))
        val fragments=C2.packets(m,1,23)
        assertEquals(4,fragments.size)
        assertArrayEquals(m,fragments.mapNotNull(Notifications()::feed).single())
        assertThrows(IllegalArgumentException::class.java) { C2.music(true,20,18,70) }
    }
}
