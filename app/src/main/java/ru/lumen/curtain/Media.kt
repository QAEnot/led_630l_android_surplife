package ru.lumen.curtain

import android.graphics.*
import androidx.core.graphics.createBitmap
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

fun loadMedia(data: ByteArray, options: ImportOptions): List<Frame> {
    if (data.size >= 6 && data.decodeToString(0,3) == "GIF") {
        return buildList { Gif(data).decode { canvas,w,h,ms -> add(Frame(raster(canvas,w,h,options),ms)) } }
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
    return listOf(Frame(raster(pixels,w,h,options)))
}

fun textFrames(text: String, rgb: Int, scroll: Boolean): List<Frame> {
    require(text.isNotBlank()) { "Введите текст" }
    val paint = Paint().apply {
        typeface = Typeface.DEFAULT_BOLD
        textSize = 17f
        color = rgb or Color.BLACK
    }
    if (!scroll) paint.textSize *= minOf(1f,(W-2)/paint.measureText(text))
    require(paint.textSize >= 6f) { "Для длинного текста включите прокрутку" }
    val width = kotlin.math.ceil(paint.measureText(text)).toInt()
    val count = if (scroll) (width+W).coerceIn(2,MAX_FRAMES) else 1
    val bitmap = createBitmap(W,H)
    val canvas = Canvas(bitmap)
    val result = List(count) { i ->
        canvas.drawColor(Color.BLACK)
        val x = if (scroll) W-1f-i*(width+W-2f)/(count-1) else (W-width)/2f
        canvas.drawText(text,x,(H-paint.ascent()-paint.descent())/2,paint)
        val array = IntArray(N)
        bitmap.getPixels(array,0,W,0,0,W,H)
        Frame(IntArray(N) { array[it] and 0xffffff },110)
    }
    bitmap.recycle()
    return result
}
