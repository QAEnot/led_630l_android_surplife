package ru.lumen.curtain

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

val Ink = Color(0xff0b1017)
val Panel = Color(0xff161e29)
val Elevated = Color(0xff222e3d)
val Mint = Color(0xff72efc2)
val Muted = Color(0xffa7b6c8)
val Apricot = Color(0xffffb488)
val White = Color(0xfff2f6fc)
val Shape = RoundedCornerShape(22.dp)
val colors = listOf(0xff0000,0xff5600,0xffcc00,0x00ff00,0x00ff90,0x00ccff,0x103fff,0x9940ff,0xff2080,0xffffff)
fun rgb(value: Int) = Color(value or 0xff000000.toInt())

class MainActivity: ComponentActivity() {
    private val vm: CurtainModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(androidx.activity.SystemBarStyle.dark(0),androidx.activity.SystemBarStyle.dark(0))
        setContent {
            MaterialTheme(colorScheme=darkColorScheme(
                background=Ink, surface=Panel, surfaceContainer=Panel, surfaceContainerHigh=Elevated,
                onBackground=White, onSurface=White, primary=Mint, onPrimary=Color(0xff05281e),
                secondaryContainer=Color(0xff204339), onSecondaryContainer=Mint,
                onSurfaceVariant=Muted,outline=Color(0xff526377),error=Apricot
            )) { App(vm) }
        }
    }
}

@Composable
private fun App(vm: CurtainModel) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val link by vm.ble.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val pages = rememberSaveableStateHolder()
    var pending by remember { mutableStateOf(false) }
    LaunchedEffect(link.busy,link.progress) {
        if (link.progress!=null) pending=true
        if (!link.busy && pending) {
            pending=false
            vm.alert(link.message)
        }
    }
    LaunchedEffect(Unit) { for (msg in vm.alerts) snackbar.showSnackbar(msg) }
    BackHandler(page != 0) { page=0 }
    val tabs = listOf("Штора" to Icons.Default.Home, "Холст" to Icons.Default.Edit,
        "Проверка" to Icons.Default.Settings, "Журнал" to Icons.AutoMirrored.Filled.List,
        "Галерея" to Icons.Default.Star)
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, bottomBar = {
        Column {
            if (vm.working) LinearProgressIndicator(Modifier.fillMaxWidth())
            link.progress?.let { LinearProgressIndicator({ it },Modifier.fillMaxWidth()) }
            NavigationBar(containerColor=Panel, tonalElevation=0.dp,windowInsets=WindowInsets.navigationBars) {
                listOf(0,GALLERY_PAGE,1,2,3).forEach { index ->
                    val item = tabs[index]
                    NavigationBarItem(selected=page==index,onClick={page=index},
                        icon={ Icon(item.second,null) },
                        label={ Text(item.first,fontSize=11.sp,maxLines=1,overflow=TextOverflow.Ellipsis) })
                }
            }
        }
    }) { insets ->
        pages.SaveableStateProvider(page) {
            Box(Modifier.fillMaxSize().padding(insets),contentAlignment=Alignment.TopCenter) {
            val scrolling = if (page==GALLERY_PAGE) Modifier else Modifier.verticalScroll(rememberScrollState())
            Column(Modifier.widthIn(max=596.dp).fillMaxSize().imePadding().then(scrolling)
                .padding(horizontal=18.dp),verticalArrangement=Arrangement.spacedBy(14.dp),
                horizontalAlignment=Alignment.CenterHorizontally) {
                Spacer(Modifier.height(2.dp))
                Row(Modifier.fillMaxWidth().widthIn(max=560.dp),verticalAlignment=Alignment.CenterVertically) {
                    if (page==0) {
                        Canvas(Modifier.size(25.dp)) {
                            repeat(9) { i -> drawCircle(listOf(Mint,Mint,Mint,Mint,Color(0xffb49aff),Color(0xffb49aff),
                                Color(0xffb49aff),Apricot,Apricot)[i],size.width*.125f,
                                Offset((i%3+.5f)*size.width/3,(i/3+.5f)*size.height/3)) }
                        }
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(if (page==0) "Светоточки" else tabs[page].first,Modifier.weight(1f),
                        fontSize=24.sp,fontWeight=FontWeight.Bold,letterSpacing=(-.6).sp)
                    val active = link.ready
                    Row(Modifier.clip(CircleShape).background(Panel).clickable { page=0 }
                        .padding(vertical=8.dp,horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).background(if (active) Mint else if (link.busy) Apricot else Muted,CircleShape))
                        Spacer(Modifier.width(7.dp))
                        Text(when { active -> "На связи"; link.busy -> "Связь…"; link.scanning -> "Поиск"; else -> "Не в сети" },
                            fontSize=12.sp,color=if (active) Mint else Muted)
                    }
                }
                if (page != 0 && (link.connected || link.selected != null)) {
                    Info(link.message,if (link.connected) Mint else Apricot)
                }
                when (page) {
                    0 -> DeviceScreen(vm,link) { page=it }
                    1 -> Editor(vm,link) { page=it }
                    2 -> Tests(vm,link) { page=it }
                    3 -> Journal(vm,link)
                    GALLERY_PAGE -> GalleryScreen(vm,link) { page=it }
                }
                if (page!=GALLERY_PAGE) Spacer(Modifier.height(6.dp))
            }
            }
        }
    }
}

