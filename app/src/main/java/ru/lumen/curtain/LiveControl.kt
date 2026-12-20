package ru.lumen.curtain

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

@Composable internal fun LiveControl(vm:CurtainModel,link:Link,values:IntArray,music:Boolean=false,
                                     active:(Boolean)->Unit={}) {
    val profile=vm.profile
    val target=link.confirmed
    var confirm by remember(target,profile) { mutableStateOf(false) }
    var feed by remember(target,profile) { mutableStateOf<LiveFeed?>(null) }
    val session=feed
    val caption=if (music) "Передавать ритм" else "Рисовать на шторе"
    val mismatch=!music && link.lamp?.countHint?.let { it>0 && it!=profile.count }==true
    val canStart=target!=null && !mismatch && (music || profile.paintable)
    if(session!=null && target!=null) {
        DisposableEffect(session) {
            active(true)
            vm.ble.startFeed(session,target)
            onDispose { session.stop();active(false) }
        }
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { session.stop();feed=null }
        LaunchedEffect(session,values) { session.offer(values) }
        LaunchedEffect(session) {
            session.finished.await()
            if (feed===session) {
                feed=null
                vm.alert(vm.ble.state.value.message)
            }
        }
        Line {
            Text("В эфире · β",Modifier.weight(1f),color=Mint)
            Minor("Остановить") { session.stop();feed=null }
        }
    } else {
        Line {
            Text(caption,Modifier.weight(1f))
            Text("β",color=Apricot)
            Switch(false,{confirm=true},enabled=canStart && !link.busy)
        }
        if (mismatch) Info("Размер буфера в профиле отличается от ответа шторы. Проверьте калибровку.",Apricot)
        else if (target!=null && !canStart) Info("Для прямой передачи нужна полная карта до ${MASK_BYTES*8} адресов.",Apricot)
    }
    if (confirm && canStart && !link.busy) Sheet("Прямая передача · β",{confirm=false},"Начать",{
        feed=LiveFeed(if (music) null else PaintDelta(profile,vm.brightness))
        confirm=false
    }) {
        if (link.lamp?.on==false) Info("Проверьте, включена ли штора.",Apricot)
        Info(if(music) "Телефон будет отправлять уровни 16 частотных полос. Вид эффекта выбирает прошивка. Звук не передаётся."
            else "Сбросим свет на шторе и передадим текущий кадр. Дальше будут уходить только изменения. До 32 цветов за раз, яркость ${vm.brightness}%.")
        Info("Прошивка может проигнорировать команды. Проверьте результат глазами. Если реакции нет, остановите передачу и отправьте готовую работу.",Apricot)
        Info("Команды записи в постоянную память не используются. При уходе с экрана передача остановится.")
    }
}
