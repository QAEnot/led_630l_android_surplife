package ru.lumen.curtain

import androidx.compose.foundation.layout.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler

@Composable fun Assistants(vm:CurtainModel,link:Link) {
    val browser=LocalUriHandler.current
    var entity by rememberSaveable { mutableStateOf("light.curtain") }
    var packageText by rememberSaveable { mutableStateOf("") }
    val save=rememberLauncherForActivityResult(CreateDocument("application/yaml")) { uri ->
        if (uri!=null && packageText.isNotEmpty()) vm.exportPackage(uri,packageText)
        packageText=""
    }
    fun open(url:String) {
        runCatching { browser.openUri(url) }.onFailure { vm.alert("Откройте ссылку в браузере · $url") }
    }
    CardBlock {
        Heading("Алиса и Маруся")
        Info("Голосовая команда проходит через Home Assistant. Он отправляет её прямо шторе по Bluetooth. Телефон после настройки не нужен.")
        Text("«Алиса, включи гирлянду»",color=Mint)
        Text("«Маруся, сделай гирлянду синей»",color=Mint)
    }
    CardBlock {
        Heading("1   Доступ к шторе")
        Info("Нужен постоянно работающий Home Assistant с Bluetooth рядом со шторой. Подключите компонент Surplife BLE через HACS.")
        if (link.connected) Minor("Освободить Bluetooth",Modifier.fillMaxWidth(),!link.busy) { vm.ble.disconnect() }
        Info("Добавьте штору как светильник. Проверьте питание, цвет и яркость из Home Assistant. Поддержка этой модели требует проверки.",Apricot)
        Minor("Открыть Surplife BLE",Modifier.fillMaxWidth()) { open("https://github.com/NathanBland/ha-surplife-ble") }
    }
    CardBlock {
        Heading("2   Выбор помощника")
        Info("В компоненте Yandex Smart Home выберите платформу. Добавьте в список устройств гирлянду и свяжите аккаунт в приложении помощника.")
        Info("При облачном подключении проверьте, какие права получает сервис.")
        Minor("Инструкция для помощников",Modifier.fillMaxWidth()) { open("https://docs.yaha-cloud.ru/v1.1.x/") }
    }
    CardBlock {
        Heading("3   Запуск анимации")
        Info("Замените пример на идентификатор светильника из Home Assistant. Пакет добавит три кнопки для запуска, максимальной скорости и первого кадра.")
        OutlinedTextField(entity,{entity=it.trim().take(256)},Modifier.fillMaxWidth(),singleLine=true,
            isError=!lightId(entity),label={Text("Идентификатор светильника")})
        Info("Яркость ${vm.brightness}% · скорость ${vm.speed} · профиль ${vm.calibration.name}")
        Action("Сохранить пакет YAML",enabled=lightId(entity) && !vm.working) {
            packageText=homePackage(entity,vm.calibration)
            save.launch("svetotochki.yaml")
        }
        Info("Установите файл в packages Home Assistant. Проверьте кнопки, затем добавьте их в сценарии помощника. Работает с последней загруженной сценой.")
        Minor("Установка пакетов",Modifier.fillMaxWidth()) { open("https://www.home-assistant.io/docs/configuration/packages/") }
    }
}
