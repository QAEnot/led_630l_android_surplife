package ru.lumen.curtain

import java.nio.ByteBuffer

const val W = 30
const val H = 23
const val N = W * H
const val MAX_FRAMES = BYTE_LIMIT / (N * 2)
const val MAX_PIXELS = 4096
typealias Pixels = IntArray
fun grid(f: (Int,Int) -> Int) = IntArray(N) { f(it % W, it / W) }

data class Profile(
    val count: Int? = null, val width: Int? = null, val height: Int? = null,
    val mapping: List<Int?>? = null, val verified: Set<Int> = emptySet(),
    val rows: Boolean = false, val flipX: Boolean = false, val flipY: Boolean = false,
    val snake: Boolean = false, val custom: Boolean = false,
    val cols: Int = W, val lines: Int = H, val start: Int = 0, val pitch: Int? = null
) {
    val size get() = cols*lines
    val dimensions get() = "$cols × $lines"
    init {
        require(cols in 1..MAX_PIXELS && lines in 1..MAX_PIXELS && size<=MAX_PIXELS) { "Размер от 1 до $MAX_PIXELS точек" }
        require(start in 0 until MAX_PIXELS && (pitch==null || pitch in 1..MAX_PIXELS)) { "Некорректный шаг или начало" }
        require(count == null || count in 1..MAX_PIXELS) { "Буфер должен содержать 1–$MAX_PIXELS адресов" }
        require((width == null && height == null) ||
            (width != null && height != null && width > 0 && height > 0 && width.toLong()*height == count?.toLong())) {
            "Размер буфера не совпадает с числом адресов"
        }
        if (mapping != null) {
            require(count != null && mapping.size == size) { "Нужно ровно $size ячеек в таблице" }
            val assigned = mapping.filterNotNull()
            require(assigned.all { it in 0 until count }) { "Адрес вне буфера" }
            require(assigned.size == assigned.toSet().size) { "Повтор адреса. Опишите дубли в журнале." }
        }
        require(verified.all { it in 0 until size && mapping?.get(it) != null }) { "Неизвестная проверенная ячейка" }
    }
    val status get() = when (verified.size) {
        size -> "VERIFIED"
        0 -> if (mapping == null) "UNVERIFIED" else "HYPOTHESIS"
        else -> "PARTIAL"
    }
    val description get() = when (status) {
        "VERIFIED" -> "Подтверждена пользователем"
        "PARTIAL" -> "Частично проверена"
        "HYPOTHESIS" -> "Гипотеза"
        else -> "Не задана"
    }
    val buffer get() = width?.let { "$it × $height" } ?: count?.toString() ?: "неизвестен"
    val complete get() = mapping != null && null !in mapping
    fun render(pixels: Pixels): ByteArray {
        require(pixels.size == size)
        val map = requireNotNull(mapping) { "Выберите гипотезу адресации" }
        val buf = ByteBuffer.allocate(requireNotNull(count)*2)
        pixels.forEachIndexed { i, rgb ->
            val idx = map[i]
            if (idx != null) buf.putShort(idx*2, C2.pixel(rgb).toShort())
            else require(rgb == 0) { "Для точки (${i%cols}, ${i/cols}) адрес неизвестен" }
        }
        return buf.array()
    }
    fun mark(i: Int) = copy(verified = if (i in verified) verified-i else verified+i)
    fun assign(cell: Int, address: Int): Profile {
        require(cell in 0 until size && address in 0 until requireNotNull(count))
        val updated = (mapping ?: List(size) { null }).toMutableList()
        val previous = updated.indexOf(address)
        // A displaced cell becomes unknown. Never infer a swap from one observation.
        if (previous != -1) updated[previous] = null
        updated[cell] = address
        return copy(mapping=updated,verified=verified-previous+cell,custom=true)
    }
    companion object {
        fun regular(width: Int, height: Int, rows: Boolean = false, flipX: Boolean = false,
                    flipY: Boolean = false, snake: Boolean = false): Profile {
            require(width >= W && height >= H && width.toLong()*height <= MAX_PIXELS) {
                "Минимум 30 × 23, максимум $MAX_PIXELS адресов. Для неполной карты используйте JSON."
            }
            val map = List(N) {
                val x = if (flipX) W-1-it%W else it%W
                val y = if (flipY) H-1-it/W else it/W
                val line = if (rows) y else x
                val pos = if (rows) x else y
                val pitch = if (rows) width else height
                line*pitch + if (snake && line%2==1) pitch-1-pos else pos
            }
            return Profile(width*height,width,height,map,emptySet(),rows,flipX,flipY,snake)
        }
    }
}

enum class Pattern(val title: String) {
    DOT("Одна точка"), CORNERS("Четыре угла"), ROW("Строка"), COLUMN("Столбец"),
    MARKS("Маркеры"), EDGES("Верх и низ"), LETTER("Буква F"), SWEEP("Обход углов"),
    RAW("Адрес буфера"), CODE("Коды адресов")
}

/** Diagnostic frames independent of the current hypothesized physical wiring. */
data class Probe(val count: Int, val single: Int? = null) {
    init { require(count in 1..MAX_PIXELS && (single==null || single in 0 until count)) }
    val size = if (single!=null) 1 else 1+32-count.countLeadingZeroBits()
    private fun color(frame: Int, address: Int): Int = when {
        single != null -> if (address==single) 0x00ff00 else 0
        frame==0 -> 0xff0000
        (address+1) shr (frame-1) and 1 == 1 -> 0x00ff00
        else -> 0x0000ff
    }
    fun preview(profile: Profile) = List(size) { f ->
        IntArray(profile.size) { i -> profile.mapping?.get(i)?.let { color(f,it) } ?: 0 }
    }
    fun encode() = List(size) { f ->
        val frame = ByteBuffer.allocate(count*2)
        repeat(count) { frame.putShort(C2.pixel(color(f,it)).toShort()) }
        frame.array()
    }
}
fun pattern(kind: Pattern, pos: Int, w: Int=W, h: Int=H): List<Pixels> {
    val cx = pos % w
    val cy = pos / w
    if (kind == Pattern.SWEEP) return listOf(0,w-1,w*h-1,w*h-w).map { cell ->
        IntArray(w*h) { if (it==cell) 0xffc040 else 0 }
    }
    require(kind != Pattern.CODE && kind != Pattern.RAW)
    return listOf(IntArray(w*h) { i ->
        val x = i%w
        val y = i/w
        when (kind) {
            Pattern.DOT -> if (i==pos) 0x00ff00 else 0
            Pattern.CORNERS -> when (i) {
                0 -> 0xff0000
                w-1 -> 0x00ff00
                w*h-1 -> 0x0000ff
                w*h-w -> 0xffbb00
                else -> 0
            }
            Pattern.ROW -> if (y==cy) 0x00ff00 else 0
            Pattern.COLUMN -> if (x==cx) 0xff6000 else 0
            Pattern.MARKS -> when {
                y==0 && x<3 -> 0xff0000
                x==w-1 && y<5 -> 0x00ff00
                y==h/2 && x==(w-1)/2 -> 0xffffff
                y==h-1 && x%5==0 -> 0x0000ff
                else -> 0
            }
            Pattern.EDGES -> when (y) { 0 -> 0xff0000; h-1 -> 0x0000ff; else -> 0 }
            Pattern.LETTER -> when {
                x*30/w in 7..9 && y*23/h in 3..19 -> 0x00ffff
                x*30/w in 10..22 && y*23/h in 3..5 -> 0xff6400
                x*30/w in 10..17 && y*23/h in 10..11 -> 0xff0080
                else -> 0
            }
            else -> 0
        }
    })
}
