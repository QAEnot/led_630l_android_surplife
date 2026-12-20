package ru.lumen.curtain

import android.graphics.*
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.InputStream

fun InputStream.bounded(max: Int): ByteArray = use { stream ->
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16384)
    while (true) {
        val n = stream.read(buffer)
        if (n < 0) break
        require(out.size()+n <= max) { "Файл слишком большой, предел ${max/1024} КБ" }
        out.write(buffer,0,n)
    }
    out.toByteArray()
}

fun loadMedia(data: ByteArray, options: ImportOptions,cols:Int=W,lines:Int=H): List<Frame> {
    if (data.size >= 6 && data.decodeToString(0,3) == "GIF") {
        return buildList { Gif(data).decode { canvas,w,h,ms -> add(Frame(raster(canvas,w,h,options,cols,lines),ms,cols)) } }
    }
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds=true }
    BitmapFactory.decodeByteArray(data,0,data.size,opts)
    require(opts.outMimeType in setOf("image/jpeg","image/png") &&
        opts.outWidth.toLong()*opts.outHeight in 1..64000000) { "Нужен PNG или JPEG до 64 Мп, либо GIF" }
    opts.inJustDecodeBounds = false
    while (maxOf(opts.outWidth,opts.outHeight) / opts.inSampleSize.coerceAtLeast(1) > 1536)
        opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1)*2
    val bmp = BitmapFactory.decodeByteArray(data,0,data.size,opts) ?: error("Изображение не прочитано")
    val exif = ExifInterface(ByteArrayInputStream(data))
    val matrix = Matrix().apply {
        if (exif.isFlipped) postScale(-1f,1f)
        postRotate(exif.rotationDegrees.toFloat())
    }
    val upright = Bitmap.createBitmap(bmp,0,0,bmp.width,bmp.height,matrix,false)
    if (upright !== bmp) bmp.recycle()
    val w = upright.width
    val h = upright.height
    val pixels = IntArray(w*h)
    upright.getPixels(pixels,0,w,0,0,w,h)
    upright.recycle()
    return listOf(Frame(raster(pixels,w,h,options,cols,lines),w=cols))
}
