package ru.lumen.curtain

import kotlin.math.*

data class ImportOptions(val crop: Boolean = false, val smooth: Boolean = true, val background: Int = 0)
data class Frame(val pixels: Pixels, val ms: Int = 300, val w: Int = W) {
    val h get() = pixels.size/w
    init { require(w>0 && pixels.size in 1..MAX_PIXELS && pixels.size%w==0 && ms in 1..655350) }
}

// ARGB input; compose against the background before area averaging. Output is always RGB.
fun raster(src: IntArray, w: Int, h: Int, opts: ImportOptions, cols:Int=W, lines:Int=H): Pixels {
    require(w > 0 && h > 0 && w.toLong()*h == src.size.toLong())
    require(cols in 1..MAX_PIXELS && lines in 1..MAX_PIXELS && cols*lines<=MAX_PIXELS)
    val scale = if (opts.crop) maxOf(cols.toDouble()/w,lines.toDouble()/h) else minOf(cols.toDouble()/w,lines.toDouble()/h)
    fun over(col: Int): Int {
        val a = col ushr 24
        if (a == 255) return col and 0xffffff
        fun mix(shift: Int) = (((col shr shift and 255)*a +
            (opts.background shr shift and 255)*(255-a)+127)/255) shl shift
        return mix(16) or mix(8) or mix(0)
    }
    return IntArray(cols*lines) { i ->
        val x=i%cols
        val y=i/cols
        val cx = (x+0.5-cols/2.0)/scale+w/2.0
        val cy = (y+0.5-lines/2.0)/scale+h/2.0
        if (cx < 0 || cy < 0 || cx >= w || cy >= h) opts.background
        else if (!opts.smooth || scale >= 1) over(src[cy.toInt()*w+cx.toInt()])
        else {
            val r = .5/scale
            val left = max(0.0,cx-r)
            val top = max(0.0,cy-r)
            val right = min(w.toDouble(),cx+r)
            val bottom = min(h.toDouble(),cy+r)
            var rr = 0.0
            var gg = 0.0
            var bb = 0.0
            var area = 0.0
            for (j in top.toInt() until ceil(bottom).toInt()) {
                for (i in left.toInt() until ceil(right).toInt()) {
                    val weight = (min(i+1.0,right)-max(i.toDouble(),left)) *
                        (min(j+1.0,bottom)-max(j.toDouble(),top))
                    val c = over(src[j*w+i])
                    rr += (c shr 16)*weight
                    gg += (c shr 8 and 255)*weight
                    bb += (c and 255)*weight
                    area += weight
                }
            }
            ((rr/area).roundToInt() shl 16) or ((gg/area).roundToInt() shl 8) or (bb/area).roundToInt()
        }
    }
}
