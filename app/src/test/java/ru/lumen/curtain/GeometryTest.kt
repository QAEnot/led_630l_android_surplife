package ru.lumen.curtain

import org.junit.Assert.*
import org.junit.Test

class GeometryTest {
    @Test fun noAssumedAddresses() {
        val p = Profile()
        assertNull(p.mapping)
        assertNull(p.count)
        assertEquals("UNVERIFIED",p.status)
        assertThrows(IllegalArgumentException::class.java) { p.render(IntArray(N)) }
    }
    @Test fun columnOrderAndExtraPositions() {
        val p = Profile.regular(30,23)
        val q = Profile.regular(30,30)
        val row = pattern(Pattern.ROW,11*W).single()
        assertEquals(30,row.count { it!=0 })
        assertEquals(690,row.size)
        val normal = p.render(row)
        val padded = q.render(row)
        assertEquals(1380,normal.size)
        assertEquals(1800,padded.size)
        assertEquals(0x51ff,normal.be(22))
        assertEquals(0x51ff,normal.be(68))
        assertEquals(0,padded.be(68))
        assertEquals(0x51ff,padded.be(82))
        assertEquals(0x51ff,padded.be(1762))
        assertEquals(0,padded.be(1798))
    }
    @Test fun ordersAlwaysUnique() {
        for (i in 0..15) {
            val p = Profile.regular(30,23,i and 1!=0,i and 2!=0,i and 4!=0,i and 8!=0)
            assertEquals((0 until N).toSet(),p.mapping!!.toSet())
        }
        assertEquals(45,Profile.regular(30,23,snake=true).mapping!![1])
        assertEquals(689,Profile.regular(30,23,flipX=true,flipY=true).mapping!![0])
        assertEquals(30,Profile.regular(30,23,rows=true).mapping!![W])
    }
    @Test fun rejectsAliasRangeAndUnmappedLight() {
        assertThrows(IllegalArgumentException::class.java) { Profile(count=800,mapping=List(N){0}) }
        assertThrows(IllegalArgumentException::class.java) { Profile(count=689,mapping=List(N){it}) }
        val p = Profile(count=10,mapping=List(N){if (it==0) 9 else null})
        assertEquals(0x51ff,p.render(pattern(Pattern.DOT,0).single()).be(18))
        assertThrows(IllegalArgumentException::class.java) { p.render(pattern(Pattern.DOT,1).single()) }
        assertThrows(IllegalArgumentException::class.java) { p.mark(1) }
        assertEquals("PARTIAL",p.mark(0).status)
    }
    @Test fun uniqueCodesCoverScreen() {
        val p = Profile.regular(30,23)
        val frames = Probe(690).preview(p)
        assertEquals(11,frames.size)
        assertEquals(N,(0 until N).map { i -> frames.map { it[i] } }.toSet().size)
        assertEquals(23,pattern(Pattern.COLUMN,7).single().count { it != 0 })
    }
    @Test fun rawProbeWorksBeforeMapping() {
        val p = Profile(count=400,mapping=List(N) { null })
        val probe = Probe(400,399)
        val raw = probe.encode().single()
        assertTrue(probe.preview(p).single().all { it==0 })
        assertEquals(800,raw.size)
        assertTrue(raw.take(798).all { it.toInt()==0 })
        assertEquals(0x51ff,raw.be(798))
        val bound = p.assign(42,399)
        assertEquals(0x00ff00,probe.preview(bound).single()[42])
        assertEquals(setOf(42),bound.verified)
        val groups = Probe(400).encode()
        assertEquals(0x01ff,groups.first().be(798))
        assertEquals(0xa1ff,groups[1].be(798))
        assertEquals(0x51ff,groups[1].be(0))
    }
    @Test fun displacedCellsStayUnknown() {
        val p = Profile.regular(30,23).mark(0).assign(1,0)
        assertNull(p.mapping!![0])
        assertEquals(0,p.mapping[1])
        assertEquals(setOf(1),p.verified)
        assertFalse(p.complete)
        assertThrows(IllegalArgumentException::class.java) { p.assign(0,690) }
    }
    @Test fun scalingAndAlpha() {
        val src=intArrayOf(0xffff0000.toInt(),0x800000ff.toInt())
        val fit = raster(src,2,1,ImportOptions(false,false,0x00ff00))
        assertEquals(0x00ff00,fit[0])
        assertEquals(0xff0000,fit[11*W])
        assertEquals(0x007f80,fit[11*W+29])
        val crop = raster(src,2,1,ImportOptions(true,false))
        assertEquals(0xff0000,crop[0])
        assertEquals(0x000080,crop.last())
        val stripes = IntArray(60*46) { if (it%2==0) -1 else 0xff000000.toInt() }
        assertTrue(raster(stripes,60,46,ImportOptions()).all { it==0x808080 })
        assertTrue(raster(stripes,60,46,ImportOptions(smooth=false)).all { it==0 })
    }
    private fun fixture(name: String) = javaClass.getResourceAsStream("/$name.gif")!!.use { it.readBytes() }
    @Test fun transparencyDelaysAndDisposal() {
        val frames = mutableListOf<IntArray>()
        val delays = mutableListOf<Int>()
        Gif(fixture("partial")).decode { pixels,_,_,ms -> frames.add(pixels.clone());delays.add(ms) }
        assertEquals(listOf(70,120,190,300),delays)
        val red=0xffff0000.toInt()
        assertArrayEquals(intArrayOf(red,0,0,0),frames[0])
        assertArrayEquals(intArrayOf(red,0xff00ff00.toInt(),0,0),frames[1])
        assertArrayEquals(intArrayOf(red,0,0xff0000ff.toInt(),0),frames[2])
        assertArrayEquals(intArrayOf(red,0,0,-1),frames[3])
    }
    @Test fun interlaceAndDictionaryGrowth() {
        var count=0
        Gif(fixture("interlaced")).decode { pixels,w,h,_ ->
            count++
            assertEquals(60,w)
            assertEquals(50,h)
            for (y in 0 until h) for (x in 0 until w) {
                val v = (x*x+y*17+x*y)%256
                assertEquals((255 shl 24) or (v shl 16) or ((255-v) shl 8) or (v/2),pixels[y*w+x])
            }
        }
        assertEquals(1,count)
    }
}
