package ru.lumen.curtain

import android.Manifest.permission.*
import android.content.Intent
import androidx.core.net.toUri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val effects = listOf("Смена цвета","Радуга по диагонали","Радужные полосы","Шахматная радуга",
    "Радужные линии","Бело-синие полосы","Фиолетовая волна","Три полосы","Радуга снизу",
    "Радужная стопка","Сборка сбоку","Ледяной дождь","Градиент","Цветной шум","Пурпурный дождь",
    "Пересечение","Цветовой цикл").mapIndexed { i,s -> "${i+1}  ·  $s" }

@Composable fun DeviceScreen(vm: CurtainModel,link: Link,go: (Int) -> Unit) {
    val context = LocalContext.current
    var denied by rememberSaveable { mutableStateOf(false) }
    val permissions = if (Build.VERSION.SDK_INT>=31) arrayOf(BLUETOOTH_SCAN,BLUETOOTH_CONNECT)
        else arrayOf(ACCESS_FINE_LOCATION)
    val remembered = link.remembered
    var returning by rememberSaveable { mutableStateOf(false) }
    val grant = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        denied = permissions.any { key -> it[key] != true }
        if (!denied) {
            val target = link.selected ?: remembered
            if (returning && target!=null) vm.ble.connect(target) else vm.ble.scan()
        }
        returning=false
    }
    DisposableEffect(Unit) { onDispose { vm.ble.stopScan() } }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) {
        vm.ble.stopScan()
    }
    if (!link.connected) {
        if (link.message!="Нет подключения") Info(link.message,if (link.scanning) Mint else Apricot)
        if (link.scanning) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Minor("Остановить поиск",Modifier.fillMaxWidth()) { vm.ble.stopScan() }
        } else {
            val target = link.selected ?: remembered
            if (target!=null && link.found.isEmpty()) {
                Action("Подключить · ${target.name}") {
                    returning=true
                    grant.launch(permissions)
                }
                Minor("Выбрать другую штору",Modifier.fillMaxWidth()) {
                    returning=false
                    grant.launch(permissions)
                }
            } else Action(if (link.found.isEmpty()) "Найти штору" else "Искать снова") {
                returning=false
                grant.launch(permissions)
            }
        }
        if (denied) {
            CardBlock {
                Heading("Доступ к Bluetooth")
                Info(if (Build.VERSION.SDK_INT>=31) "Разрешите поиск устройств поблизости."
                    else "Для поиска BLE включите геолокацию и разрешите доступ к ней.")
                Minor("Настройки приложения") {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,"package:${context.packageName}".toUri()))
                }
            }
        }
        if (link.found.isEmpty()) {
            if (remembered==null) Info("Закройте Surplife на других телефонах и включите Bluetooth. Выберите штору по имени и ID устройства.")
            if (Build.VERSION.SDK_INT<31) Info("Для поиска включите геолокацию на телефоне.")
        } else {
            Info("Нажмите на устройство для подключения. У семейства C2 ожидается ID 00C2.")
            link.found.forEach { item ->
                Column(Modifier.fillMaxWidth().clip(Shape).background(Panel).clickable { vm.ble.connect(item) }
                    .padding(16.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Line {
                        Heading(item.name,Modifier.weight(1f))
                        Text("${item.rssi} дБм",color=Muted,fontSize=13.sp)
                    }
                    Info(item.address)
                    Info(item.label,if (item.ad?.product==0xc2) Mint else Muted)
                }
            }
        }
        return
    }
    if (!link.c2) {
        CardBlock {
            Info(link.message,if (link.busy) Mint else Apricot)
            if (link.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (link.ready) Minor("Прочитать состояние") { vm.ble.query() }
            Minor(if (link.busy) "Отменить" else "Отключить",Modifier.fillMaxWidth()) { vm.ble.disconnect() }
        }
        return
    }
    if (link.progress!=null) Info(link.message,Mint)
    val enabled = !link.busy
    CardBlock {
        Line {
            Action("Включить",Modifier.weight(1f),enabled) { vm.ble.control(C2.power(true)) }
            Minor("Выключить",Modifier.weight(1f),enabled) { vm.ble.control(C2.power(false)) }
        }
        Levels(vm)
        HorizontalDivider(color=Elevated)
        Heading("Анимация из памяти")
        Line {
            Action("Воспроизвести",Modifier.weight(1.3f),enabled) {
                vm.ble.control(C2.play(vm.speed,vm.brightness))
            }
            Minor("Макс. · 100",Modifier.weight(1f),enabled) {
                vm.speed=100
                vm.ble.control(C2.play(vm.speed,vm.brightness))
            }
        }
        Info("Выберите скорость и нажмите «Воспроизвести». «Макс.» сразу запускает анимацию на скорости 100.")
        Minor("Показать первый кадр",Modifier.fillMaxWidth(),enabled) {
            vm.ble.control(C2.play(vm.speed,vm.brightness,true))
        }
    }
    CardBlock {
        Heading("Один цвет")
        Palette(vm)
        Action("Применить цвет",enabled=enabled) { vm.ble.control(C2.color(vm.color,vm.brightness)) }
    }
    CardBlock {
        Heading("Встроенные эффекты")
        var effect by rememberSaveable { mutableIntStateOf(1) }
        Choice(effects[effect],effects) { effect=it }
        Minor("Запустить эффект",Modifier.fillMaxWidth(),enabled) {
            vm.ble.control(C2.effect(effect+1,vm.speed,vm.brightness))
        }
        Info("Номера взяты с другой шторы C2. Набор эффектов может отличаться.")
    }
}

@Composable fun DeviceDetails(vm: CurtainModel,link: Link,close: () -> Unit,go: (Int) -> Unit) {
    val device = link.selected ?: link.remembered
    var removing by remember { mutableStateOf(false) }
    if (removing) {
        Sheet("Забыть штору?",{removing=false},"Забыть",{
            vm.ble.forget()
            go(0)
        }) {
            Info("Связь будет закрыта. Для нового подключения понадобится поиск. Рисунки и калибровки останутся на телефоне.")
        }
        return
    }
    Sheet(device?.name ?: "Подключение",close,"Журнал",{go(3)}) {
        Info(link.message,if (link.c2) Mint else Apricot)
        if (link.remembered!=null) Info("Сохранена · ${link.remembered.name}")
        if (link.connected) {
            device?.let { Info("${it.address}\n${it.label}") }
            Info("MTU ${link.mtu} · фрагмент до ${link.limit} Б")
            link.lamp?.let {
                Info("EA81 · ID ${it.product.codeHex()} · LED ${it.led}\n"+
                    when (it.on) { true -> "Включено"; false -> "Выключено"; null -> "Питание неизвестно" }+" · ${it.description}")
                if (it.product==0xc2) Info("Предполагаемый размер буфера · ${it.countHint ?: "—"}")
            }
            Minor("Обновить состояние",Modifier.fillMaxWidth(),link.ready && !link.busy) { vm.ble.query() }
            Minor(if (link.busy) "Прервать и отключиться" else "Отключить",Modifier.fillMaxWidth()) {
                vm.ble.disconnect()
                go(0)
            }
        } else {
            device?.let { Info(it.address) }
            Minor("К подключению",Modifier.fillMaxWidth()) { go(CONNECT) }
        }
        if (link.remembered!=null) TextButton(onClick={removing=true},enabled=!link.busy) {
            Text("Забыть штору",color=Apricot)
        }
    }
}
