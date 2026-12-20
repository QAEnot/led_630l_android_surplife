package ru.lumen.curtain

import android.Manifest
import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.*

@SuppressLint("MissingPermission") // Called only after the runtime permission result.
private suspend fun listen(block: (DoubleArray) -> Unit) = withContext(Dispatchers.IO) {
    val channel=AudioFormat.CHANNEL_IN_MONO
    val encoding=AudioFormat.ENCODING_PCM_16BIT
    val min=AudioRecord.getMinBufferSize(16000,channel,encoding)
    check(min>0)
    val recorder=AudioRecord(MediaRecorder.AudioSource.MIC,16000,channel,encoding,maxOf(6400,min))
    try {
        check(recorder.state==AudioRecord.STATE_INITIALIZED)
        recorder.startRecording()
        check(recorder.recordingState==AudioRecord.RECORDSTATE_RECORDING)
        val pcm=ShortArray(1600)
        val spectrum=Spectrum()
        while (isActive) {
            var n=0
            while (n<pcm.size) {
                ensureActive()
                val read=recorder.read(pcm,n,pcm.size-n)
                check(read>0)
                n+=read
            }
            val levels=spectrum.read(pcm)
            withContext(Dispatchers.Main) { block(levels) }
        }
    } finally {
        if (recorder.recordingState==AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
        recorder.release()
    }
}

// Microphone data never leaves AudioRecord as PCM. Only a short band history
// lives in memory. BLE uploads always use the ordinary confirmation dialog.
@Composable fun Microphone(vm: CurtainModel,link:Link,visual: Visual,active: Boolean,
                            setActive: (Boolean) -> Unit,finish: (Project) -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    val history=remember { mutableStateListOf<DoubleArray>() }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) { history.clear();tick=0;setActive(true) }
        else vm.alert("Микрофон недоступен. Деморежим работает без разрешения.")
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { setActive(false) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        try {
            listen {
                if (history.size==32) history.removeAt(0)
                history.add(it)
                tick=(tick+1)%32
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            setActive(false)
            vm.alert("Не удалось открыть микрофон. Проверьте доступ и повторите.")
        }
    }
    if (active) {
        val n=history.size
        Info("Микрофон включён · $n / 32",Mint)
        if (n>0) {
            val levels = List(32) { i -> history.getOrNull(n-1-(tick-i+32)%32) ?: DoubleArray(16) }
            val f=Project(visual.title,listOf(visual.render(tick,levels))).sprite().frames.first().resize(vm.profile.cols,vm.profile.lines,vm.calibration.fit)
            Matrix(f.pixels,Modifier.widthIn(max=310.dp).fillMaxWidth(),glow=true,w=f.w)
            if (link.c2) LiveControl(vm,link,bands(history.last()),music=true)
        }
        Line {
            Minor("Отмена",Modifier.weight(1f)) { setActive(false) }
            Minor("Взять цикл",Modifier.weight(1f),n==32) {
                val clip=visual.project(history.toList())
                setActive(false)
                finish(clip.copy(name=visual.title+" · мой ритм"))
            }
        }
    } else {
        Minor("В ритме музыки · микрофон",Modifier.fillMaxWidth()) { permission.launch(Manifest.permission.RECORD_AUDIO) }
        Info("Телефон анализирует звук локально. Нажмите «Взять цикл», чтобы получить последние 3,2 с в виде кадров. Звук не сохраняется.")
    }
}

@Composable fun HardwareMusic(vm: CurtainModel,link: Link) {
    var open by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val c=vm.calibration
    CardBlock {
        Line {
            Heading("Микрофон шторы",Modifier.weight(1f))
            Minor(if (open) "Скрыть" else "Настроить") { open=!open }
        }
        if (open) {
            Info("Экспериментальный режим C2. Требуется контроллер с собственным микрофоном. Номера эффектов зависят от прошивки.",Apricot)
            Choice("Эффект №${c.effect}", (0..17).map { "Эффект №$it" }) { vm.select(c.copy(effect=it)) }
            Info("Чувствительность · ${c.sensitivity}")
            Slider(c.sensitivity.toFloat(),{ vm.select(vm.calibration.copy(sensitivity=it.toInt())) },valueRange=1f..100f)
            Line {
                Action("Включить",Modifier.weight(1f),!link.busy) { confirm=true }
                Minor("Выключить",Modifier.weight(1f),!link.busy) {
                    vm.ble.control(C2.music(false,c.brightness,c.effect,c.sensitivity))
                }
            }
        }
    }
    if (confirm) Sheet("Музыкальный режим C2",{confirm=false},"Включить",{
        vm.ble.control(C2.music(true,c.brightness,c.effect,c.sensitivity))
        confirm=false
    }) {
        Info("Будет отправлена команда E1 05 · эффект №${c.effect}. Проверьте реакцию на звук. Для возврата выберите «Воспроизвести» или обычный цвет.")
        Info("Эффекты из галереи загружаются отдельно. Микрофон телефона здесь не используется.")
    }
}
