package ru.lumen.curtain

import kotlin.math.*

enum class Fit(val title: String) {
    CONTAIN("Вписать целиком"), STRETCH("Растянуть по размеру"), COVER("Заполнить с обрезкой")
}

data class Calibration(
    val name: String, val map: Profile, val fit: Fit=Fit.CONTAIN,
    val brightness: Int=20, val speed: Int=50, val sensitivity: Int=50, val effect: Int=3
) {
    init {
        require(name.isNotBlank() && name.length<=64) { "Укажите название профиля до 64 символов" }
        require(brightness in 1..100 && speed in 1..100 && sensitivity in 1..100 && effect in 0..17) {
            "Проверьте уровни и номер эффекта"
        }
    }
    val label get() = if (name.endsWith("${map.cols}×${map.lines}")) name else "$name · ${map.dimensions}"
    fun adapt(frames: List<Frame>): List<Frame> {
        val max = minOf(MAX_FRAMES, BYTE_LIMIT / (2*(map.count ?: map.size)))
        val n = minOf(max,frames.size)
        return List(n) { i ->
            val start = i*frames.size/n
            val end = (i+1)*frames.size/n
            val source = frames[start]
            val scaled = source.resize(map.cols,map.lines,fit)
            if (n==frames.size) scaled else scaled.copy(ms=frames.subList(start,end).sumOf { it.ms }.coerceAtMost(655350))
        }
    }
}

// Shape on the wall and the controller buffer may have different dimensions.
fun wired(cols: Int, lines: Int, rows: Boolean=false, flipX: Boolean=false, flipY: Boolean=false,
          snake: Boolean=false, start: Int=0, pitch: Int=if (rows) cols else lines,
          count: Int=cols*lines): Profile {
    require(cols in 1..MAX_PIXELS && lines in 1..MAX_PIXELS && cols*lines<=MAX_PIXELS) {
        "Укажите размер до $MAX_PIXELS ламп"
    }
    val run = if (rows) cols else lines
    val runs = if (rows) lines else cols
    require(pitch in run..MAX_PIXELS) { "Шаг должен быть не меньше $run" }
    require(start in 0 until MAX_PIXELS && count in 1..MAX_PIXELS) { "Проверьте начало и размер буфера" }
    val needed = start+(runs-1)*pitch+run
    require(needed<=count) { "Требуется не менее $needed адресов" }
    val addresses = List(cols*lines) { i ->
        val x = if (flipX) cols-1-i%cols else i%cols
        val y = if (flipY) lines-1-i/cols else i/cols
        val strand = if (rows) y else x
        val lamp = if (rows) x else y
        start+strand*pitch+if (snake && strand%2==1) run-1-lamp else lamp
    }
    return Profile(count=count,mapping=addresses,cols=cols,lines=lines,rows=rows,flipX=flipX,
        flipY=flipY,snake=snake,start=start,pitch=pitch)
}

val p01 = Calibration("Сердце P01",wired(19,17,start=373,pitch=20,count=900))
val calibrationPresets = listOf(p01) + listOf(20 to 20,30 to 21,30 to 23,30 to 30,16 to 16,32 to 16).map { (w,h) ->
    Calibration("Штора $w×$h",wired(w,h))
}

// Use the native 19 × 17 sprite, not the unlit margins of the old 30 × 23 canvas.
fun Project.sprite(): Project = copy(frames=frames.map { f ->
    Frame(IntArray(19*17) { i -> f.pixels[(3+i/19)*W+3+i%19] },f.ms,19)
})

fun Frame.resize(width: Int,height: Int,fit: Fit): Frame {
    if (w==width && h==height) return this
    val sx = width.toDouble()/w
    val sy = height.toDouble()/h
    val scale = if (fit==Fit.COVER) max(sx,sy) else min(sx,sy)
    val dw = if (fit==Fit.STRETCH) width else max(1,(w*scale).roundToInt())
    val dh = if (fit==Fit.STRETCH) height else max(1,(h*scale).roundToInt())
    val out = IntArray(width*height)
    for (y in 0 until height) for (x in 0 until width) {
        val u = x-(width-dw)/2
        val v = y-(height-dh)/2
        if (u !in 0 until dw || v !in 0 until dh) continue
        // Nearest neighbour when enlarging. Pool the strongest LED on reductions
        // so sparse one-pixel trails and outlines remain visible.
        val cx = ((u+.5)*w/dw).toInt()
        val cy = ((v+.5)*h/dh).toInt()
        fun strength(c: Int) = (c shr 16)+(c shr 8 and 255)+(c and 255)
        var color = pixels[cy*w+cx]
        if (dw<w || dh<h) {
            val left = if (dw<w) u*w/dw else cx
            val right = if (dw<w) (u+1)*w/dw-1 else cx
            val top = if (dh<h) v*h/dh else cy
            val bottom = if (dh<h) (v+1)*h/dh-1 else cy
            for (j in top..bottom) for (i in left..right) {
                val c = pixels[j*w+i]
                if (strength(c)>strength(color)) color=c
            }
        }
        out[y*width+x] = color
    }
    return Frame(out,ms,width)
}
