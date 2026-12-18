package ru.lumen.curtain

import java.io.ByteArrayOutputStream

/** Stream composited GIF87a/89a frames to a consumer, retaining at most two logical screens. */
class Gif(private val data: ByteArray) {
    private var p = 0
    private fun read(): Int {
        require(p < data.size) { "Оборванный GIF" }
        return data.u(p++)
    }
    private fun word() = read() or (read() shl 8)
    private fun palette(flags: Int) = if (flags and 128 == 0) null else
        IntArray(2 shl (flags and 7)) { (255 shl 24) or (read() shl 16) or (read() shl 8) or read() }
    private fun blocks(): ByteArray {
        val out = ByteArrayOutputStream()
        while (true) {
            val len = read()
            if (len == 0) return out.toByteArray()
            require(p+len <= data.size)
            out.write(data,p,len)
            p += len
        }
    }
    fun decode(consumer: (IntArray,Int,Int,Int) -> Unit) {
        require(data.size >= 13 && data.decodeToString(0,6) in setOf("GIF87a","GIF89a")) { "Неизвестный GIF" }
        p = 6
        val w = word()
        val h = word()
        require(w.toLong()*h in 1..2097152) { "GIF больше 2 Мп" }
        val flags = read()
        val background = read()
        read()
        val global = palette(flags)
        val bg = global?.getOrNull(background) ?: 0
        val screen = IntArray(w*h)
        var disposal = 0
        var transparent = -1
        var ms = 100
        var count = 0
        while (true) {
            when (read()) {
                0x3b -> { require(count > 0); return }
                0x21 -> {
                    if (read() == 0xf9) {
                        require(read() == 4)
                        val control = read()
                        disposal = control shr 2 and 7
                        ms = (word()*10).takeIf { it > 0 } ?: 100
                        val index = read()
                        transparent = if (control and 1 == 1) index else -1
                        require(read() == 0)
                    } else blocks()
                }
                0x2c -> {
                    require(++count <= MAX_FRAMES && count.toLong()*screen.size <= 40000000) {
                        "Предел GIF — $MAX_FRAMES кадра и 40 Мп суммарно. Укоротите или уменьшите файл."
                    }
                    val x = word()
                    val y = word()
                    val fw = word()
                    val fh = word()
                    require(fw > 0 && fh > 0 && x+fw <= w && y+fh <= h) { "Кадр GIF вне экрана" }
                    val info = read()
                    val colors = palette(info) ?: global ?: error("В GIF нет палитры")
                    if (count == 1 && transparent < 0) screen.fill(bg)
                    val saved = if (disposal == 3) screen.clone() else null
                    val indices = lzw(read(),blocks(),fw*fh)
                    var src = 0
                    fun row(j: Int) {
                        val base = (j+y)*w+x
                        for (i in 0 until fw) {
                            val idx = indices.u(src++)
                            if (idx != transparent) screen[base+i] = colors[idx]
                        }
                    }
                    if (info and 64 == 0) for (j in 0 until fh) row(j)
                    else for ((first,step) in listOf(0 to 8,4 to 8,2 to 4,1 to 2))
                        for (j in first until fh step step) row(j)
                    consumer(screen,w,h,ms)
                    if (disposal == 2) for (j in y until y+fh)
                        screen.fill(if (transparent < 0) bg else 0,j*w+x,j*w+x+fw)
                    if (saved != null) saved.copyInto(screen)
                    disposal = 0
                    transparent = -1
                    ms = 100
                }
                else -> error("Повреждён заголовок блока GIF")
            }
        }
    }

    private fun lzw(min: Int, input: ByteArray, size: Int): ByteArray {
        require(min in 2..8)
        val clear = 1 shl min
        val parent = IntArray(4096)
        val suffix = ByteArray(4096) { it.toByte() }
        val stack = ByteArray(4097)
        val out = ByteArray(size)
        var used = 0
        var bits = min+1
        var next = clear+2
        var prev = -1
        var first: Byte = 0
        var at = 0
        var buf = 0
        var available = 0
        while (used < size) {
            while (available < bits) {
                require(at < input.size) { "Недостаточно данных GIF" }
                buf = buf or (input.u(at++) shl available)
                available += 8
            }
            val code = buf and ((1 shl bits)-1)
            buf = buf ushr bits
            available -= bits
            if (code == clear) {
                bits = min+1
                next = clear+2
                prev = -1
                continue
            }
            require(code != clear+1 && code <= next && (prev >= 0 || code < clear))
            var k = code
            var n = 0
            if (k == next) { stack[n++] = first; k = prev }
            while (k >= clear+2) {
                stack[n++] = suffix[k]
                k = parent[k]
            }
            first = suffix[k]
            stack[n++] = first
            require(used+n <= size)
            while (n > 0) out[used++] = stack[--n]
            if (prev >= 0 && next < 4096) {
                parent[next] = prev
                suffix[next++] = first
                if (next == 1 shl bits && bits < 12) bits++
            }
            prev = code
        }
        return out
    }
}
