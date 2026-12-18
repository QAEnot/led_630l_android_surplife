package ru.lumen.curtain

import kotlin.math.*

private fun Scene.pulse(t: Double) {
    // Two beats per cycle. Keep the centre of expansion fixed.
    val beat = ((1+cos(t))*.5).pow(6)+.54*((1+cos(t-1.9))*.5).pow(10)
    val scale = .69+.31*beat
    fill { x,y ->
        val u = 9+((x-9)/scale).roundToInt()
        val v = 8+((y-8)/scale).roundToInt()
        when {
            !inHeart(u,v) -> 0
            !inHeart(u-1,v) || !inHeart(u+1,v) || !inHeart(u,v+1) || !inHeart(u,v-1) ->
                mixColor(0xe43493,0xffbbd0,beat)
            else -> mixColor(0x9d0343,0xff2158,beat*.8+.19*(1-y/16.0))
        }
    }
}

private fun Scene.firework(cx: Int, cy: Int, age: Int, color: Int) {
    if (age<5) {
        val y = 16-(16-cy)*age/5
        line(cx,y,cx,y+3,0xc8531c)
        this[cx,y] = 0xffdb69
    } else {
        val f = (age-5)/10.0
        for (i in 0..15) {
            val a = TAU*i/16
            val radius = if (i%2==0) 7.0 else 4.7
            for (j in 2 downTo 0) {
                val r = radius*sqrt(max(0.0,f-j*.07))
                val x = cx+(cos(a)*r).roundToInt()
                val y = cy+(sin(a)*r+f*f*4).roundToInt()
                val light = mixColor(0xffebad,color,f*2.7)
                this[x,y] = mixColor(0,light,(1.0-f.pow(4))*(1-.24*j))
            }
        }
    }
}

private fun Scene.aurora(t: Double) {
    fill { x,y ->
        val wave = 7 + 2.4*sin(t+x*.36) + sin(x*.78-t*2)
        val height = 6 + 2.6*cos(t*2+x*.53)
        val band = 1-(wave-y)/height
        val color = mixColor(0x23ffa1,0x9b54ff,(sin(t+.42*x)+1)*.5)
        when {
            y >= 13 + (sin(.58*x)*2).roundToInt() + x%2 -> 0x27287b
            y >= 12 + cos(.55*x)*2 -> 0x3351ba
            band in 0.0..1.0 -> mixColor(0x13215e,color,sqrt(band))
            else -> 0
        }
    }
    for (x in listOf(2,7,10,16)) this[x,x%3] = 0x9bb7ff
}

private fun Scene.aquarium(i: Int,t: Double) {
    for (x in listOf(1,3,15,17)) for (y in 0..(2+x%4)) {
        this[x+sin(t+y*.85+x).roundToInt(),16-y] = if (y%2==0) 0x009d89 else 0x22daa0
    }
    for (b in 0..6) {
        val y = (b*7+16-i%16)%16
        this[(b*11+15)%19,y] = mixColor(0x0062b3,0x8cfcff,1-y/16.0)
    }
    val cx = 10+(cos(t)*2).roundToInt()
    val cy = 8+sin(t*2).roundToInt()
    for (x in 0..4) {
        val h = (4-x)*(1+.18*sin(4*t))
        line(cx-8+x,cy-h.roundToInt(),cx-8+x,cy+h.roundToInt(),if (x<1) 0xff3054 else 0xff7800)
    }
    for (y in -3..3) {
        val w = (5*sqrt(1-y*y/13.0)).roundToInt()
        for (x in -w..w) this[cx+x,cy+y] = when {
            x==-2 || x==1 -> 0xffecb2
            y<1 -> 0xff9434
            else -> 0xf64a2c
        }
    }
    this[cx+3,cy-1] = 0
    this[cx+3,cy-2] = 0xffffff
}

private fun Scene.rocket(i: Int,t: Double) {
    for (s in 0..11) {
        val x = (s*5+2)%19
        val y = (s*11+i)%17
        this[x,y] = if (s%3==0) 0xffb3f6 else 0x5f84ff
    }
    val x = 9+(sin(t)*2).roundToInt()
    val y = 1+cos(t*2).roundToInt()
    sprite(x-4,y,mapOf('w' to 0xd3edff,'r' to 0xff2449,'b' to 0x3441bb,
        'c' to 0x31e9ff,'g' to 0x7495e3),
        "....r....",
        "...rrr...",
        "..rrrrr..",
        "..wwwgg..",
        "..wbbbg..",
        "..wbcbg..",
        "..wbbbg..",
        ".rwwwggr.",
        "rrwwwggrr",
        "rrgggggrr",
        "r..bbb..r")
    for (dx in -1..1) {
        line(x+dx,y+11,x+dx,y+13+sin(5*t+dx).roundToInt()-abs(dx),0xff5414)
        this[x+dx,y+11] = 0xffff67
    }
}

