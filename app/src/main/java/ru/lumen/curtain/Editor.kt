package ru.lumen.curtain

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable fun Editor(vm: CurtainModel,link: Link,go: (Int) -> Unit) {
    var dialog by rememberSaveable { mutableStateOf("") }
    var playing by remember { mutableStateOf(false) }
    val d = vm.drawing
    val frames = d.project.frames
    val close = { dialog="" }
    var live by remember { mutableStateOf(false) }
    val target=remember(frames,vm.profile,vm.calibration.fit) { vm.calibration.adapt(frames) }
    val current=remember(d.frame,vm.profile,vm.calibration.fit) {
        d.frame.resize(vm.profile.cols,vm.profile.lines,vm.calibration.fit)
    }
    LaunchedEffect(playing,frames) {
        while (playing && frames.size>1) {
            delay(vm.drawing.frame.ms.toLong())
            vm.frame((vm.drawing.index+1)%frames.size)
        }
    }
    Line {
        Text("${d.frame.w} × ${d.frame.h}",Modifier.weight(1f),color=Muted)
        Minor("Новый",enabled=!live) {playing=false;dialog="new"}
        Minor("Мои") { go(MINE) }
        IconButton(onClick={playing=false;vm.undo()},enabled=vm.canUndo) { Icon(Icons.Default.Refresh,"Отменить действие") }
    }
    Matrix(d.frame.pixels,Modifier.widthIn(max=382.dp).fillMaxWidth(),w=d.frame.w,draw={ pos,start -> playing=false; vm.paint(pos,start) })
    Palette(vm)
    Line {
        Box(Modifier.weight(1f)) { Tabs(Tool.entries.map { it.title },vm.tool.ordinal) {vm.tool=Tool.entries[it]} }
        IconButton(onClick={playing=false;vm.clear()}) { Icon(Icons.Default.Clear,"Очистить кадр",tint=Apricot) }
    }
    LiveControl(vm,link,current.pixels,active={live=it})
    Line {
        Minor("Сохранить",Modifier.weight(1f),!vm.working) { playing=false;dialog="save" }
        if (!live) Box(Modifier.weight(1.45f)) { Send(vm,link,d.project.name,target,go) }
    }
    HorizontalDivider(color=Elevated)
    Line {
        Heading("Кадры",Modifier.weight(1f))
        Minor("＋ Копия кадра") { playing=false;vm.duplicate() }
    }
    Line {
        IconButton(onClick={playing=false;vm.frame((d.index+frames.size-1)%frames.size)},enabled=frames.size>1) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft,"Назад")
        }
        Text("${d.index+1} / ${frames.size}",fontSize=14.sp)
        IconButton(onClick={playing=false;vm.frame((d.index+1)%frames.size)},enabled=frames.size>1) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,"Вперёд")
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick={playing=!playing},enabled=frames.size>1) {
            if (playing) Text("Стоп",fontSize=13.sp) else Icon(Icons.Default.PlayArrow,"Предпросмотр")
        }
        IconButton(onClick={playing=false;vm.remove()},enabled=frames.size>1) { Icon(Icons.Default.Delete,"Удалить кадр") }
    }
    Text(d.project.name,maxLines=1,overflow=TextOverflow.Ellipsis)
    Info("${vm.calibration.label} · ${vm.calibration.fit.title}")
    if (current.w!=d.frame.w || current.h!=d.frame.h || target.size!=frames.size) {
        AnimatedSample(target,Modifier.fillMaxWidth())
        Info("На шторе · ${target.size} из ${frames.size} кадров")
    }
    if (frames.size>1) Info("Предпросмотр учитывает задержки кадров. На шторе у всех кадров одна скорость.")
    when (dialog) {
        "save" -> SaveProject(vm,d.project,close)
        "new" -> Sheet("Новый холст",close,"Создать",{
            vm.show(blankProject(vm.profile));close()
        }) {
            Info("Откроется пустая сетка ${vm.profile.dimensions}. Сохраните текущую работу, если она вам нужна.")
        }
    }
}

@Composable fun Send(vm: CurtainModel,link: Link,name: String,frames: List<Frame>,go: (Int) -> Unit,probe: Probe?=null) {
    val p = vm.profile
    var confirm by remember(p,frames,link.c2,link.busy) { mutableStateOf(false) }
    val bytes = (p.count ?: 0)*frames.size*2
    val missing = remember(p,frames,probe) { probe==null && !p.covers(frames) }
    when {
        p.mapping==null && probe==null -> Action("Задать карту адресов") { go(2) }
        missing -> Info("Часть горящих точек без адреса. Уточните карту в разделе «Проверка».",Apricot)
        bytes>BYTE_LIMIT -> Info("Нужно $bytes Б. Лимит приложения — $BYTE_LIMIT Б. Оставьте до ${BYTE_LIMIT/((p.count ?: N)*2)} кадров.",Apricot)
        !link.c2 -> Action("Подключить штору") { go(CONNECT) }
        link.busy -> Minor("Прервать и отключиться",Modifier.fillMaxWidth()) { vm.ble.disconnect() }
        else -> Action("Отправить на штору") { confirm=true }
    }
    if (confirm && link.c2 && !link.busy) Sheet("Запись в память шторы",{confirm=false},"Записать",{
        vm.ble.upload(name,p,frames.map { it.pixels },vm.speed,vm.brightness,probe)
        confirm=false
    }) {
        Info("«$name» · кадров ${frames.size} · $bytes Б\nБуфер ${p.buffer} · ${p.description}")
        Info("Профиль · ${vm.calibration.label}")
        Info("Текущая анимация в памяти шторы может быть заменена. Перед записью сохраните нужные рисунки в библиотеке.",Apricot)
        val hint = link.lamp?.countHint
        if (hint!=null && hint!=p.count) Info("EA81 сообщает возможное число ламп $hint. Выбран другой размер. Проверьте профиль.",Apricot)
        if (link.lamp?.on==false) Info("Сначала включите штору.",Apricot)
        Levels(vm)
        if (frames.size>1) Info("Скорость общая для всех кадров.")
    }
}
