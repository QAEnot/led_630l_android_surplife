package ru.lumen.curtain

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

// Experimental C2 painting mode documented by marcelrv. The observed mask is
// 159 bytes, unlike the variable-length address table used by flash uploads.
internal const val MASK_BYTES=159
internal val Profile.paintable get()=complete && (count ?: 0) in 1..MASK_BYTES*8

internal class PaintDelta(private val profile:Profile,private val brightness:Int) {
    private val map=requireNotNull(profile.mapping)
    private var previous=IntArray(profile.size)
    init { require(profile.paintable && brightness in 1..100) }

    fun clearCanvas():ByteArray {
        previous.fill(0)
        return bytes(0xe2,0x0d)+ByteArray(3*requireNotNull(profile.count)) { if (it%3==0) 0x90.toByte() else 0 }
    }

    // One colour per command, group all changed LEDs. Compute differences
    // against the last dispatched snapshot, never an intermediate pointer event.
    fun changes(pixels:Pixels):List<ByteArray> {
        require(pixels.size==map.size)
        val next=IntArray(map.size)
        val masks=linkedMapOf<Int,ByteArray>()
        for(i in pixels.indices) {
            val value=C2.pixel(pixels[i])
            val level=if (value and 31==0) 0 else maxOf(1,((value and 31)*brightness/100.0).roundToInt())
            val color=if (level==0) 0 else (value and 0xffe0) or level
            next[i]=color
            if (previous[i]==color) continue
            val mask=masks.getOrPut(color) { ByteArray(MASK_BYTES) }
            val address=requireNotNull(map[i])
            val byte=address/8
            mask[byte]=(mask.u(byte) or (1 shl (address%8))).toByte()
        }
        require(masks.size<=32) { "Для прямого рисования выберите рисунок до 32 цветов." }
        previous=next
        return masks.map { (color,mask) -> bytes(0xe2,0x0c,0x90,color shr 8,color)+mask }
    }
}

internal fun bands(levels:DoubleArray):IntArray {
    require(levels.size==16)
    return IntArray(16) { (levels[it].coerceIn(0.0,1.0)*100).roundToInt() }
}

internal class LiveFeed(val paint:PaintDelta?=null) {
    private val latest=Channel<IntArray>(Channel.CONFLATED)
    val finished=CompletableDeferred<Unit>()
    @Volatile private var closed=false
    fun offer(values:IntArray) { latest.trySend(values) }
    fun stop() { closed=true;latest.cancel() }

    suspend fun run(send:suspend (ByteArray)->Unit) {
        var first=true
        while(!closed) {
            val frame=latest.receiveCatching().getOrNull() ?: return
            val packets=if (paint!=null) {
                val reset=if(first) listOf(paint.clearCanvas()) else emptyList()
                reset+paint.changes(frame)
            } else {
                require(frame.size==16 && frame.all { it in 0..100 })
                listOf(bytes(0xe2,0x0a,*frame))
            }
            first=false
            for (p in packets) {
                if (closed) return
                send(p)
            }
            delay(if (paint==null) 95L else 70L)
        }
    }
}
