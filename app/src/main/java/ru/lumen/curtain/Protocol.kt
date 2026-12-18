package ru.lumen.curtain

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.round

// MagicHome2 / C2, adapted from NathanBland/ha-surplife-ble. See assets/LICENSE and NOTICE.md.
fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
fun ByteArray.u(i: Int) = this[i].toInt() and 255
fun ByteArray.be(i: Int) = u(i) * 256 + u(i + 1)
fun ByteArray.hex() = buildString(size * 2) {
    val digits = "0123456789abcdef"
    for (b in this@hex) {
        append(digits[b.toInt() shr 4 and 15])
        append(digits[b.toInt() and 15])
    }
}
fun Int.codeHex() = "%04X".format(this)
data class Advert(val product: Int, val firmware: Int, val led: Int)
fun advert(uuid: String, data: ByteArray, address: String): Advert? {
    if (!uuid.lowercase().startsWith("00005a") || data.size < 12 ||
        !data.copyOfRange(2, 8).hex().equals(address.replace(":", ""), true)) return null
    return Advert(data.be(8), data.u(10), data.u(11))
}

data class LampState(val product: Int, val led: Int, val on: Boolean?, val mode: Int,
                     val param: Int, val speed: Int, val countHint: Int?) {
    val description: String get() = when (mode) {
        0x62 -> "Возможный музыкальный режим · №$param"
        0x66 -> "Один цвет"
        0x67 -> "Эффект $param · скорость $speed"
        0x74 -> "Анимация $param · скорость $speed"
        else -> "Режим 0x${mode.toString(16)}"
    }
}

object C2 {
    fun state(p: ByteArray): LampState? {
        if (p.size < 10 || p.be(0) != 0xea81) return null
        return LampState(p.be(3), p.u(5), when (p.u(6)) {
            0x23 -> true
            0x24 -> false
            else -> null
        }, p.u(7), p.u(8), p.u(9), if (p.size >= 19) p.be(17) else null)
    }
    val query = bytes(0xea, 0x81, 0x8a, 0x8b)
    private fun checked(vararg v: Int) = bytes(*v) + v.sum().toByte()
    fun power(on: Boolean) = checked(0x3b, if (on) 0x23 else 0x24, 0,0,0,0,0,0,0,0x32,0,0)

    // Same conversion and ties-to-even rounding as colorsys + round in the reference.
    private fun hsv(rgb: Int): Triple<Int,Int,Int> {
        val r = (rgb shr 16 and 255) / 255.0
        val g = (rgb shr 8 and 255) / 255.0
        val b = (rgb and 255) / 255.0
        val v = maxOf(r,g,b)
        val d = v - minOf(r,g,b)
        if (d == 0.0) return Triple(0,0,round(v * 100).toInt())
        val rc = (v-r)/d
        val gc = (v-g)/d
        val bc = (v-b)/d
        val h = when (v) {
            r -> bc-gc
            g -> 2+rc-bc
            else -> 4+gc-rc
        } / 6
        return Triple(round((if (h < 0) h+1 else h)*360).toInt() % 360,
            round(d/v*100).toInt(), round(v*100).toInt())
    }
    fun color(rgb: Int, brightness: Int): ByteArray {
        require(brightness in 0..100)
        val (h,s) = hsv(rgb)
        val hs = h * 128 + s
        return checked(0x3b,0xa1,hs shr 8,hs and 255,brightness,0,0,0,0,0,0,0)
    }
    fun pixel(rgb: Int): Int {
        val (h,s,v) = hsv(rgb)
        return (h / 3 shl 9) or (s * 15 / 100 shl 5) or (v * 31 / 100)
    }
    fun effect(id: Int, speed: Int, brightness: Int): ByteArray {
        require(id in 1..17 && speed in 0..100 && brightness in 0..100)
        return bytes(0xe0,2,0,id,speed,brightness)
    }
    // Experimental E1 05 layout described by marcelrv for a C2 curtain. See README.
    fun music(on: Boolean,brightness: Int,effect: Int,sensitivity: Int): ByteArray {
        require(brightness in 1..100 && effect in 0..17 && sensitivity in 1..100)
        val data = ByteArray(54)
        bytes(0xe1,5,if (on) 1 else 0,brightness,effect,0,0,sensitivity).copyInto(data)
        data[25]=0xa1.toByte()
        data[29]=6
        intArrayOf(0,150,120,90,60,30).forEachIndexed { i,hue ->
            bytes(0xa1,hue,100,100).copyInto(data,30+4*i)
        }
        return data
    }
    fun play(speed: Int, brightness: Int, hold: Boolean = false): ByteArray {
        require(speed in 0..100 && brightness in 0..100)
        return bytes(0xe2,9,if (hold) 2 else 1,speed,brightness,0)
    }
    fun packets(p: ByteArray, seq: Int, limit: Int): List<ByteArray> = buildList {
        require(limit in 9..255 && seq in 0..255 && p.size in 1..65535)
        val n = minOf(limit-8, p.size)
        val segmented = n < p.size
        val family = if (p.u(0) == 0x3b) 11 else 10
        add(bytes(if (segmented) 64 else 0,seq,if (segmented) 0 else 128,0,
            p.size shr 8,p.size,n+1,family) + p.copyOfRange(0,n))
        var offset = n
        var index = 1
        while (offset < p.size) {
            val end = minOf(offset + limit-5, p.size)
            val marker = index++ or if (end == p.size) 0x8000 else 0
            add(bytes(64,seq,marker shr 8,marker,end-offset) + p.copyOfRange(offset,end))
            offset = end
        }
    }
}