internal fun loops() = listOf(
    loop("Салют",30,100) { i,t ->
        for (s in 0..8) this[(s*7+2)%19,(s*13+1)%17] =
            mixColor(0x392e85,0xcac1ff,(1+cos(t*3+s))/2)
        firework(5,5,(i+10)%15,if (i in 5..19) 0xff8832 else 0xff2071)
        firework(13,9,(i+7)%15,if (i in 8..22) 0xf577ff else 0x17edff)
    },
    loop("Пульс",24,90) { _,t -> pulse(t+.53) },
    loop("Сияние",32,135) { _,t -> aurora(t) },
    loop("Снегопад",34,140) { i,t ->
        for (s in 0..21) {
            val x = (s*7+1)%19
            val y = (s*13+if (s%2==0) i else i/2)%17
            this[x+sin(t*2+s).roundToInt(),y] = if (s%2==0) 0xc3ebff else 0x497cf8
        }
        tree(i*4/34)
    },
    loop("Аквариум",32,125) { i,t -> aquarium(i,t) },
    loop("Звездопад",24,115) { i,_ ->
        for (j in 0..12) this[(j*7)%19,(j*11)%17] = 0x5c4688
        for (s in 0..3) {
            val k = (i+s*6)%24
            val x = 20-k
            val y = (intArrayOf(2,-4,6,-1)[s]+k*.58).roundToInt()
            for (p in 7 downTo 1) {
                this[x+p,y-(p*.58).roundToInt()] = mixColor(0,if (s%2==0) 0x27daff else 0xff753b,1-p*.12)
            }
            star(x,y,if (s%2==0) 0x8ddaff else 0xffc028)
        }
    },
    loop("Любопытный кот",28,135) { i,t ->
        cat(i==6 || i==22,when (i) { in 7..14 -> 1; in 16..21 -> -1; else -> 0 })
        val blush = mixColor(0xff55ad,0xffb492,(cos(t*3)+1)/2)
        this[1,10] = blush
        this[17,10] = blush
        val x = 9+(8*sin(t)).roundToInt()
        star(x,1,0xffce36)
    },
    loop("Огонь",24,105) { i,t ->
        val flames = intArrayOf(0x860528,0xf91c14,0xff6606,0xffc322,0xfff897)
        for (x in 0..18) {
            val h = max(0.0,12.0-abs(x-9)*1.5+sin(t*2+x)*2.5+sin(t*3-x*.4))
            for (y in 0..15) if (y<h) this[x,16-y] = flames[((1-y/h)*4.8).toInt()]
        }
        for (p in 0..6) {
            val y = 12-(p*7+i)%12
            this[3+p*2+sin(t+p).roundToInt(),y] = mixColor(0xf12022,0xffec66,y/12.0)
        }
    },
    loop("Полёт бабочки",20,110) { _,t ->
        butterfly(.74+.26*cos(2*t),sin(t).roundToInt())
        for (x in listOf(1,5,14,17)) this[x,15+x%2] = mixColor(0x154567,0x24eeac,.5+.5*cos(t+x))
    },
    loop("Неоновый дождь",17,110) { i,_ ->
        for (x in 0..18 step 2) {
            val y = (x*x*7+i*(1+(x/2)%2))%17
            for (d in 0..6) {
                val c = if (x%4==0) 0x18ffa0 else 0x23bcff
                this[x,(y-d+17)%17] = if (d==0) 0xc2ffe8 else mixColor(0,c,(1-d*.135).pow(2))
            }
        }
    },
    loop("На орбиту",34,100) { i,t -> rocket(i,t) },
    loop("Спектр",24,115) { _,t ->
        val bars = intArrayOf(0xff1739,0xff6a00,0xffc700,0x65ef25,0x00f974,0x00dffa,0x3481ff,0xa34bff,0xff36ca)
        bars.forEachIndexed { x,color ->
            val h = (8+4.4*cos(t*2-x*.87)+2.5*sin(t*3+x*1.6)).roundToInt()
            for (y in 0 until h) row(2*x,2*x+1,16-y,mixColor(0,color,1-y*.041))
            row(2*x,2*x+1,15-h,0xf2eeff)
        }
    },
    loop("Волны",24,130) { _,t ->
        disk(13,4,3.2,0xffaa44)
        row(11,15,5,0xff662c)
        for (x in 0..18) for (j in 0..2) {
            val y = 8+3*j+(1.5*sin(.52*x+t*(if (j==1) -1 else 1)+j)).roundToInt()
            val crest = when (j) { 0 -> 0x1870ce; 1 -> 0x17c4eb; else -> 0x57fcd8 }
            for (dy in 0..2) this[x,y+dy] = mixColor(crest,0x151580,dy*.42)
        }
        line(1,2,3,3,0xe8edff)
        line(3,3,5,2,0xe8edff)
    },
    loop("Сердцепад",24,125) { i,_ ->
        for (k in 0..3) {
            val x = intArrayOf(1,12,5,11)[k]
            val y = (i+k*6+5)%24-5
            val c = intArrayOf(0xff285f,0xee4bff,0xc336fd,0xff792e)[k]
            sprite(x,y,mapOf('p' to c,'l' to 0xffcbdb),
                ".pp.pp.","plppppp","ppppppp",".ppppp.","..ppp..","...p...")
        }
    },
    loop("Ночной город",32,160) { i,t ->
        disk(13,4,3.8,0xffba39)
        disk(14,3,3.1,0)
        for (x in listOf(1,4,7,10,17)) this[x,x%3] = mixColor(0x233d83,0x98fdfd,.5+.5*sin(t*2+x))
        for (x in 0..18) {
            val top = intArrayOf(8,5,9,11,7)[x/4]
            for (y in top..16) {
                this[x,y] = when {
                    x%4==3 -> 0
                    y==top -> 0x8e5dff
                    y%2==1 && x%2==0 && (11*x+y+i/4)%8<4 -> 0xffad48
                    else -> 0x252576
                }
            }
        }
        this[5,4] = mixColor(0x941039,0xff6c66,.5+.5*cos(4*t))
        this[5,3] = 0xf83361
    },
    loop("Вихрь",32,100) { _,t ->
        fill { x,y ->
            val dx = x-9.0
            val dy = y-8.0
            val r = hypot(dx,dy)
            val a = atan2(dy,dx)-t+.49*r
            val stripe = .5+.5*cos(3*a)
            if (r>8.5 || stripe<.17) 0 else mixColor(0,mixColor(0x19ecff,0xff17ca,.5+.5*cos(a)),
                stripe*(1-r*.012))
        }
    }
)
