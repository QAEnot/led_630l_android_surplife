package ru.lumen.curtain

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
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
import java.io.File

@Composable fun Editor(vm: CurtainModel,link: Link,go: (Int) -> Unit) {
    var dialog by rememberSaveable { mutableStateOf("") }
    var playing by remember { mutableStateOf(false) }
    val d = vm.drawing
    val frames = d.project.frames
    var title by rememberSaveable { mutableStateOf("") }
    val close = { dialog="" }
    val picker = rememberLauncherForActivityResult(OpenDocument()) { it?.let(vm::importMedia) }
    LaunchedEffect(playing,frames) {
        while (playing && frames.size>1) {
            delay(vm.drawing.frame.ms.toLong())
            vm.frame((vm.drawing.index+1)%frames.size)
        }
    }
    Line {
        Heading(d.project.name.take(20),Modifier.weight(1f))
        Minor("Библиотека · ${vm.library.size}") { dialog="library" }
    }
    Matrix(d.frame.pixels,Modifier.fillMaxWidth(),w=d.frame.w,draw={ pos,start -> playing=false; vm.paint(pos,start) })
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
        IconButton(onClick={playing=false;vm.duplicate()}) { Icon(Icons.Default.AddCircle,"Копия кадра") }
        IconButton(onClick={playing=false;vm.remove()},enabled=frames.size>1) { Icon(Icons.Default.Delete,"Удалить кадр") }
    }
    Palette(vm)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Tool.entries.forEach { tool ->
            FilterChip(selected=vm.tool==tool,onClick={vm.tool=tool},label={ Text(tool.title) })
        }
        IconButton(onClick={playing=false;vm.undo()},enabled=vm.canUndo) { Icon(Icons.Default.Refresh,"Отмена") }
        IconButton(onClick={playing=false;vm.clear()}) { Icon(Icons.Default.Clear,"Очистить",tint=Apricot) }
    }
    Line {
        Minor("Импорт",Modifier.weight(1f)) { playing=false;dialog="import" }
        Minor("Текст",Modifier.weight(1f)) { playing=false;dialog="text" }
        Minor("Сохранить",Modifier.weight(1.25f)) { title=d.project.name;dialog="save" }
    }
    val target = remember(frames,vm.profile,vm.calibration.fit) { vm.calibration.adapt(frames) }
    Info("${vm.calibration.label} · ${vm.calibration.fit.title}")
    if (target.first().w!=d.frame.w || target.first().h!=d.frame.h || target.size!=frames.size) {
        AnimatedSample(target,Modifier.fillMaxWidth())
        Info("На шторе · ${target.size} из ${frames.size} кадров")
    }
    Send(vm,link,d.project.name,target,go)
    if (frames.size>1) Info("Предпросмотр учитывает задержки кадров. На шторе все кадры идут с одной скоростью.")
    Info("Плюс создаёт копию кадра. Крестик очищает кадр, круговая стрелка отменяет последнее действие.")
    when (dialog) {
        "save" -> Sheet("Сохранить копию",close,"Сохранить",{vm.save(title);close()}) {
            OutlinedTextField(title,{title=it.take(50)},label={Text("Название")},singleLine=true)
        }
        "import" -> Sheet("Изображение или GIF",close,"Выбрать файл",{
            close()
            picker.launch(arrayOf("image/png","image/jpeg","image/gif"))
        }) {
            Info("PNG, JPEG или GIF до 16 МБ. Результат заменит кадры на холсте.")
            Toggle("Обрезать по краям",vm.options.crop) { vm.options=vm.options.copy(crop=it) }
            Info(if (vm.options.crop) "Заполнить всю сетку" else "Вписать целиком с полями")
            Toggle("Сглаживание фото",vm.options.smooth) { vm.options=vm.options.copy(smooth=it) }
            Toggle("Цвет кисти для фона",vm.options.background!=0) {
                vm.options=vm.options.copy(background=if (it) vm.color else 0)
            }
            Info("Если выключено, поля и прозрачность станут чёрными.")
        }
        "text" -> {
            var text by rememberSaveable { mutableStateOf("") }
            var scroll by rememberSaveable { mutableStateOf(true) }
            Sheet("Надпись",close,"На холст",{vm.text(text,scroll);close()}) {
                OutlinedTextField(text,{text=it.take(32)},label={Text("Текст")},singleLine=true)
                Palette(vm)
                Toggle("Бегущая строка",scroll) { scroll=it }
                Info("Текст создаст новый рисунок. Длинная строка прокручивается более крупными шагами.")
            }
        }
        "library" -> {
            var removing by remember { mutableStateOf<File?>(null) }
            Sheet("Библиотека",close,"Новый холст",{playing=false;vm.show(Project("Новый рисунок",listOf(Frame(IntArray(vm.profile.size),w=vm.profile.cols))));close()}) {
                Minor("Галерея картинок и анимаций",Modifier.fillMaxWidth()) { close();go(GALLERY_PAGE) }
                Info("Мои рисунки · ${vm.library.size}")
                vm.library.forEach { (file,project) ->
                    Line {
                        Row(Modifier.weight(1f).clickable {playing=false;vm.show(project);close()},
                            verticalAlignment=Alignment.CenterVertically) {
                            Matrix(project.frames.first().pixels,Modifier.width(58.dp),w=project.frames.first().w)
                            Spacer(Modifier.width(10.dp))
                            Text("${project.name} · ${project.frames.size}",maxLines=2,overflow=TextOverflow.Ellipsis)
                        }
                        IconButton(onClick={removing=file}) { Icon(Icons.Default.Delete,"Удалить ${project.name}") }
                    }
                }
            }
            removing?.let { file ->
                Sheet("Удалить из библиотеки?",{removing=null},"Удалить",{vm.delete(file);removing=null}) {
                    Info("Текущий холст останется без изменений.")
                }
            }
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
        missing -> Info("Часть горящих точек без адреса. Уточните карту на вкладке «Проверка».",Apricot)
        bytes>BYTE_LIMIT -> Info("Нужно $bytes Б. Лимит приложения — $BYTE_LIMIT Б. Оставьте до ${BYTE_LIMIT/((p.count ?: N)*2)} кадров.",Apricot)
        !link.c2 -> Action("Подключить штору") { go(0) }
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
