package ru.lumen.curtain

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

@Composable fun Tests(vm: CurtainModel,link: Link,go: (Int) -> Unit) {
    val p = vm.profile
    val w = p.cols
    val h = p.lines
    var kind by rememberSaveable { mutableStateOf(Pattern.ROW) }
    var cursor by rememberSaveable(w,h) { mutableIntStateOf(h/2*w+(w-1)/2) }
    val pos = cursor.coerceIn(0,p.size-1)
    var configure by rememberSaveable { mutableStateOf(false) }
    var observation by rememberSaveable { mutableStateOf("") }
    var raw by rememberSaveable { mutableStateOf("0") }
    var bind by remember { mutableStateOf(false) }
    val number = raw.toIntOrNull()?.takeIf { it in 0 until (p.count ?: 0) }
    val probe = when (kind) {
        Pattern.RAW -> if (number==null) null else Probe(requireNotNull(p.count),number)
        Pattern.CODE -> p.count?.let { Probe(it) }
        else -> null
    }
    val frames = remember(kind,pos,p,probe) {
        val sample = when (kind) {
            Pattern.RAW,Pattern.CODE -> probe?.preview(p) ?: listOf(IntArray(p.size))
            else -> pattern(kind,pos,w,h)
        }
        sample.map { Frame(it,850,w) }
    }
    var index by remember(frames) { mutableIntStateOf(0) }
    var playing by remember(frames) { mutableStateOf(false) }
    LaunchedEffect(playing,frames) {
        while (playing) { delay(850); index=(index+1)%frames.size }
    }
    val address = p.mapping?.get(pos)
    val coords = "x=${pos%w}, y=${pos/w}"
    val test = kind.title+when (kind) {
        Pattern.ROW -> " y=${pos/w}"
        Pattern.COLUMN -> " x=${pos%w}"
        Pattern.DOT -> " $coords · адрес ${address ?: "?"}"
        Pattern.RAW -> " №$raw"
        else -> ""
    }
    CardBlock {
        Line {
            Heading("Калибровка",Modifier.weight(1f))
            Minor("Настроить") { configure=true }
        }
        ProfileChoice(vm)
        Info("Штора ${p.dimensions}   →   буфер ${p.buffer}")
        LinearProgressIndicator({p.verified.size.toFloat()/p.size},Modifier.fillMaxWidth())
        Info("${p.description} · ${p.verified.size} из ${p.size}",if (p.verified.size==p.size) Mint else Apricot)
        if (p.mapping!=null) Info(if (p.custom) "Своя таблица · известно ${p.mapping.count { it!=null }} из ${p.size}" else
            listOfNotNull(if (p.rows) "По строкам" else "По столбцам",if (p.snake) "змейка" else null,
                if (p.flipX) "отражение X" else null,if (p.flipY) "отражение Y" else null).joinToString(" · "))
        link.lamp?.countHint?.let { Info("EA81 · возможное число ламп $it. Размер автоматически не меняется.") }
    }
    Choice(test,Pattern.entries.map { it.title }) {
        kind=Pattern.entries[it]
        if (kind==Pattern.ROW) cursor=h/2*w+pos%w
        if (kind==Pattern.DOT || kind==Pattern.RAW) cursor=0
    }
    if (kind==Pattern.RAW && p.count!=null) {
        OutlinedTextField(raw,{raw=it.filter(Char::isDigit).take(4)},Modifier.fillMaxWidth(),
            label={Text("Адрес 0…${p.count-1}")},singleLine=true,isError=number==null,
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
    }
    if (kind==Pattern.RAW || kind==Pattern.CODE)
        Info("Тест обращается к буферу напрямую. На экране видны только позиции из текущей карты.")
    Matrix(frames[index].pixels,Modifier.fillMaxWidth(),pos.takeIf { kind==Pattern.DOT || kind==Pattern.RAW },w=w) { i,_ -> cursor=i }
    if (frames.size>1) Line {
        Minor(if (playing) "Стоп" else "Смотреть") { playing=!playing }
        Text("Кадр ${index+1} / ${frames.size}",Modifier.weight(1f))
        IconButton(onClick={ playing=false;index=(index+1)%frames.size }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,"Следующий") }
    }
    if (kind==Pattern.CODE) Info("Красный начинает цикл. Затем зелёный — 1, синий — 0. С младшего бита передаётся адрес плюс один. Запишите цикл на видео с низкой скоростью.")
    if (kind==Pattern.CORNERS) Info("Сверху красный и зелёный, снизу синий и жёлтый. Порядок слева направо.")
    if (kind in listOf(Pattern.DOT,Pattern.ROW,Pattern.COLUMN)) {
        Info("Коснитесь сетки для выбора. Отсчёт от 0 слева сверху.")
        Line {
            Minor("−") { cursor=moveSelection(kind,pos,-1,p) }
            Text("$coords  →  ${address ?: "?"}",Modifier.weight(1f))
            Minor("+") { cursor=moveSelection(kind,pos,1,p) }
        }
    }
    if (p.count == null || p.mapping==null && probe==null) Action("Задать карту адресов") { configure=true }
    else if (kind==Pattern.RAW && number==null) Info("Введите адрес в пределах буфера",Apricot)
    else Send(vm,link,test,frames,go,probe)
    if (kind==Pattern.RAW && number!=null) {
        CardBlock {
            Heading("Фактическая позиция")
            Info("Если загорелась ровно одна лампа, выберите её на сетке. Кольцо отмечает выбранную точку. Дубли и пропуски опишите ниже.")
            Minor("Привязать №$number к $coords",Modifier.fillMaxWidth()) { bind=true }
        }
        if (bind) Sheet("Подтвердить точку?",{bind=false},"Привязать",{
            vm.change(p.assign(pos,number))
            vm.observe(test,"Подтверждена лампа $coords для адреса $number")
            bind=false
        }) {
            Info("Адрес $number будет отмечен как проверенный для $coords. Старая привязка этого адреса удалится. Перестановка остальных точек не выполняется.")
        }
    }
    if (kind==Pattern.DOT && address!=null) CardBlock {
        Heading("Охват проверки")
        Info("Отметьте только если загорается одна нужная лампа. Отметка сохраняется в профиле.")
        Toggle("Проверено · $coords",pos in p.verified) { vm.change(p.mark(pos)) }
    }
    CardBlock {
        Heading("Что видно на шторе")
        if (link.lastTest.isNotBlank()) Info("Последняя попытка · ${link.lastTest}")
        OutlinedTextField(observation,{observation=it.take(2000)},Modifier.fillMaxWidth(),
            placeholder={Text("Нить, высота, дубли или пропуски")},minLines=2)
        Line {
            Minor("Записать",Modifier.weight(1f),observation.isNotBlank()) {
                vm.observe("$test · $coords · адрес ${address ?: "?"}",observation)
                observation=""
            }
            TextButton(onClick={go(3)}) { Text("Журнал") }
        }
    }
    if (configure) CalibrationDialog(vm) { configure=false }
}

