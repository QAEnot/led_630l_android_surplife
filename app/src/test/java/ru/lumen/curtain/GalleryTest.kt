package ru.lumen.curtain

import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest

class GalleryTest {
    @Test fun exactFrameFromTrialP01() {
        val heart = Gallery.pictures.first().frames.single().pixels
        assertEquals(205,heart.count { it!=0 })
        val bytes = heartProfile.render(heart)
        assertEquals("e2a223fe7cfaf6d8ae891884af106b99284715dfb838b260474c917e3c95f3f3",
            MessageDigest.getInstance("SHA-256").digest(bytes).hex())
        assertEquals(208,compress(bytes).size)
        assertEquals("e20901321400",C2.play(50,20).hex())
    }

    @Test fun scenesAreUniqueAndConfinedToHeartArea() {
        assertEquals(16,Gallery.pictures.size)
        assertEquals(16,Gallery.animations.size)
        assertEquals(32,Gallery.all.map { it.name }.toSet().size)
        assertEquals(32,Gallery.all.map { it.frames.first().pixels.toList() }.toSet().size)
        assertTrue(Gallery.pictures.all { it.frames.size==1 })
        for (project in Gallery.all) {
            assertTrue(project.name,heartProfile.covers(project.frames))
            for (f in project.frames) {
                assertTrue(project.name,f.pixels.count { it!=0 }>8)
                for ((i,c) in f.pixels.withIndex()) if (c!=0) {
                    assertTrue(project.name,c in 1..0xffffff && i%W in 3..21 && i/W in 3..19)
                }
            }
        }
    }

    @Test fun animationSurvivesHsv16AndPacketEncoding() {
        for (project in Gallery.animations) {
            val frames = project.frames
            assertTrue(project.name,frames.size in 2..MAX_FRAMES)
            assertEquals(1,frames.map { it.ms }.distinct().size)
            val raw = frames.map { heartProfile.render(it.pixels) }
            assertTrue(project.name,raw.all { it.size==1800 })
            assertTrue(project.name,raw.sumOf { it.size } <= BYTE_LIMIT)
            assertTrue(project.name,raw.map { it.toList() }.distinct().size>=frames.size/2)
            val steps = uploadSteps(raw)
            assertEquals(frames.size+3,steps.size)
            assertEquals(frames.size,steps.first().request.be(23))
            steps.forEachIndexed { index, step ->
                val packets = C2.packets(step.request,index,20)
                assertTrue(packets.all { it.size<=20 })
                val decoder = Notifications()
                assertArrayEquals(step.request,packets.mapNotNull(decoder::feed).single())
            }
        }
    }

    @Test fun hypothesisDoesNotCoverUnknownRowsOrOverwriteOtherProfiles() {
        assertEquals("HYPOTHESIS",heartProfile.status)
        assertFalse(heartProfile.complete)
        assertFalse(heartProfile.covers(listOf(Frame(IntArray(N) { 0xff0000 }))))
        assertFalse(Profile().covers(Gallery.pictures.first().frames))
        assertTrue(Profile.regular(30,23).covers(Gallery.animations.first().frames))
    }
}
