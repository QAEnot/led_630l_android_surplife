package ru.lumen.curtain

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable fun ProfileChoice(vm: CurtainModel) {
    Choice(vm.calibration.label,vm.profiles.map { it.label }) { vm.select(vm.profiles[it]) }
}

@Composable private fun NumberField(label: String,value: String,modifier: Modifier,change: (String) -> Unit) {
    OutlinedTextField(value,{change(it.filter(Char::isDigit).take(4))},modifier,label={Text(label)},
        singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
}

@Composable fun CalibrationDialog(vm: CurtainModel,close: () -> Unit) {
    val current = vm.calibration
    val p = current.map
    var name by rememberSaveable { mutableStateOf(current.name) }
    var w by rememberSaveable { mutableStateOf(p.cols.toString()) }
    var h by rememberSaveable { mutableStateOf(p.lines.toString()) }
    var rows by rememberSaveable { mutableStateOf(p.rows) }
    var flipX by rememberSaveable { mutableStateOf(p.flipX) }
    var flipY by rememberSaveable { mutableStateOf(p.flipY) }
    var snake by rememberSaveable { mutableStateOf(p.snake) }
    var fit by rememberSaveable { mutableStateOf(current.fit) }
    val originalPitch = p.pitch ?: (if (p.rows) p.width else p.height)
    var pitch by rememberSaveable { mutableStateOf(originalPitch?.toString().orEmpty()) }
    var start by rememberSaveable { mutableStateOf(p.start.toString()) }
    var count by rememberSaveable { mutableStateOf(p.count?.toString().orEmpty()) }
    var custom by rememberSaveable { mutableStateOf(p.custom) }
    var empty by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val renamed = name.trim()!=current.name
    val result = runCatching {
        if (custom) p else {
            val x=w.toIntOrNull() ?: error("Введите ширину")
            val y=h.toIntOrNull() ?: error("Введите высоту")
            val n=count.toIntOrNull() ?: x*y
            val offset=start.toIntOrNull() ?: 0
            val step=pitch.toIntOrNull() ?: if (rows) x else y
            require(x in 1..MAX_PIXELS && y in 1..MAX_PIXELS && x*y<=MAX_PIXELS) { "До $MAX_PIXELS точек" }
            if (empty) Profile(count=n,cols=x,lines=y,mapping=List(x*y){null},custom=true)
            else wired(x,y,rows,flipX,flipY,snake,offset,step,n)
        }
    }
    if (deleting) {
        Sheet("Удалить профиль?",{deleting=false},"Удалить",{ vm.removeCalibration();close() }) {
            Info("Будет удалён профиль «${current.name}». Рисунки останутся в библиотеке.")
        }
        return
    }
    Sheet("Калибровка",close,"Сохранить",{
        runCatching {
            val updated=result.getOrThrow()
            require(!renamed || vm.profiles.none { it.name==name.trim() }) { "Такое имя уже занято" }
            val map = if (updated.mapping==p.mapping && updated.count==p.count && updated.cols==p.cols &&
                updated.lines==p.lines) p else updated
            vm.select(current.copy(name=name.trim(),map=map,fit=fit))
            vm.alert("Сохранено · ${vm.calibration.label}")
            close()
        }.onFailure { error=it.message.orEmpty() }
    }) {
        Choice("Взять готовый размер",calibrationPresets.map { it.label }) { index ->
            val preset = calibrationPresets[index]
            val m=preset.map
            name=preset.name
            var n=2
            while (name!=current.name && vm.profiles.any { it.name==name }) name=preset.name+" · "+n++
            w=m.cols.toString();h=m.lines.toString();rows=false;snake=false;flipX=false;flipY=false
            count=m.count.toString();pitch=m.pitch.toString();start=m.start.toString()
            custom=false;empty=false;error=""
        }
        OutlinedTextField(name,{name=it.take(64);error=""},Modifier.fillMaxWidth(),singleLine=true,
            label={Text("Название профиля")})
        Info(if (renamed) "Сохранится отдельный профиль." else "Введите другое имя, чтобы сохранить копию.")
        if (error.isNotBlank()) Info(error,Apricot)
        Choice(fit.title,Fit.entries.map { it.title }) { fit=Fit.entries[it] }
        if (p.custom) Toggle("Сохранить ручные привязки",custom) { custom=it }
        if (!custom) {
            Line {
                NumberField("Ширина",w,Modifier.weight(1f)) { w=it; pitch=""; count="" }
                NumberField("Высота",h,Modifier.weight(1f)) { h=it; pitch=""; count="" }
            }
            NumberField("Адресов в буфере",count,Modifier.fillMaxWidth()) { count=it }
            Info("Если поле пустое, размер буфера равен числу точек.")
            Toggle("Пустая карта для проб",empty) { empty=it }
            if (!empty) {
                Line {
                    NumberField("Начало",start,Modifier.weight(1f)) { start=it }
                    NumberField("Шаг",pitch,Modifier.weight(1f)) { pitch=it }
                }
                Info("Начало отсчитывается с нуля. Шаг — расстояние между началами соседних нитей. Пустое поле задаёт плотную укладку.")
                Toggle("По строкам",rows) { rows=it;pitch="" }
                Toggle("Змейка",snake) { snake=it }
                Toggle("Отразить по горизонтали",flipX) { flipX=it }
                Toggle("Отразить по вертикали",flipY) { flipY=it }
            }
        }
        result.onSuccess { m ->
            Info("${m.dimensions} · буфер ${m.buffer}",Mint)
            if (m.mapping!=p.mapping && p.verified.isNotEmpty() && !renamed)
                Info("Изменение карты сбросит отметки проверки этого профиля.",Apricot)
        }.onFailure { Info(it.message.orEmpty(),Apricot) }
        Info("Яркость, скорость и настройки музыкального режима запоминаются для каждого профиля.")
        if (vm.profiles.size>1) TextButton(onClick={deleting=true}) { Text("Удалить текущий профиль",color=Apricot) }
    }
}
