package ru.lumen.curtain

import kotlin.math.*

private val heartRadius = intArrayOf(6,7,8,9,9,9,9,9,8,7,6,5,4,3,2,1,0)
internal fun inHeart(x: Int,y: Int): Boolean {
    val r = abs(x-9)
    return y in 0..16 && r in (4-y)..heartRadius[y]
}

// Preserve the exact silhouette, highlight and RGB values sent in trial P01.
private fun Scene.heart() = fill { x,y ->
    when {
        !inHeart(x,y) -> 0
        y==2 && x in 3..4 || y==3 && x==2 -> 0xff5795
        !inHeart(x-1,y) || !inHeart(x+1,y) || !inHeart(x,y-1) || !inHeart(x,y+1) -> 0xff1872
        y<6 -> 0xde1067
        y<10 -> 0xc8095b
        else -> 0xb90851
    }
}

internal fun Scene.tree(phase: Int=0) {
    row(8,10,15,0xc45c26)
    row(8,10,16,0xff9836)
    val radii = intArrayOf(0,1,2,3,4,2,3,4,5,6,4,5,6,7,8)
    for (y in 2..14) {
        val w = radii[y]
        row(9-w,9+w,y,if (y==4 || y==9 || y==14) 0x00b079 else 0x006952)
        row(9-w,9-w+1,y,0x20db7d)
        this[9+w,y] = 0x00ad6b
    }
    val bulbs = intArrayOf(0xff3d54,0xffb400,0x41baff,0xff539b)
    listOf(8 to 3,11 to 4,7 to 6,10 to 7,13 to 8,5 to 9,8 to 10,
        12 to 11,4 to 12,7 to 13,10 to 13,15 to 13).forEachIndexed { i,(x,y) ->
        this[x,y] = bulbs[(i+phase)%4]
    }
    star(9,1,0xffce36)
}

internal fun Scene.butterfly(scale: Double=1.0, offset: Int=0) {
    val wing = arrayOf(".....bb..","...bbppb.","..bppwppb",".bpwwpppb",".bpppppb.",
        "bpptttb..","btttbb...","bbbbb....","bmmmpb...","bmpwmpb..","bmmwmpb..",".bmmmb...",".bppb....","..bb.....")
    val palette = mapOf('b' to 0x7643ff,'p' to 0xd338ef,'w' to 0xffefa8,'t' to 0x21e6ff,'m' to 0xff4076)
    for (side in listOf(-1,1)) {
        wing.forEachIndexed { y,row -> row.forEachIndexed { x,c ->
            if (c!='.') this[9+side*((x+1)*scale).roundToInt(),y+1+offset] = palette.getValue(c)
        } }
        line(9,5+offset,9+side*2,2+offset,0xffcd6b)
    }
    line(9,5+offset,9,12+offset,0xffb530)
    this[9,5+offset] = 0xffffcc
}

internal fun Scene.cat(blink: Boolean=false, gaze: Int=0) {
    sprite(1,1,mapOf('b' to 0x7451e5,'p' to 0xf081ae,'v' to 0x4c32ac,
        'w' to 0xffefdc,'l' to 0x9775ff,'n' to 0xff5198),
        ".ll...........ll.",
        ".lpl.........lpl.",
        ".lppl.......lppl.",
        ".lppplllllllpppl.",
        ".lplbbvbvbvbblll.",
        ".lbbbbvbvbvbbbbl.",
        "lbbbbbbbbbbbbbbbl",
        "lbbbbbbbbbbbbbbbl",
        "lbbbbbbbbbbbbbbbl",
        "lppbbbwwwwwbbbppv",
        "vbbwwwwwnwwwwwbbv",
        ".vwwwbwwbwwbwwwv.",
        "..vwwwbbwbbwwwv..",
        "...vwwwwwwwwwv...",
        ".....vvvvvvv.....")
    for (x in listOf(5,13)) {
        if (blink) row(x-1,x+1,8,0)
        else {
            disk(x,8,1.44,0x70ffae)
            line(x+gaze,7,x+gaze,9,0)
            this[x+gaze,7] = 0xffffff
        }
    }
}