// One instance per connection. Keep the raw notification in the log even on decode failure.
class Notifications {
    private var seq = -1
    private var next = 0
    private var size = 0
    private var partial = byteArrayOf()
    private var split = byteArrayOf()
    fun feed(b: ByteArray): ByteArray? {
        if (b.isEmpty()) return null
        if (split.isEmpty() && (b.u(0) == 0xea || b.u(0) == 0x7b)) {
            split = byteArrayOf()
            return b
        }
        if (b.size >= 5 && b.u(0) and 0xc0 == 0x40) {
            val marker = b.be(2)
            if (marker == 0 && b.size >= 8) {
                size = b.be(4)
                seq = if (size in 1..4096 && b.u(6) == b.size-7) b.u(1) else -1
                partial = b.copyOfRange(8,b.size)
                next = 1
                return null
            }
            if (seq != b.u(1) || marker and 32767 != next || b.u(4) != b.size-5 ||
                partial.size + b.size-5 > size) {
                seq = -1
                return null
            }
            partial += b.copyOfRange(5,b.size)
            next++
            if (marker and 32768 == 0) return null
            seq = -1
            return partial.takeIf { it.size == size }
        }
        val start = b.size >= 7 && b.be(2) == 0x8000
        if (start && b.u(0) and 12 == 8) return null
        if (!start && split.isEmpty()) return null
        val frame = if (start) b else split + b
        val total = 7 + frame.u(6)
        split = if (frame.size < total) frame else byteArrayOf()
        if (frame.size != total || total < 8 || frame.be(4) - (total-8) !in listOf(-2,0,2)) return null
        return frame.copyOfRange(8,total)
    }
}

// Raw LZ4, with five final literals and a 12-byte match start margin.
fun compress(data: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    val seen = HashMap<Int,Int>()
    var anchor = 0
    fun extra(len: Int) {
        if (len < 0) return
        repeat(len / 255) { out.write(255) }
        out.write(len % 255)
    }
    fun emit(pos: Int, length: Int = 0, back: Int = 0) {
        val literals = pos-anchor
        out.write(minOf(literals,15)*16 + (length-4).coerceIn(0,15))
        extra(literals-15)
        out.write(data,anchor,literals)
        if (length > 0) {
            out.write(back)
            out.write(back shr 8)
            extra(length-19)
        }
    }
    var i = 0
    while (i <= data.size-12) {
        val key = (data.be(i) shl 16) or data.be(i+2)
        val prev = seen.put(key,i)
        if (prev == null || i-prev > 65535) { i++; continue }
        var n = 4
        while (i+n < data.size-5 && data[i+n] == data[prev+n]) n++
        emit(i,n,i-prev)
        i += n
        anchor = i
    }
    emit(data.size)
    return out.toByteArray()
}

const val BYTE_LIMIT = 102400
data class Step(val request: ByteArray, val frame: Int? = null) {
    val code = request.u(1)
    val name = "EA0$code" + (frame?.let { " · кадр $it" } ?: "")
    fun status(reply: ByteArray): Int? {
        if (reply.size != (if (frame == null) 3 else 5) || reply.be(0) != 0xea00+code) return null
        if (frame != null && reply.be(2) != frame) return null
        return reply.u(reply.lastIndex)
    }
}
fun uploadSteps(raw: List<ByteArray>): List<Step> {
    require(raw.isNotEmpty() && raw.size <= 128 && raw.first().isNotEmpty())
    require(raw.all { it.size == raw.first().size } && raw.size.toLong()*raw.first().size <= BYTE_LIMIT) {
        "Превышен лимит приложения $BYTE_LIMIT байт. Уменьшите число кадров."
    }
    val header = ByteBuffer.allocate(40).put(bytes(0xea,1,1)).putInt(raw.first().size * raw.size)
    header.putShort(23,raw.size.toShort())
    val table = ByteBuffer.allocate(2+raw.size*6).put(bytes(0xea,2))
    var offset = 0
    val content = raw.mapIndexed { i, frame ->
        val block = compress(frame)
        require(block.size < 65532)
        table.putInt(offset).putShort(block.size.toShort())
        offset += block.size
        Step(bytes(0xea,3,(i+1) shr 8,i+1) + block,i+1)
    }
    return listOf(Step(header.array()),Step(table.array())) + content + Step(bytes(0xea,4,0))
}
