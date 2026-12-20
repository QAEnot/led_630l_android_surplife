package ru.lumen.curtain

import kotlin.math.roundToInt

// Five columns per glyph, seven rows from top to bottom. Trim empty side
// bearings so punctuation, narrow letters and digits still fit small curtains.
private val glyphs=buildMap<Char,List<Int>> {
    fun glyph(chars:String,vararg rows:Int) {
        require(rows.size==7 && rows.all { it in 0..31 })
        val columns=(4 downTo 0).map { x ->
            rows.indices.fold(0) { col,y -> col or (((rows[y] shr x) and 1) shl y) }
        }.dropWhile { it==0 }.dropLastWhile { it==0 }
        chars.forEach { put(it,columns) }
    }
    glyph("AА",14,17,17,31,17,17,17)
    glyph("Б",31,16,16,30,17,17,30)
    glyph("BВ",30,17,17,30,17,17,30)
    glyph("Г",31,16,16,16,16,16,16)
    glyph("Д",6,10,10,10,10,31,17)
    glyph("EЕ",31,16,16,30,16,16,31)
    glyph("Ё",10,0,31,16,30,16,31)
    glyph("Ж",21,21,21,14,21,21,21)
    glyph("З",14,17,1,6,1,17,14)
    glyph("И",17,17,19,21,25,17,17)
    glyph("Й",10,4,17,19,21,25,17)
    glyph("KК",17,18,20,24,20,18,17)
    glyph("Л",7,9,9,9,9,9,17)
    glyph("MМ",17,27,21,21,17,17,17)
    glyph("HН",17,17,17,31,17,17,17)
    glyph("OО",14,17,17,17,17,17,14)
    glyph("П",31,17,17,17,17,17,17)
    glyph("PР",30,17,17,30,16,16,16)
    glyph("CС",14,17,16,16,16,17,14)
    glyph("TТ",31,4,4,4,4,4,4)
    glyph("У",17,17,17,15,1,1,14)
    glyph("Ф",4,14,21,21,21,14,4)
    glyph("XХ",17,17,10,4,10,17,17)
    glyph("Ц",18,18,18,18,18,31,1)
    glyph("Ч",17,17,17,15,1,1,1)
    glyph("Ш",21,21,21,21,21,21,31)
    glyph("Щ",21,21,21,21,21,31,1)
    glyph("Ъ",24,8,8,14,9,9,14)
    glyph("Ы",17,17,17,25,21,21,25)
    glyph("Ь",16,16,16,30,17,17,30)
    glyph("Э",14,17,1,7,1,17,14)
    glyph("Ю",18,21,21,29,21,21,18)
    glyph("Я",15,17,17,15,5,9,17)
    glyph("D",30,17,17,17,17,17,30)
    glyph("F",31,16,16,30,16,16,16)
    glyph("G",14,17,16,23,17,17,14)
    glyph("I",14,4,4,4,4,4,14)
    glyph("J",7,2,2,2,2,18,12)
    glyph("L",16,16,16,16,16,16,31)
    glyph("N",17,25,21,19,17,17,17)
    glyph("Q",14,17,17,17,21,18,13)
    glyph("R",30,17,17,30,20,18,17)
    glyph("S",15,16,16,14,1,1,30)
    glyph("U",17,17,17,17,17,17,14)
    glyph("V",17,17,17,17,17,10,4)
    glyph("W",17,17,17,21,21,27,17)
    glyph("Y",17,17,10,4,4,4,4)
    glyph("Z",31,1,2,4,8,16,31)
    glyph("0",14,17,19,21,25,17,14)
    glyph("1",4,12,4,4,4,4,14)
    glyph("2",14,17,1,2,4,8,31)
    glyph("3",30,1,1,14,1,1,30)
    glyph("4",2,6,10,18,31,2,2)
    glyph("5",31,16,16,30,1,1,30)
    glyph("6",14,16,16,30,17,17,14)
    glyph("7",31,1,2,4,8,8,8)
    glyph("8",14,17,17,14,17,17,14)
    glyph("9",14,17,17,15,1,1,14)
    glyph("!",4,4,4,4,4,0,4)
    glyph("?",14,17,1,2,4,0,4)
    glyph(".",0,0,0,0,0,0,4)
    glyph(",",0,0,0,0,0,4,8)
    glyph(":",0,4,4,0,4,4,0)
    glyph("-",0,0,0,14,0,0,0)
    glyph("+",0,4,4,31,4,4,0)
    glyph("♥❤",0,10,31,31,14,4,0)
    put(' ',listOf(0,0))
}

internal fun pixelZoom(text:String,w:Int,h:Int,scroll:Boolean):Int {
    if (h<7 || text.isBlank() || text.any { it.uppercaseChar() !in glyphs }) return 0
    val width=text.sumOf { glyphs.getValue(it.uppercaseChar()).size } + text.length-1
    return if(scroll) h/7 else minOf(h/7,w/width)
}

internal fun pixelText(text:String,rgb:Int,scroll:Boolean,w:Int,h:Int,scale:Int,right:Boolean,speed:Int):List<Frame>? {
    val fit=pixelZoom(text,w,h,scroll)
    if(fit==0) return null
    val strip=buildList {
        text.forEachIndexed { i,c ->
            if(i>0) add(0)
            addAll(glyphs.getValue(c.uppercaseChar()))
        }
    }
    val zoom=(h*scale/700f).roundToInt().coerceIn(1,fit)
    val width=strip.size*zoom
    val count=if(scroll) minOf(MAX_FRAMES,width+w+1) else 1
    val top=(h-7*zoom)/2
    return List(count) { i ->
        val n=if(right) count-i-1 else i
        val left=if(scroll) w-(width+w)*n/(count-1) else (w-width)/2
        val pixels=IntArray(w*h)
        for(y in 0 until 7*zoom) for(x in maxOf(0,left) until minOf(w,left+width)) {
            if (strip[(x-left)/zoom] and (1 shl (y/zoom))!=0) pixels[(y+top)*w+x]=rgb
        }
        Frame(pixels,260-speed*2,w)
    }
}