private fun Scene.sunset() {
    fill { x,y ->
        val dx = x-9
        val dy = y-8
        when {
            y>=11 -> {
                val crest = sin(y*2.7)*1.6
                when {
                    sin(x*1.1+y*2.5)>.72 -> 0
                    abs(dx+crest)<6-.65*(y-11) -> if (y%2==0) 0xff476e else 0xff9733
                    else -> if (y%2==0) 0x5634bc else 0x2755d4
                }
            }
            y>=6+minOf(x,18-x)+x%2 -> if (x<9) 0x472db8 else 0x9646ff
            dx*dx+dy*dy<=38 -> when (y) {
                in 0..3 -> 0xffed6a
                in 4..5 -> 0xffb434
                in 6..7 -> 0xff771c
                8 -> 0
                else -> 0xff305b
            }
            else -> 0
        }
    }
    this[2,2] = 0x52d5ef
    this[17,4] = 0x66ccff
    this[14,1] = 0xa474fe
}

internal fun stills() = listOf(
    picture("Розовое сердце") { heart() },
    picture("Лисёнок") {
        sprite(0,1,mapOf('o' to 0xff771c,'r' to 0xca3505,'y' to 0xffb433,
            'w' to 0xffedd2,'c' to 0xffb580,'k' to 0),
            ".oo.............oo.",
            ".oyo...........oyo.",
            ".oyro.........oryo.",
            ".oyrro.......orryo.",
            ".oyrrrooooooorrryo.",
            ".oyrooooyyyooooryo.",
            ".ooooooyyyyyoooooo.",
            "ooooyyooyyyooyyoooo",
            "ooowkkwooyoowkkwooo",
            "oowwkkwwooowwkkwwoo",
            "owwwwwwwooowwwwwwwo",
            ".cwwwwwwkkkwwwwwwc.",
            "...cwwwwwkwwwwwc...",
            ".....cwwwwwwwc.....",
            ".......ccccc.......")
    },
    picture("Сатурн") {
        star(2,3,0x7adfff)
        star(16,14,0xff92bd)
        this[13,1] = 0xf3daff
        this[1,8] = 0xb88eff
        for (front in listOf(false,true)) {
            if (front) {
                for (y in 2..14) for (x in 3..15) {
                    if ((x-9)*(x-9)+(y-8)*(y-8)>36) continue
                    val band = y+(x-9)*.3
                    this[x,y] = when {
                        band<5 -> 0xffd078
                        band<6 -> 0xff9440
                        band<9 -> 0xff6564
                        band<11 -> 0xec4193
                        else -> 0x9a3dd4
                    }
                }
            }
            for (i in 0..80) {
                val t = (i/80.0+(if (front) 0 else 1))*PI
                val dx = 9*cos(t)
                this[9+dx.roundToInt(),8+(2.2*sin(t)-dx*.35).roundToInt()] =
                    if (front) 0x60edff else 0x457acf
            }
        }
    },
    picture("Ёлочка") { tree() },
    picture("Бабочка") { butterfly() },
    picture("Подсолнух") {
        line(9,7,9,16,0x23be68)
        for (s in listOf(-1,1)) {
            line(9,15,9+6*s,12,0x27db70)
            line(9+s,15,9+5*s,14,0x008e50)
            line(9+3*s,12,9+6*s,12,0x04c879)
        }
        repeat(10) { i ->
            val t = i*TAU/10
            disk(9+(4.65*cos(t)).roundToInt(),6+(4.65*sin(t)).roundToInt(),1.72,
                if (i%2==0) 0xffca18 else 0xff8118)
        }
        disk(9,6,4.0,0xff9f00)
        disk(9,6,3.1,0x9d3600)
        disk(9,6,2.0,0x67200a)
        this[8,5] = 0xffc81d
    },
    picture("Котёнок") { cat() },
    picture("Месяц") {
        disk(8,8,7.2,0xff9132)
        disk(8,7,6.6,0xffda54)
        disk(11,5,6.7,0)
        star(12,5,0x7ecaff)
        star(16,11,0xf087ff)
        this[1,1] = 0x6bfdff
        this[17,2] = 0xffa76c
        this[6,16] = 0x8c79ff
    },
    picture("Вишни") {
        line(10,1,5,10,0x98ef40)
        line(10,1,13,11,0x60ca35)
        row(11,16,1,0x3ac866)
        row(12,17,2,0x20a958)
        row(14,17,3,0x19ed6e)
        for ((x,y) in listOf(5 to 11,13 to 12)) {
            disk(x,y,3.8,0xb30944)
            disk(x,y-1,3.1,0xff223e)
            row(x-2,x-1,y-2,0xffb9b1)
            this[x-2,y-1] = 0xffc6af
        }
    },
    picture("Радуга") {
        val bands = intArrayOf(0xff1742,0xff7c00,0xffde22,0x2def67,0x00caff,0x593fff,0xc751ff)
        for (y in 0..11) for (x in 0..18) {
            val i = 9-hypot(x-9.0,y-11.0).roundToInt()
            if (i in bands.indices) this[x,y] = bands[i]
        }
        for (x in listOf(3,15)) {
            disk(x,12,2.5,0x96edff)
            disk(x-2,13,1.8,0xeafaff)
            disk(x+2,13,1.8,0xeafaff)
            row(x-3,x+3,14,0x4786ff)
        }
    },
    picture("Снежинка") {
        for (i in 0..5) {
            val angle = (i+.5)*TAU/6
            val cx = cos(angle)
            val cy = sin(angle)
            line(9,8,9+(cx*8).roundToInt(),8+(cy*8).roundToInt(),0x69edff)
            for (side in listOf(-1,1)) for (r in listOf(2,5)) {
                val a = angle+side*PI/3
                line(9+(cx*r).roundToInt(),8+(cy*r).roundToInt(),
                    9+(cx*r+cos(a)*3).roundToInt(),8+(cy*r+sin(a)*3).roundToInt(),
                    if (r==5) 0xaabfff else 0x157fff)
            }
        }
        disk(9,8,1.1,0xebffff)
    },
    picture("Парусник") {
        disk(15,3,2.2,0xffbe24)
        line(9,1,9,13,0xffc589)
        for (y in 2..10) {
            row(9-y*3/4,8,y,0xe0f3ff)
            if (y>=4) row(10,10+(y-4)*5/6,y,0xff3b58)
        }
        row(9,12,1,0xff3355)
        row(1,17,12,0xff9731)
        row(3,15,13,0xff5333)
        row(4,14,14,0xa34227)
        for (x in 0..18) this[x,15+x/3%2] = if (x%3==0) 0x2580f1 else 0x10f6ed
    },
    picture("Самоцвет") {
        sprite(0,2,mapOf('b' to 0x4237e8,'p' to 0x7867ff,'t' to 0x10bbe9,
            'w' to 0xd2ffff,'l' to 0x66ecff),
            "....wwwwwwwwwww....",
            "...wlllwlllwlllt...",
            "..wlllwtlllwtlllt..",
            ".wlllwttlllttwlllt.",
            "wwwwwwwwwwwwwwwwwww",
            ".ttttwllllllltpppb.",
            "..ttttwllllltpppb..",
            "...tttwllllltppb...",
            "....tttwllltppb....",
            ".....ttwllltpb.....",
            "......ttwltpb......",
            ".......twltb.......",
            "........twb........",
            ".........w.........")
    },
    picture("Пингвин") {
        sprite(1,0,mapOf('b' to 0x3844b6,'l' to 0x488bff,'w' to 0xebf9ff,
            'p' to 0xff91b7,'y' to 0xffac20,'r' to 0xff204d),
            "......lllll......",
            "....llbbbbbll....",
            "...lbbbbbbbbbl...",
            "...lbwwwbwwwbl...",
            "..lbww.www.wwbl..",
            "..lbwwwwywwwwbl..",
            "..lbppwyyywppbl..",
            "...lwwwwwwwwwl...",
            "...rrrrrrrrrrr...",
            "..bwwwwwwwwrrwb..",
            ".bbwwwwwwwwrrwbb.",
            "bbwwwwwwwwwrrwwbb",
            "b.bwwwwwwwwwwwb.b",
            "...bwwwwwwwwwb...",
            "....bbbbbbbbb....",
            "...yyyy...yyyy...",
            "..yyyyy...yyyyy..")
    },
    picture("Закат") { sunset() },
    picture("Подарок") {
        for (s in listOf(-1,1)) {
            disk(9+s*3,3,2.6,0xffb800)
            disk(9+s*3,3,1.5,0)
            line(9,5,9+s*4,2,0xffd628)
        }
        for (y in 5..15) {
            val width = if (y<8) 8 else 7
            row(9-width,9+width,y,when (y) {
                5 -> 0xff6386
                8,15 -> 0x9f1443
                else -> 0xe31954
            })
            row(8,10,y,if (y==8) 0xe77811 else 0xffbf22)
        }
        star(4,10,0xff969c)
        this[14,12] = 0xffebb5
    }
)
