package ru.lumen.curtain

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class LiveTest {
    @Test fun masksUseCalibratedAddressesAndGroupColors() {
        val delta=PaintDelta(p01.map,100)
        val clear=delta.clearCanvas()
        assertEquals(2702,clear.size)
        assertEquals("e20d900000900000",clear.take(8).toByteArray().hex())
        val frame=IntArray(19*17)
        frame[0]=0xff0000
        frame[1]=0xff0000
        frame[19]=0x00ff00
        val (red,green)=delta.changes(frame)
        assertEquals(164,red.size)
        assertEquals("e20c9001ff",red.take(5).toByteArray().hex())
        assertEquals("e20c9051ff",green.take(5).toByteArray().hex())
        assertEquals(32,red.u(5+373/8))
        assertEquals(2,red.u(5+393/8))
        assertEquals(64,green.u(5+374/8))
        assertTrue(delta.changes(frame).isEmpty())
        frame[1]=0
        val erase=delta.changes(frame).single()
        assertEquals("e20c900000",erase.take(5).toByteArray().hex())
        assertEquals(2,erase.u(5+393/8))
    }
    @Test fun neverTruncatesMapsOrPicksUnknownAddresses() {
        assertFalse(wired(40,40).paintable)
        assertFalse(heartProfile.paintable)
        val p=wired(1,1,start=1271,count=1272)
        assertEquals(128,PaintDelta(p,20).changes(intArrayOf(0xff0000)).single().u(163))
        assertTrue(runCatching { PaintDelta(wired(40,40),50) }.isFailure)
        assertTrue(runCatching { PaintDelta(wired(2,2),50).changes(IntArray(5)) }.isFailure)
    }
    @Test fun burstSendsLatestDrawingWithoutFlashOrOldEvents() = runBlocking {
        val feed=LiveFeed(PaintDelta(wired(2,2),100))
        val packets=mutableListOf<ByteArray>()
        feed.offer(IntArray(4))
        withTimeout(2000) {
            feed.run { data ->
                packets+=data
                if (packets.size==1) {
                    repeat(200) { feed.offer(intArrayOf(0xff0000,0,0,0)) }
                    feed.offer(intArrayOf(0,0,0,0x0000ff))
                } else feed.stop()
            }
        }
        assertEquals(listOf(0xe20d,0xe20c),packets.map { it.be(0) })
        assertEquals("e20c90a1ff08",packets.last().take(6).toByteArray().hex())
    }
    @Test fun levelDataContainsOnlySixteenClampedValues() = runBlocking {
        val feed=LiveFeed()
        feed.offer(bands(DoubleArray(16) { it/10.0 }))
        var seen=0
        withTimeout(2000) {
            feed.run {
                assertEquals(18,it.size)
                assertEquals(0xe20a,it.be(0))
                assertEquals(50,it.u(7))
                assertEquals(100,it.u(17))
                seen++
                feed.stop()
            }
        }
        assertEquals(1,seen)
    }
    @Test fun stoppedFeedNeverReplaysOnReconnect()=runBlocking {
        val feed=LiveFeed(PaintDelta(p01.map,20))
        feed.offer(IntArray(19*17))
        feed.stop()
        withTimeout(1000) { feed.run { fail("unexpected write") } }
    }
    @Test fun captionsStayCenteredAndReadable() {
        val frame=pixelText("мир",123,false,19,17,75,false,50)!!.single()
        assertEquals(19,frame.w)
        assertEquals(17,frame.h)
        assertEquals(5*19+1,frame.pixels.indexOfFirst { it!=0 })
        assertTrue(frame.pixels.indices.all { it%19 !in listOf(0,6,12,18) || frame.pixels[it]==0 })
        assertNull(pixelText("МИР",123,false,12,17,100,false,50))
    }
    @Test fun reversingMarqueeReversesAllFrames() {
        val alphabet="АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ"
        fun strip(right:Boolean)=pixelText(alphabet,0xffffff,true,19,17,100,right,100)!!
        val left=strip(false)
        val right=strip(true)
        assertEquals(MAX_FRAMES,left.size)
        assertEquals(56,p01.adapt(left).size)
        left.forEachIndexed { index,f -> assertArrayEquals(f.pixels,right[left.lastIndex-index].pixels) }
        assertTrue(left.any { f -> f.pixels.any { it!=0 } })
    }
    @Test fun importsUseNativeGridInsteadOfDefaultLetterbox() {
        val art=intArrayOf(-65536, -16711936, -16776961)
        val result=raster(art,1,3,ImportOptions(),2,6)
        assertArrayEquals(intArrayOf(0xff0000,0xff0000,0xff0000,0xff0000,0xff00,0xff00,0xff00,0xff00,
            0xff,0xff,0xff,0xff),result)
    }
    @Test fun animationCommandMatchesHomeAssistantAndCapturedP01() {
        assertEquals("e20901321400",C2.play(50,20).hex())
        assertEquals("e20901641400",C2.play(100,20).hex())
    }
    @Test fun packageLimitsCommandsToOneLightAndUsesProfile() {
        val yaml=homePackage("light.led_3",p01.copy(speed=77,brightness=34))
        val lines=yaml.lines().map { it.trim() }
        assertEquals(6,lines.count {it=="entity_id: light.led_3"})
        assertEquals(3,lines.count {it=="brightness: 34"})
        assertEquals(2,lines.count {it=="speed: 77"})
        assertEquals(1,lines.count {it=="speed: 100"})
        assertEquals(1,lines.count {it=="mode: 2"})
        assertFalse("upload" in yaml)
        listOf("light.","light.a\n#","switch.curtain","light.lamp,light.other","light.{{id}}").forEach {
            assertTrue(runCatching { homePackage(it,p01) }.isFailure)
        }
    }
}
