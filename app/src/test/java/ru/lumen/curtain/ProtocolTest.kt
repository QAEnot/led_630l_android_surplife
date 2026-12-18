package ru.lumen.curtain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

private fun String.bin() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

class ProtocolTest {
    @Test fun hardwareColorVectors() {
        assertEquals(0x01ff,C2.pixel(0xff0000))
        assertEquals(0x51ff,C2.pixel(0x00ff00))
        assertEquals(0xa1ff,C2.pixel(0x0000ff))
        assertEquals(0x001f,C2.pixel(0xffffff))
        assertEquals(0,C2.pixel(0))
    }
    @Test fun referenceCommands() {
        fun packet(p: ByteArray,seq: Int) = C2.packets(p,seq,182).single().hex()
        assertEquals("000180000004050aea818a8b",packet(C2.query,1))
        assertEquals("00018000000d0e0b3b240000000000000032000091",packet(C2.power(false),1))
        assertEquals("00028000000d0e0b3b230000000000000032000090",packet(C2.power(true),2))
        assertEquals("00048000000d0e0b3ba178643200000000000000ea",packet(C2.color(0xff,50),4))
        assertEquals("000180000006070ae002000a5064",packet(C2.effect(10,80,100),1))
        assertEquals("000180000006070ae20901326400",packet(C2.play(50,100),1))
    }
    @Test fun advertChecksAddress() {
        val raw = "80070865f01b143700c20e030105".bin()
        assertEquals(Advert(194,14,3),advert("00005a00",raw,"08:65:F0:1B:14:37"))
        assertNull(advert("00005a00",raw,"00:65:F0:1B:14:37"))
        assertNull(advert("00005a00",raw.copyOf(11),"08:65:F0:1B:14:37"))
    }
    @Test fun referenceState() {
        val p = "ea810100c20323670a50f00000000000010190000001020300".bin()
        assertEquals(LampState(194,3,true,0x67,10,80,400),C2.state(p))
        assertNull(C2.state(p.copyOf(6)))
    }
    @Test fun jmP1164CapturedStateAndAdvertisement() {
        // CoreBluetooth scan, 2026-12-19. Replace the owner's MAC in the advertisement.
        val ad = "800802010203040500c21e060105".bin()
        assertEquals(Advert(194,30,6),advert("00005a02-0000-1000-8000-00805f9b34fb",ad,"02:01:02:03:04:05"))
        val decoder = Notifications()
        // Actual FF02 notifications in two separate connections. Unknown mode stays raw.
        for (prefix in listOf("04c5800000191a15","04c6800000191a15")) {
            val reply=(prefix+"ea810100c20623726e64f00000000000010384000401020300").bin()
            val body=requireNotNull(decoder.feed(reply))
            assertEquals(25,body.size)
            assertEquals(LampState(194,6,true,0x72,110,100,900),C2.state(body))
        }
    }
    @Test fun fragmentsAtBounds() {
        val ordinary = C2.packets(ByteArray(174),255,182).single()
        assertEquals("00ff800000aeaf0a",ordinary.copyOf(8).hex())
        val split = C2.packets(ByteArray(175),0,182)
        assertEquals("4000000000afaf0a",split[0].copyOf(8).hex())
        assertEquals("400080010100",split[1].hex())
        assertEquals(listOf(182,182,182,182,107),C2.packets(ByteArray(807),1,182).map { it.size })
        for (limit in listOf(20,182,255)) for (len in listOf(13,174,175,807,1810)) {
            val p = Random(len).nextBytes(len)
            val decoder = Notifications()
            val out = C2.packets(p,81,limit).mapNotNull { assertTrue(it.size<=limit); decoder.feed(it) }
            assertArrayEquals(p,out.single())
        }
    }
    @Test fun transportAckIsNotApplicationAck() {
        val n = Notifications()
        assertNull(n.feed("08018000000000".bin()))
        assertNull(n.feed("0403800000050615ea".bin()))
        assertArrayEquals("ea03005500".bin(),n.feed("03005500".bin()))
        val parts = C2.packets(ByteArray(800),2,182)
        assertNull(n.feed(parts.first()))
        assertNull(n.feed(parts.last()))
    }
    @Test fun wrappedStateSplitAfterHeader() {
        val n = Notifications()
        val p = "ea810100c20323670a50f00000000000010190000001020300".bin()
        assertNull(n.feed("0401800000191a16".bin()))
        assertArrayEquals(p,n.feed(p))
        assertEquals(2,Step(bytes(0xea,1)).status("ea0102".bin()))
        assertNull(Step(bytes(0xea,3),1).status("ea0300".bin()))
    }
    @Test fun compressionVectorsAndTable() {
        val red = "01ff".repeat(400).bin()
        val blue = "a1ff".repeat(400).bin()
        assertEquals("2f01ff0200ffffff0950ff01ff01ff",compress(red).hex())
        assertEquals("2fa1ff0200ffffff0950ffa1ffa1ff",compress(blue).hex())
        val steps = uploadSteps(listOf(red,blue,red))
        assertEquals("ea010100000960"+"00".repeat(16)+"0003"+"00".repeat(15),steps[0].request.hex())
        assertEquals("ea0200000000000f0000000f000f0000001e000f",steps[1].request.hex())
        assertEquals("ea0300022fa1ff0200ffffff0950ffa1ffa1ff",steps[3].request.hex())
        assertEquals("ea0400",steps.last().request.hex())
        assertThrows(IllegalArgumentException::class.java) { uploadSteps(List(75) { ByteArray(1380) }) }
    }
    @Test fun lz4RoundTrip() {
        // Independent, straightforward LZ4 raw block reader for tests only.
        fun expand(b: ByteArray): ByteArray {
            var i = 0
            val out = mutableListOf<Byte>()
            fun length(n: Int): Int {
                var len=n
                if (len==15) do { val plus=b.u(i++);len+=plus } while (plus==255)
                return len
            }
            while (i<b.size) {
                val token=b.u(i++)
                repeat(length(token shr 4)) { out.add(b[i++]) }
                if (i==b.size) break
                val off=b.u(i++)+b.u(i++)*256
                repeat(length(token and 15)+4) { out.add(out[out.size-off]) }
            }
            return out.toByteArray()
        }
        for (size in listOf(1,12,15,270,800,1380,1800,8192)) {
            val r = Random(size)
            for (p in listOf(r.nextBytes(size),ByteArray(size){r.nextInt(4).toByte()},ByteArray(size)))
                assertArrayEquals(p,expand(compress(p)))
        }
    }

