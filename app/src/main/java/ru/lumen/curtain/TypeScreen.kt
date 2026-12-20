package ru.lumen.curtain

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import kotlin.math.roundToInt

internal fun textFrames(text:String, rgb:Int, scroll:Boolean, w:Int, h:Int, scale:Int,
                        right:Boolean,speed:Int):List<Frame> {
    require(text.isNotBlank()) { "Введите текст" }
    require(h>=5 && w>=3 && h*w<=MAX_PIXELS) { "Для надписи нужна сетка хотя бы 3 × 5." }
    val paint=Paint().apply {
        typeface=Typeface.DEFAULT_BOLD
        textSize=100f
        color=rgb or Color.BLACK
    }
    val bounds=Rect()
    fun measure()=paint.getTextBounds(text,0,text.length,bounds)
    measure()
    require(bounds.height()>0 && bounds.width()>0) { "В этой строке нет видимых символов" }
    val widthFit=if (scroll) Float.MAX_VALUE else w*100f/bounds.width()
    paint.textSize=minOf(h*scale.toFloat()/bounds.height(),widthFit)
    measure()
    while ((bounds.height()>h || !scroll && bounds.width()>w) && paint.textSize>4f) {
        paint.textSize-=.5f
        measure()
    }
    require(bounds.height()>=4 && paint.textSize>=5f) { "Надпись слишком мелкая. Сократите текст или включите бегущую строку." }
    val width=bounds.width()
    val count=if(scroll) (width+w+1).coerceIn(2,MAX_FRAMES) else 1
    val bitmap=createBitmap(w,h)
    val canvas=Canvas(bitmap)
    val result=List(count) { i ->
        canvas.drawColor(Color.BLACK)
        val n=if(right) count-1-i else i
        val x=if(scroll) w-(width+w)*n/(count-1) else (w-width)/2
        canvas.drawText(text,(x-bounds.left).toFloat(),((h-bounds.height())/2-bounds.top).toFloat(),paint)
        val array=IntArray(w*h)
        bitmap.getPixels(array,0,w,0,0,w,h)
        for(j in array.indices) array[j]=array[j] and 0xffffff
        Frame(array,260-speed*2,w)
    }
    bitmap.recycle()
    return result
}

@Composable fun TypeScreen(vm:CurtainModel,link:Link,scroll:Boolean,mode:(Boolean)->Unit,go:(Int)->Unit) {
    var value by rememberSaveable { mutableStateOf("МИР") }
    var pixel by rememberSaveable { mutableStateOf(true) }
    var pixelScale by rememberSaveable { mutableIntStateOf(75) }
    var fontScale by rememberSaveable { mutableIntStateOf(75) }
    var right by rememberSaveable { mutableStateOf(false) }
    var saving by rememberSaveable { mutableStateOf(false) }
    val p=vm.profile
    val color=vm.color
    val title=value.trim()
    val speed=vm.speed
    val zoom=if(pixel) pixelZoom(title,p.cols,p.lines,scroll) else 0
    val scale=if(zoom>0) pixelScale else fontScale
    val result by produceState<Result<Project>?>(null,title,color,pixel,scroll,p.cols,p.lines,scale,right,speed) {
        this.value=null
        delay(65)
        this.value=withContext(Dispatchers.Default) {
            runCatching {
                val frames=if (pixel) pixelText(title,color,scroll,p.cols,p.lines,scale,right,speed) else null
                Project(title,frames ?: textFrames(title,color,scroll,p.cols,p.lines,scale,right,speed))
            }
        }
    }
    val project=result?.getOrNull()
    val target=remember(project,vm.calibration) { project?.let { vm.calibration.adapt(it.frames) } }
    Tabs(listOf("Текст","Бегущая строка"),if(scroll) 1 else 0) { mode(it==1) }
    OutlinedTextField(value,{value=it.take(32)},Modifier.fillMaxWidth(),singleLine=true,
        label={Text("Надпись")},trailingIcon={if(value.isNotEmpty()) TextButton(onClick={value=""}) {Text("Стереть")}})
    Box(Modifier.fillMaxWidth(),contentAlignment=androidx.compose.ui.Alignment.Center) {
        if (target!=null) AnimatedSample(target,Modifier.widthIn(max=244.dp).fillMaxWidth())
        else Box(Modifier.widthIn(max=244.dp).fillMaxWidth().aspectRatio((p.cols.toFloat()/p.lines).coerceIn(.75f,2.4f)),
            contentAlignment=androidx.compose.ui.Alignment.Center) {
            result?.exceptionOrNull()?.let { Info(it.message ?: "Проверьте текст",Apricot) }
        }
    }
    Palette(vm)
    Tabs(listOf("Пиксели · АБВ","Обычный · Абв"),if(pixel) 0 else 1) {pixel=it==0}
    if (zoom>1) Line {
        Text("Высота")
        val n=(scale*p.lines/700f).roundToInt().coerceIn(1,zoom)
        Slider(n.toFloat(),{pixelScale=(700f*it.roundToInt()/p.lines).roundToInt().coerceIn(1,100)},
            Modifier.weight(1f),valueRange=1f..zoom.toFloat(),steps=zoom-2)
        Text("${7*n} рядов",color=Mint)
    } else if(zoom==0) Line {
        Text("Высота")
        Slider(scale.toFloat(),{fontScale=it.toInt()},modifier=Modifier.weight(1f),valueRange=40f..100f)
        Text("$scale%",color=Mint)
    }
    if(pixel && zoom==0 && title.isNotEmpty()) Info("Для этой надписи выбран обычный шрифт. Для крупных букв включите прокрутку.")
    if (scroll) {
        Tabs(listOf("←  Влево","Вправо  →"),if(right) 1 else 0) { right=it==1 }
        Line {
            Text("Скорость")
            Slider(speed.toFloat(),{vm.speed=it.toInt()},Modifier.weight(1f),valueRange=1f..100f)
            Text("$speed",color=Mint)
        }
    }
    if (project!=null && target!=null) {
        Send(vm,link,title,target,go)
        Line {
            Minor("Сохранить",Modifier.weight(1f),!vm.working) { saving=true }
            Minor("На холст",Modifier.weight(1f)) { vm.show(project);go(1) }
        }
        Info(if(scroll) "${vm.calibration.label} · ${target.size} кадров. На шторе темп зависит от прошивки. Для плавности используйте короткие фразы."
            else "${vm.calibration.label} · Размер текста подбирается автоматически.")
        if (saving) SaveProject(vm,project) {saving=false}
    }
}
