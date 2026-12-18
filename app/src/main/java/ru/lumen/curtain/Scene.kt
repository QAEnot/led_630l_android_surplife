package ru.lumen.curtain

import kotlin.math.*

// P01 is a visual calibration of the centre only. Do not extrapolate into the
// overlapping rows of the 20-address pitch or mark individual lamps verified.
val heartProfile = Profile(count=900, custom=true, mapping=List(N) { i ->
    val y = i/W
    (310 + 20*(i%W) + y).takeIf { y in 3..19 && it < 900 }
})

fun Profile.covers(frames: List<Frame>): Boolean {
    val addresses = mapping ?: return false
    return frames.all { it.w==cols && it.h==lines } && (complete || frames.all { frame ->
        frame.pixels.indices.all { frame.pixels[it] == 0 || addresses[it] != null }
    })
}

// Local coordinates 0..18 × 0..16. Every scene uses the same offset as P01.
// Moving objects may cross the edge, so clip *before* projecting to the canvas.
internal class Scene {
    val pixels = IntArray(N)
    operator fun set(x: Int, y: Int, color: Int) {
        if (x in 0..18 && y in 0..16) pixels[(y+3)*W+x+3] = color
    }
    fun fill(color: (Int,Int) -> Int) {
        for (y in 0..16) for (x in 0..18) this[x,y] = color(x,y)
    }
    fun row(x1: Int, x2: Int, y: Int, color: Int) {
        for (x in x1..x2) this[x,y] = color
    }
    fun line(x1: Int, y1: Int, x2: Int, y2: Int, color: Int) {
        val n = maxOf(1,abs(x2-x1),abs(y2-y1))
        for (i in 0..n) this[x1+((x2-x1)*i.toDouble()/n).roundToInt(),
            y1+((y2-y1)*i.toDouble()/n).roundToInt()] = color
    }
    fun disk(cx: Int, cy: Int, r: Double, color: Int) {
        val n = r.toInt()
        for (dy in -n..n) for (dx in -n..n) {
            if (dx*dx+dy*dy <= r*r) this[cx+dx,cy+dy] = color
        }
    }
    fun star(x: Int, y: Int, color: Int) {
        row(x-1,x+1,y,color)
        this[x,y-1] = color
        this[x,y+1] = color
        this[x,y] = 0xfffbea
    }
    fun sprite(left: Int, top: Int, palette: Map<Char,Int>, vararg rows: String) {
        rows.forEachIndexed { y, row -> row.forEachIndexed { x, key ->
            if (key != '.') this[left+x,top+y] = palette.getValue(key)
        } }
    }
}

internal const val TAU = 2*PI
internal fun mixColor(a: Int,b: Int,t: Double): Int {
    val f = t.coerceIn(0.0,1.0)
    fun channel(shift: Int) = (((a shr shift and 255)*(1-f) + (b shr shift and 255)*f).roundToInt() shl shift)
    return channel(16) or channel(8) or channel(0)
}

internal fun picture(name: String, draw: Scene.() -> Unit) =
    Project(name, listOf(Frame(Scene().apply(draw).pixels)))

internal fun loop(name: String, count: Int, ms: Int, draw: Scene.(Int,Double) -> Unit) =
    Project(name, List(count) { i ->
        val scene = Scene()
        scene.draw(i,TAU*i/count)
        Frame(scene.pixels,ms)
    })

object Gallery {
    val pictures by lazy { stills() }
    val animations by lazy { loops() }
    val music by lazy { Visual.entries.map { it.project() } }
    // Alternate pictures and animation covers in the two-column gallery.
    val all by lazy {
        buildList {
            repeat(maxOf(pictures.size,animations.size)) { i ->
                pictures.getOrNull(i)?.let { add(it) }
                animations.getOrNull(i)?.let { add(it) }
            }
        }
    }
}