@Composable fun CardBlock(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.widthIn(max=560.dp).fillMaxWidth().background(Panel,Shape).padding(16.dp),
        verticalArrangement=Arrangement.spacedBy(10.dp),content=content)
}
@Composable fun Heading(text: String,modifier: Modifier=Modifier) {
    Text(text,modifier,fontWeight=FontWeight.SemiBold,fontSize=18.sp,lineHeight=23.sp,letterSpacing=(-.3).sp)
}
@Composable fun Info(text: String,color: Color=Muted) {
    Text(text,Modifier.fillMaxWidth(),color=color,fontSize=14.sp,lineHeight=20.sp)
}
@Composable fun Action(label: String,modifier: Modifier=Modifier,enabled: Boolean=true,click: () -> Unit) {
    Button(onClick=click,enabled=enabled,modifier=modifier.fillMaxWidth().heightIn(min=50.dp),shape=RoundedCornerShape(15.dp),
        contentPadding=PaddingValues(horizontal=10.dp,vertical=10.dp)) { Text(label,fontWeight=FontWeight.Bold,fontSize=15.sp) }
}
@Composable fun Minor(label: String,modifier: Modifier=Modifier,enabled: Boolean=true,click: () -> Unit) {
    FilledTonalButton(onClick=click,enabled=enabled,modifier=modifier.heightIn(min=42.dp),
        colors=ButtonDefaults.filledTonalButtonColors(containerColor=Elevated,contentColor=White),
        shape=RoundedCornerShape(13.dp),contentPadding=PaddingValues(horizontal=12.dp,vertical=8.dp)) {
        Text(label,fontSize=14.sp)
    }
}
@Composable fun Line(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(8.dp),content=content)
}
@Composable fun Sheet(title: String, close: () -> Unit, ok: String = "Готово", accept: () -> Unit = close,
                      content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(onDismissRequest=close,title={ Heading(title) },containerColor=Panel,
        text={ Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp),content=content) },
        dismissButton={ TextButton(onClick=close) { Text("Закрыть") } },
        confirmButton={ Button(onClick=accept) { Text(ok) } })
}
@Composable fun Toggle(label: String,active: Boolean,change: (Boolean) -> Unit) {
    Line {
        Text(label,Modifier.weight(1f),fontSize=14.sp)
        Switch(checked=active,onCheckedChange=change)
    }
}
@Composable fun Choice(label: String,items: List<String>,select: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Elevated).clickable { open=true }
            .padding(13.dp),verticalAlignment=Alignment.CenterVertically) {
            Text(label,Modifier.weight(1f),fontWeight=FontWeight.Medium,maxLines=2,overflow=TextOverflow.Ellipsis)
            Icon(Icons.Default.KeyboardArrowDown,null)
        }
        DropdownMenu(expanded=open,onDismissRequest={open=false},modifier=Modifier.heightIn(max=360.dp)) {
            items.forEachIndexed { i,name -> DropdownMenuItem(text={ Text(name) },onClick={select(i); open=false}) }
        }
    }
}
@Composable fun Palette(vm: CurtainModel) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        colors.forEach { c ->
            Box(Modifier.weight(1f).aspectRatio(1f).clip(CircleShape).clickable { vm.color=c; vm.tool=Tool.PEN }
                .then(if (vm.color==c) Modifier.border(2.dp,White,CircleShape) else Modifier)
                .padding(4.dp).background(rgb(c),CircleShape))
        }
    }
}
@Composable fun Levels(vm: CurtainModel) {
    listOf("Яркость" to vm.brightness,"Скорость" to vm.speed).forEachIndexed { i,(name,value) ->
        Line {
            Text(name,Modifier.width(74.dp),fontSize=14.sp)
            Slider(value.toFloat(),{ if (i==0) vm.brightness=it.toInt() else vm.speed=it.toInt() },
                Modifier.weight(1f),valueRange=1f..100f)
            Text("$value",fontSize=14.sp,color=Mint)
        }
    }
}