private fun moveSelection(kind: Pattern, pos: Int, delta: Int, p: Profile): Int {
    val w=p.cols
    return when (kind) {
        Pattern.ROW -> ((pos/w+delta).coerceIn(0,p.lines-1))*w+pos%w
        Pattern.COLUMN -> (pos/w)*w+(pos%w+delta).coerceIn(0,w-1)
        else -> (pos+delta).coerceIn(0,p.size-1)
    }
}

@Composable fun Journal(vm: CurtainModel,link: Link) {
    val events by vm.log.recent.collectAsStateWithLifecycle()
    val exportLog = rememberLauncherForActivityResult(CreateDocument("text/plain")) { if (it!=null) vm.export(it,false) }
    val exportProfile = rememberLauncherForActivityResult(CreateDocument("application/json")) { if (it!=null) vm.export(it,true) }
    val importProfile = rememberLauncherForActivityResult(OpenDocument()) { it?.let(vm::loadProfile) }
    var confirm by remember { mutableStateOf(false) }
    var show by remember { mutableStateOf(false) }
    CardBlock {
        Heading("Диагностика BLE")
        Info(link.message)
        Info("В отчёте есть адрес устройства, данные BLE, переданные байты, модель телефона, карта и наблюдения. Храните файл в надёжном месте.")
        Action("Сохранить отчёт") { exportLog.launch("curtain-${System.currentTimeMillis()}.txt") }
        Line {
            Minor("Экспорт карты",Modifier.weight(1f)) { exportProfile.launch("profile-${vm.profile.cols}x${vm.profile.lines}.json") }
            Minor("Импорт карты",Modifier.weight(1f)) { confirm=true }
        }
    }
    if (confirm) Sheet("Импорт профиля",{confirm=false},"Выбрать JSON",{
        confirm=false;importProfile.launch(arrayOf("application/json","text/plain","application/octet-stream"))
    }) { Info("Профиль из файла будет добавлен отдельно и станет активным.") }
    CardBlock {
        Heading("Наблюдения")
        SelectionContainer { Info(vm.notes.ifEmpty { "Запишите результат на вкладке «Проверка»." }) }
    }
    CardBlock {
        Heading("Последние события")
        if (events.isEmpty()) Info("Здесь появятся данные поиска, подключения и передачи.")
        else SelectionContainer {
            Text(events.joinToString("\n\n") { it.take(23)+"  "+it.substringAfter("  ").take(180) },
                fontSize=12.sp,lineHeight=17.sp,fontFamily=FontFamily.Monospace,color=Muted)
        }
    }
    TextButton(onClick={show=true}) { Text("Светоточки ${BuildConfig.VERSION_NAME} · Лицензии") }
    if (show) {
        val assets = androidx.compose.ui.platform.LocalContext.current.assets
        AlertDialog(onDismissRequest={show=false},confirmButton={TextButton(onClick={show=false}) { Text("Закрыть") }},
            text={ androidx.compose.foundation.lazy.LazyColumn {
                item { Text("NathanBland/ha-surplife-ble · bcc6ed7\n") }
                for (file in listOf("LICENSE","NOTICE.md")) item {
                    Text(remember(file) { assets.open(file).bufferedReader().use { it.readText() } })
                }
            } })
    }
}
