package ru.lumen.curtain

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

const val GALLERY_PAGE = 4

@Composable fun GalleryScreen(vm: CurtainModel,link: Link,go: (Int) -> Unit) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val items = when (filter) {
        1 -> Gallery.pictures
        2 -> Gallery.animations
        3 -> Gallery.music
        else -> Gallery.all + Gallery.music
    }
    val grid = key(filter) { rememberLazyGridState() }
    val index = items.indexOfFirst { it.name==selected }
    if (index>=0) {
        BackHandler { selected=null }
        key(selected) {
            ScenePreview(vm,link,items[index],go,{ selected=null }) { offset ->
                selected = items[(index+offset+items.size)%items.size].name
            }
        }
        return
    }

    Line {
        Box(Modifier.weight(1f)) { ProfileChoice(vm) }
        Minor("Настроить") { go(2) }
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Panel)
        .padding(4.dp).selectableGroup()) {
        listOf("Все","Картинки","Анимации","Музыка").forEachIndexed { i,title ->
            val active = i==filter
            Box(Modifier.weight(if (i==0) .58f else 1f).clip(RoundedCornerShape(12.dp))
                .background(if (active) Mint else Color.Transparent)
                .selectable(active,role=Role.Tab) { filter=i }.heightIn(min=41.dp),
                contentAlignment=Alignment.Center) {
                Text(title,color=if (active) Ink else Muted,fontWeight=FontWeight.SemiBold,fontSize=13.sp)
            }
        }
    }
    LazyVerticalGrid(columns=GridCells.Fixed(2),state=grid,
        contentPadding=PaddingValues(bottom=18.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        items(items,key={it.name}) { project -> Tile(project,vm.calibration) { selected=project.name } }
    }
}

@Composable private fun Tile(project: Project,calibration: Calibration,open: () -> Unit) {
    val animated = project.frames.size>1
    val cover = remember(project,calibration.map,calibration.fit) {
        calibration.adapt(project.copy(frames=project.frames.take(1)).sprite().frames).first()
    }
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Panel).clickable(
        role=Role.Button, onClickLabel=if (animated) "Посмотреть анимацию" else "Открыть картинку",onClick=open)) {

        Canvas(Modifier.fillMaxWidth().padding(7.dp).aspectRatio(1.24f).clip(RoundedCornerShape(13.dp))
            .background(Color(0xff0a0e19))) {
            val pitch = minOf(size.width/(cover.w+2),size.height/(cover.h+2))
            for (y in 0 until cover.h) for (x in 0 until cover.w) {
                val point = Offset(size.width/2+(x+.5f-cover.w/2f)*pitch,size.height/2+(y+.5f-cover.h/2f)*pitch)
                val c = cover.pixels[y*cover.w+x]
                if (c!=0) drawCircle(rgb(c).copy(alpha=.13f),pitch*.81f,point)
                drawCircle(if (c==0) Color(0xff20293a) else rgb(c),pitch*(if (c==0) .23f else .405f),point)
            }
        }
        Row(Modifier.fillMaxWidth().padding(start=12.dp,end=10.dp,bottom=11.dp,top=2.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Text(project.name,Modifier.weight(1f),fontSize=14.sp,fontWeight=FontWeight.SemiBold,
                maxLines=1,overflow=TextOverflow.Ellipsis)
            if (animated) Icon(Icons.Default.PlayArrow,"Анимация",Modifier.size(19.dp),tint=Mint)
        }
    }
}

@Composable private fun ScenePreview(vm: CurtainModel,link: Link,project: Project,go: (Int) -> Unit,
                                     close: () -> Unit,advance: (Int) -> Unit) {
    val visual = Visual.entries.find { it.title==project.name }
    var listening by remember { mutableStateOf(false) }
    val clip = visual?.let { vm.musicClips[it] }
    val original = remember(project,clip) { (clip ?: project).sprite() }
    val frames = remember(original,vm.profile,vm.calibration.fit) { vm.calibration.adapt(original.frames) }
    var playing by rememberSaveable { mutableStateOf(frames.size>1) }
    var cursor by rememberSaveable { mutableIntStateOf(0) }
    val index = cursor.coerceIn(frames.indices)
    LaunchedEffect(playing,frames,listening) {
        while (playing && !listening) {
            delay(frames[cursor.coerceIn(frames.indices)].ms.toLong())
            cursor=(cursor+1)%frames.size
        }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom=18.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Line {
            TextButton(onClick=close) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack,null)
                Spacer(Modifier.width(6.dp))
                Text("К списку")
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick={advance(-1)}) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft,"Назад") }
            IconButton(onClick={advance(1)}) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,"Дальше") }
        }
        if (listening && visual!=null) {
            Heading(visual.title)
            Microphone(vm,visual,true,{listening=it}) { vm.musicClips[visual]=it;cursor=0;playing=true }
            return@Column
        }
        CardBlock {
            Line {
                Heading(original.name,Modifier.weight(1f))
                if (frames.size>1) Minor(if (playing) "Пауза" else "Пуск") { playing=!playing }
            }
            Matrix(frames[index].pixels,Modifier.fillMaxWidth(),glow=true,w=frames[index].w)
            if (frames.size>1) {
                Line {
                    Text("Кадр ${index+1} / ${frames.size}",color=Mint,fontSize=14.sp)
                    Slider(index.toFloat(),{playing=false;cursor=it.toInt()},modifier=Modifier.weight(1f),
                        valueRange=0f..frames.lastIndex.toFloat(),steps=frames.size-2)
                }
            }
            Info("${vm.calibration.label} · ${vm.calibration.fit.title}")
            if (frames.size<original.frames.size) Info("Для буфера отобрано ${frames.size} из ${original.frames.size} кадров.")
        }
        if (visual!=null) {
            Microphone(vm,visual,false,{listening=it}) { vm.musicClips[visual]=it }
            if (clip!=null) Minor("Вернуть демо") { vm.musicClips.remove(visual);cursor=0 }
        }
        Send(vm,link,original.name,frames,go)
        Minor("На холст",Modifier.fillMaxWidth(),!vm.working) {
            vm.show(original)
            vm.frame(index*original.frames.size/frames.size)
            go(1)
        }
        Info("На холсте можно изменить рисунок и сохранить свою копию. Исходник останется в галерее.")
    }
}