@Composable fun Matrix(pixels: Pixels,modifier: Modifier=Modifier, selected: Int?=null, glow: Boolean=false, w: Int=W,
                       draw: ((Int,Boolean) -> Unit)?=null) {
    val h = pixels.size/w
    val handler by rememberUpdatedState(draw)
    val hit = if (draw==null) Modifier else Modifier.pointerInput(w,h) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed=false)
            down.consume()
            fun index(pos: Offset) = (pos.y*h/size.height).toInt().coerceIn(0,h-1)*w +
                (pos.x*w/size.width).toInt().coerceIn(0,w-1)
            var last = index(down.position)
            handler?.invoke(last,true)
            do {
                val event = awaitPointerEvent()
                val move = event.changes.firstOrNull { it.id==down.id } ?: break
                val i = index(move.position)
                if (i!=last) { handler?.invoke(i,false); last=i }
                move.consume()
            } while (move.pressed)
        }
    }
    Canvas(modifier.aspectRatio((w.toFloat()/h).coerceIn(.75f,2.4f)).clip(RoundedCornerShape(8.dp))
        .background(if (glow) Brush.verticalGradient(listOf(Color(0xff0e1526),Color(0xff21172f),Ink))
            else Brush.verticalGradient(listOf(Ink,Ink))).then(hit)) {
        val u = size.width/w
        val v = size.height/h
        val pitch = minOf(u,v)
        pixels.forEachIndexed { i,c ->
            val x = (i%w+.5f)*u
            val y = (i/w+.5f)*v
            if (glow && c != 0) drawCircle(rgb(c).copy(alpha=.12f),pitch*.78f,Offset(x,y))
            if (glow) drawCircle(if (c==0) Color(0xff253043) else rgb(c),pitch*.345f,Offset(x,y))
            else drawRoundRect(if (c==0) Color(0xff253040) else rgb(c),
                Offset(x-u*.43f,y-v*.43f),Size(.86f*u,.86f*v),CornerRadius(u*.14f))
        }
        if (selected!=null) {
            val center = Offset((selected%w+.5f)*u,(selected/w+.5f)*v)
            drawCircle(White,pitch*.72f,center,style=androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
        }
    }
}
@Composable fun AnimatedSample(frames: List<Frame>,modifier: Modifier) {
    var i by remember(frames) { mutableIntStateOf(0) }
    LaunchedEffect(frames) {
        if (frames.size>1) while (true) { delay(frames[i].ms.toLong()); i=(i+1)%frames.size }
    }
    Matrix(frames[i].pixels,modifier,glow=true,w=frames[i].w)
}
