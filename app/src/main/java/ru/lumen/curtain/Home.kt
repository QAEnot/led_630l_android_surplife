package ru.lumen.curtain

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

const val MUSIC_PAGE=5
const val MORE=6
const val TEXT_PAGE=7
const val CONNECT=8
const val REMOTE=9
const val ASSISTANTS=10
const val PICTURES=11
const val ANIMATIONS=12
const val MINE=13
const val MARQUEE=14

@Composable fun NavIcon(id: Int) {
    val ink=LocalContentColor.current
    if (id==GALLERY_PAGE || id==MUSIC_PAGE) {
        Canvas(Modifier.size(24.dp)) {
            val u=size.width/24
            if (id==GALLERY_PAGE) repeat(4) {
                drawRoundRect(ink,Offset((2+it%2*11)*u,(2+it/2*11)*u),Size(9*u,9*u),CornerRadius(2*u))
            } else listOf(4,12,20,10,6).forEachIndexed { i,h ->
                drawLine(ink,Offset((3+4.5f*i)*u,(12-h/2)*u),Offset((3+4.5f*i)*u,(12+h/2)*u),2.6f*u,StrokeCap.Round)
            }
        }
    } else Icon(when(id) { 0 -> Icons.Default.Home; 1 -> Icons.Default.Edit; else -> Icons.Default.Settings },null)
}

@Composable fun MenuRow(label:String,detail:String,modifier:Modifier=Modifier,icon:@Composable () -> Unit,click:()->Unit) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel).clickable(role=Role.Button,onClick=click)
        .padding(horizontal=14.dp,vertical=13.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(40.dp).background(Elevated,CircleShape),contentAlignment=Alignment.Center) { icon() }
        Column(Modifier.weight(1f)) {
            Text(label,fontWeight=FontWeight.SemiBold,fontSize=16.sp)
            Text(detail,color=Muted,fontSize=13.sp,lineHeight=18.sp)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,null,tint=Muted)
    }
}