    private val raw = listOf(ByteArray(64))
    @Test fun lostAckRetriesNewSequenceThenDeduplicates() = runBlocking {
        val seqs=mutableListOf<Int>()
        lateinit var t: Transfer
        t = Transfer({182},{ p ->
            seqs += p.u(1)
            if (seqs.size>1) {
                if (p.u(9)==3) {
                    t.receive("ea03000200".bin())
                    t.receive("ea0400".bin())
                    t.receive("ea03000100".bin())
                } else t.receive(bytes(0xea,p.u(9),0))
            }
        },{},30)
        assertTrue(t.upload(raw) { _,_ -> })
        assertFalse(t.upload(raw) { _,_ -> })
        assertEquals(listOf(1,2,3,4,5),seqs)
    }
    @Test fun wrongFrameDoesNotAdvance() {
        val steps=mutableListOf<Int>()
        lateinit var t: Transfer
        t=Transfer({182},{ p ->
            steps.add(p.u(9))
            t.receive(if (p.u(9)==3) "ea03000900".bin() else bytes(0xea,p.u(9),0))
        },{},25)
        assertThrows(IllegalStateException::class.java) { runBlocking { t.upload(raw) { _,_ -> } } }
        assertEquals(listOf(1,2,3,3,3),steps)
    }
    @Test fun memoryRejectionIsTerminal() {
        var count=0
        lateinit var t: Transfer
        t=Transfer({182},{ count++;t.receive("ea0102".bin()) },{},20)
        val ex=assertThrows(IllegalStateException::class.java) { runBlocking { t.upload(raw) { _,_ -> } } }
        assertTrue(ex.message!!.contains("памяти"))
        assertEquals(1,count)
    }
}
