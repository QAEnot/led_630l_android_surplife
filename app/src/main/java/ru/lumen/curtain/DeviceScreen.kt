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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
    val grant = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        denied = permissions.any { key -> it[key] != true }
        if (!denied) vm.ble.scan()
    }
    DisposableEffect(Unit) { onDispose { vm.ble.stopScan() } }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) {
        vm.ble.stopScan()
    }
    if (!link.connected && link.found.isEmpty() && !link.scanning && !denied && link.selected==null) {
        CardBlock {
            Line {
                Heading(vm.calibration.name,Modifier.weight(1f))
                Text(vm.profile.dimensions,color=Mint,fontSize=15.sp,fontWeight=FontWeight.Bold)
            }
            AnimatedSample(remember(vm.profile,vm.calibration.fit,vm.drawing.project) { vm.calibration.adapt(vm.drawing.project.frames) },Modifier.fillMaxWidth().clip(Shape).clickable { go(1) })
            Line {
                Column(Modifier.weight(1f)) {
                    Text(vm.drawing.project.name,fontWeight=FontWeight.SemiBold,fontSize=16.sp,maxLines=1)
                    Text("Предпросмотр на телефоне",color=Muted,fontSize=12.sp)
                }
                Minor("На холст") { go(1) }
            }
        }
    }
    if (!link.connected) {
        if (link.message!="Нет подключения") Info(link.message,if (link.scanning) Mint else Apricot)
        if (link.scanning) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Minor("Остановить поиск",Modifier.fillMaxWidth()) { vm.ble.stopScan() }
        } else {
            Action(if (link.found.isEmpty()) "Найти штору" else "Искать снова") { grant.launch(permissions) }
            if (link.selected!=null) Minor("Подключиться снова",Modifier.fillMaxWidth()) { vm.ble.connect(link.selected) }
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
            Info("Закройте Surplife на других телефонах и включите Bluetooth. Выберите штору по имени и ID устройства.")
            if (Build.VERSION.SDK_INT<31) Info("Для поиска включите геолокацию на телефоне.")
            HorizontalDivider(color=Elevated)
            Line {
                Column(Modifier.weight(1f)) {
                    Text("Калибровка",fontWeight=FontWeight.Medium)
                    Text("${vm.profile.description} · ${vm.profile.verified.size} из ${vm.profile.size}",color=Muted,fontSize=13.sp)
                }
                TextButton(onClick={go(2)}) { Text("Настроить") }
            }
            Minor("Открыть галерею",Modifier.fillMaxWidth()) { go(GALLERY_PAGE) }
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
    CardBlock {
        Line {
            Heading(link.selected?.name.orEmpty(),Modifier.weight(1f))
            TextButton(onClick={vm.ble.disconnect()}) { Text(if (link.busy) "Прервать" else "Отключить",color=Apricot) }
        }
        Info("${link.selected?.address}\n${link.selected?.label}\nMTU ${link.mtu} · фрагмент до ${link.limit} Б")
        link.lamp?.let {
            Info("EA81 · ID ${it.product.codeHex()} · LED ${it.led}\n" +
                when (it.on) { true -> "Включено"; false -> "Выключено"; null -> "Питание неизвестно" } + " · ${it.description}")
            if (it.product==0xc2) Info("Байты 17–18 · ${it.countHint ?: "—"}. Возможное число ламп, требует проверки.",Apricot)
        }
        if (link.busy && link.progress==null) LinearProgressIndicator(Modifier.fillMaxWidth())
        Info(link.message,Mint)
        Line {
            Minor("Прочитать состояние",Modifier.weight(1f),link.ready && !link.busy) { vm.ble.query() }
            Minor("Журнал") { go(3) }
        }
    }
    if (!link.c2) return
    val enabled = !link.busy
    CardBlock {
        Line {
            Action("Включить",Modifier.weight(1f),enabled) { vm.ble.control(C2.power(true)) }
            Minor("Выключить",Modifier.weight(1f),enabled) { vm.ble.control(C2.power(false)) }
        }
        Heading("Свет")
        Palette(vm)
        Levels(vm)
        Action("Применить цвет",enabled=enabled) { vm.ble.control(C2.color(vm.color,vm.brightness)) }
        Info("Яркость и скорость — заданные значения. Они применяются при отправке команды.")
    }
    HardwareMusic(vm,link)
    CardBlock {
        Heading("Встроенные эффекты")
        var effect by rememberSaveable { mutableIntStateOf(1) }
        Choice(effects[effect],effects) { effect=it }
        Minor("Запустить эффект",Modifier.fillMaxWidth(),enabled) {
            vm.ble.control(C2.effect(effect+1,vm.speed,vm.brightness))
        }
        Info("Номера взяты с другой шторы C2. Набор эффектов может отличаться.")
        Heading("Из памяти шторы")
        Line {
            Minor("Воспроизвести",Modifier.weight(1f),enabled) { vm.ble.control(C2.play(vm.speed,vm.brightness)) }
            Minor("Первый кадр",Modifier.weight(1f),enabled) { vm.ble.control(C2.play(vm.speed,vm.brightness,true)) }
        }
    }
}