@Composable fun Home(vm:CurtainModel,link:Link,go:(Int)->Unit,preview:(String)->Unit) {
    val add=importAction(vm) { go(MINE) }
    val featured=remember { listOf("Пульс","Сияние","Ночной город","Аквариум").map { name ->
        Gallery.animations.first { it.name==name }.sprite()
    } }
    val pager=rememberPagerState { featured.size }
    HorizontalPager(pager,pageSpacing=12.dp,modifier=Modifier.fillMaxWidth().clip(Shape)) { index ->
        val project=featured[index]
        val accent=listOf(0xffff6da5,0xff51efd2,0xffaf92ff,0xff5ebaff)[index].let { Color(it) }
        Box(Modifier.fillMaxWidth().heightIn(min=182.dp).clip(Shape)
            .background(Brush.linearGradient(listOf(Panel,accent.copy(alpha=.20f),Panel)))
            .clickable(role=Role.Button,onClickLabel="Открыть анимацию") { preview(project.name) }) {
            val frames=remember(project,vm.profile,vm.calibration.fit) { vm.calibration.adapt(project.frames) }
            var i by remember(frames) { mutableIntStateOf(0) }
            LaunchedEffect(frames,index==pager.currentPage) {
                if (index==pager.currentPage) while(true) { delay(frames[i].ms.toLong()); i=(i+1)%frames.size }
            }
            val frame=frames[i]
            Canvas(Modifier.matchParentSize()) {
                val center=Offset(size.width*.738f,size.height*.48f)
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha=.21f),Color.Transparent),center,size.height*.68f),
                    size.height*.68f,center)
                val u=minOf(size.width*.47f/frame.w,size.height*.83f/frame.h)
                frame.pixels.forEachIndexed { pos,c ->
                    val pt=center+Offset((pos%frame.w+.5f-frame.w/2f)*u,(pos/frame.w+.5f-frame.h/2f)*u)
                    if(c!=0) {
                        drawCircle(rgb(c).copy(alpha=.19f),u*.95f,pt)
                        drawCircle(rgb(c),u*.39f,pt)
                        drawCircle(White.copy(alpha=.38f),u*.17f,pt)
                    } else drawCircle(White.copy(alpha=.13f),u*.19f,pt)
                }
            }
            Column(Modifier.padding(start=19.dp,top=19.dp,end=19.dp,bottom=32.dp).fillMaxWidth(.49f),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                Text("АНИМАЦИЯ",color=accent,fontSize=11.sp,fontWeight=FontWeight.Bold,letterSpacing=1.5.sp)
                Text(project.name,fontWeight=FontWeight.Bold,fontSize=26.sp,lineHeight=28.sp,letterSpacing=(-.6).sp)
                Row(Modifier.background(White,CircleShape).padding(horizontal=12.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically) {
                    Icon(Icons.Default.PlayArrow,null,Modifier.size(18.dp),tint=Ink)
                    Text("Смотреть",fontWeight=FontWeight.Bold,fontSize=13.sp,color=Ink)
                }
            }
            Row(Modifier.align(Alignment.BottomStart).padding(start=20.dp,bottom=15.dp),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                repeat(featured.size) { n -> Box(Modifier.size(if (n==index) 17.dp else 5.dp,5.dp)
                    .background(if(n==index) White else White.copy(alpha=.25f),CircleShape)) }
            }
        }
    }
    if (link.c2) {
        Line {
            Minor("Вкл",Modifier.weight(1f),!link.busy) { vm.ble.control(C2.power(true)) }
            Minor("Выкл",Modifier.weight(1f),!link.busy) { vm.ble.control(C2.power(false)) }
            Action("Пульт",Modifier.weight(1.35f)) { go(REMOTE) }
        }
    } else Action(when {
        link.connected -> "Подключение…"
        link.remembered!=null -> "Подключить снова"
        else -> "Подключить штору"
    }) { go(CONNECT) }
    Line {
        Heading("Что показать",Modifier.weight(1f))
        TextButton(onClick={go(2)}) { Text(vm.profile.dimensions,color=Muted); Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,null,tint=Muted) }
    }
    val tiles=listOf(PICTURES to "Картинки",ANIMATIONS to "Анимации",MUSIC_PAGE to "Эквалайзер",
        TEXT_PAGE to "Текст",MARQUEE to "Бегущая строка",1 to "Рисовать")
    tiles.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            row.forEach { (id,title) ->
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(19.dp)).background(Panel)
                    .clickable(role=Role.Button) { go(id) }.padding(horizontal=3.dp,vertical=12.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(7.dp)) {
                    PixelIcon(id)
                    Text(title,fontSize=13.sp,lineHeight=16.sp,fontWeight=FontWeight.Medium,
                        textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
    MenuRow("Мои работы",if (vm.library.isEmpty()) "Рисунки, фото и GIF" else "Сохранено · ${vm.library.size}",
        icon={Icon(Icons.Default.Favorite,null,tint=Color(0xffff86b7))}) { go(MINE) }
    Minor("＋   Добавить фото или GIF",Modifier.fillMaxWidth(),!vm.working,add)
}

@Composable private fun PixelIcon(id:Int) {
    val art=remember(id) {
        when(id) {
            PICTURES -> listOf("...........","..yy.......","..yy...a...","......aaa..","..b..aaaaa.",
                ".bbbaaaaaaa","bbbbbbbbbbb","...........")
            ANIMATIONS -> listOf("...p.......","...ppp.....","...ppppr...","...ppprrr..",
                "...pprrrr..","...prrr....","...rr......","...........")
            MUSIC_PAGE -> listOf(".....p.....",".....p...r.","...l.p...r.",".b.l.p.r.r.",".b.l.p.r.r.",
                ".a.b.l.p.r.",".a.b.l.p.r.",".a.b.l.p.r.")
            TEXT_PAGE -> listOf("..yy.......",".y..y......","y....y.rrr.","y....y....r",
                "yyyyyy.rrrr","y....yr...r","y....y.rrrr","...........")
            MARQUEE -> listOf("...........","...l....l..","..l....l...",".llllllllll",
                "..l....l...","...l....l..","...........","...........")
            else -> listOf(".......aa..","......aaaa.",".....b.aa..","....bbb....","...bbb.....",
                "..bbb......",".ybb.......",".yy........")
        }
    }
    Canvas(Modifier.size(50.dp,38.dp)) {
        val u=size.width/11
        art.forEachIndexed { y,row -> row.forEachIndexed { x,key ->
            val color=when(key) {
                'p' -> 0xffff67b0; 'r' -> 0xffff9370; 'l' -> 0xffb899ff
                'a' -> 0xff64efcd; 'b' -> 0xff5eacff; 'y' -> 0xffffd260; else -> null
            }
            if (color!=null) drawRoundRect(Color(color),Offset(x*u,y*u),Size(u*.85f,u*.85f),CornerRadius(.21f*u))
        } }
    }
}

@Composable fun SettingsScreen(vm:CurtainModel,link:Link,go:(Int)->Unit,details:()->Unit) {
    var configure by rememberSaveable { mutableStateOf(false) }
    MenuRow("Штора",link.selected?.name ?: link.remembered?.name ?: "Поиск по Bluetooth",
        icon={Icon(Icons.Default.Home,null,tint=Mint)}) {
        if(link.connected || link.remembered!=null) details() else go(CONNECT)
    }
    CardBlock {
        Line {
            Heading("Калибровка",Modifier.weight(1f))
            TextButton(onClick={configure=true}) { Text("Настроить") }
        }
        ProfileChoice(vm)
        Info("${vm.calibration.fit.title} · яркость ${vm.brightness}% · скорость ${vm.speed}")
        Minor("Проверить расположение огней",Modifier.fillMaxWidth()) { go(2) }
    }
    MenuRow("Умный дом","Алиса и Маруся",icon={NavIcon(MUSIC_PAGE)}) { go(ASSISTANTS) }
    MenuRow("Журнал","Диагностика и экспорт",icon={Icon(Icons.Default.Info,null,tint=Muted)}) { go(3) }
    Text("Светоточки   ·   ${BuildConfig.VERSION_NAME}",color=Muted,fontSize=13.sp)
    if (configure) CalibrationDialog(vm) { configure=false }
}
