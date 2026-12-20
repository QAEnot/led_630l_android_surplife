@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
package ru.lumen.curtain

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.edit
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.OffsetDateTime
import java.util.UUID

private fun uuid(short: String) = UUID.fromString("0000$short-0000-1000-8000-00805f9b34fb")
private val serviceId = uuid("ffff")
private val txId = uuid("ff01")
private val rxId = uuid("ff02")
private val cccdId = uuid("2902")

class Diagnostics {
    private val lines = ArrayDeque<String>()
    private var length = 0
    val recent = MutableStateFlow(listOf<String>())
    @Synchronized fun add(event: String) {
        val line = "${OffsetDateTime.now()}  $event"
        lines.addLast(line)
        length += line.length
        while (length > 700000 || lines.size > 5000) length -= lines.removeFirst().length
        recent.value = lines.takeLast(24).asReversed()
    }
    @Synchronized fun text() = lines.joinToString("\n")
}

data class Found(val address: String, val name: String, val rssi: Int, val raw: String, val ad: Advert?) {
    val label get() = ad?.let { "ID ${it.product.codeHex()} · FW ${it.firmware} · LED ${it.led}" } ?: "ID неизвестен"
}

data class Link(
    val scanning: Boolean = false, val found: List<Found> = emptyList(),
    val selected: Found? = null, val connected: Boolean = false, val ready: Boolean = false,
    val busy: Boolean = false, val message: String = "Нет подключения",
    val mtu: Int = 23, val lamp: LampState? = null, val progress: Float? = null,
    val gatt: String = "", val lastTest: String = "", val remembered: Found? = null
) {
    val limit get() = minOf(mtu-3,182)
    val c2 get() = ready && lamp?.product == 0xc2 &&
        (selected?.ad == null || selected.ad.product == 0xc2)
    val confirmed get() = selected?.takeIf { connected && c2 }
}

// Calls and callbacks share a serial dispatcher. A connection owns its channels and sequence.
// Late callbacks cannot unblock an operation on a replacement GATT instance.
@SuppressLint("MissingPermission")
class BleSession(private val app: Context, private val log: Diagnostics) {
    private val saved = app.getSharedPreferences("last_curtain",Context.MODE_PRIVATE)
    private fun lastDevice(): Found? {
        val address = saved.getString("address",null) ?: return null
        if (!BluetoothAdapter.checkBluetoothAddress(address)) return null
        return Found(address,saved.getString("name",null) ?: "Штора",0,"",null)
    }
    val state = MutableStateFlow(Link(remembered=lastDevice()))
    private var ui: Link
        get() = state.value
        set(value) { state.value = value }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val adapter get() = app.getSystemService(BluetoothManager::class.java)?.adapter
    private var scan: ScanCallback? = null
    private var scanTimer: Job? = null
    private var connection: Connection? = null
    private var retry: Job? = null
    private val restore = RestorePolicy(saved.getBoolean("automatic",true))

    fun visible(active: Boolean) = scope.launch {
        restore.visibility(active)
        if (active) scheduleRestore() else retry?.cancel()
    }
    private fun scheduleRestore() {
        val device=ui.remembered ?: return
        if (connection!=null || scan!=null || retry?.isActive==true) return
        val delayMs=restore.nextDelay() ?: return
        retry=scope.launch {
            delay(delayMs)
            retry=null
            if (connection!=null || scan!=null || ui.remembered?.address!=device.address) return@launch
            if (Build.VERSION.SDK_INT>=31 &&
                app.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)
                return@launch
            if (runCatching { adapter?.isEnabled }.getOrNull()==true) open(device)
        }
    }
    private fun rememberConfirmed() {
        val item=ui.confirmed ?: return
        restore.confirmed()
        if (item.address!=saved.getString("address",null) || item.name!=saved.getString("name",null) ||
            !saved.getBoolean("automatic",true)) {
            saved.edit {
                putString("address",item.address)
                putString("name",item.name)
                putBoolean("automatic",true)
            }
        }
        ui=ui.copy(remembered=item)
    }
    fun forget() = scope.launch {
        retry?.cancel()
        restore.pause()
        if (scan!=null) stop()
        connection?.end("Соединение закрыто")
        saved.edit { clear() }
        ui=Link()
    }

    private fun message(text: String) {
        log.add(text)
        ui = ui.copy(message = text)
    }
    fun scan() = scope.launch {
        if (connection != null || scan != null) return@launch
        retry?.cancel()
        restore.pause()
        try {
            val a = adapter ?: error("На телефоне нет Bluetooth")
            check(a.isEnabled) { "Включите Bluetooth и повторите поиск" }
            val scanner = a.bluetoothLeScanner ?: error("Поиск BLE недоступен")
            val cb = object : ScanCallback() {
                override fun onScanResult(type: Int, result: ScanResult) {
                    val active = this
                    scope.launch {
                        if (scan !== active) return@launch
                        try {
                            val r = result.scanRecord
                            val address = result.device.address
                            val info = r?.serviceData?.entries?.firstNotNullOfOrNull {
                                advert(it.key.toString(),it.value,address)
                            }
                            val item = Found(address,r?.deviceName ?: result.device.name ?: "Без имени",
                                result.rssi,r?.bytes?.hex().orEmpty(),info)
                            val others = ui.found.filter { it.address != address }
                            val old = ui.found.find { it.address == address }
                            val best = if (old?.ad != null && item.ad == null) old.copy(rssi=item.rssi) else item
                            ui = ui.copy(found = (others+best).sortedWith(
                                compareByDescending<Found> { it.ad?.product == 0xc2 }
                                    .thenByDescending { it.name.startsWith("IOTBT",true) }
                                    .thenByDescending { it.rssi }).take(80))
                        } catch (_: SecurityException) { stop("Нет разрешения на Bluetooth") }
                    }
                }
                override fun onScanFailed(errorCode: Int) {
                    val failed = this
                    scope.launch { if (scan === failed) stop("Ошибка поиска $errorCode. Повторите чуть позже.") }
                }
            }
            scan = cb
            ui = ui.copy(scanning=true,found=emptyList())
            message("Поиск рядом · 12 секунд")
            scanner.startScan(null,ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),cb)
            scanTimer = scope.launch { delay(12000); if (scan === cb) stop() }
        } catch (e: Exception) { stop(e.message ?: "Не удалось запустить поиск") }
    }
    private fun stop(result: String = "Поиск завершён · найдено ${ui.found.size}") {
        scanTimer?.cancel()
        scan?.let { runCatching { adapter?.bluetoothLeScanner?.stopScan(it) } }
        scan = null
        ui = ui.copy(scanning=false)
        message(result)
    }
    fun stopScan() = scope.launch { if (scan != null) stop() }
    fun connect(device: Found) = scope.launch {
        if (connection != null) return@launch
        retry?.cancel()
        restore.pause()
        if (scan != null) stop()
        open(device)
    }
    private fun open(device: Found) {
        ui = Link(selected=device, connected=true, busy=true,remembered=ui.remembered)
        log.add("Выбрано $device")
        message("Подключение к ${device.name}…")
        val c = Connection()
        connection = c
        c.start()
    }
    fun disconnect() = scope.launch {
        retry?.cancel()
        restore.pause()
        saved.edit { putBoolean("automatic",false) }
        connection?.end("Соединение закрыто")
    }
    fun close() {
        scope.launch {
            restore.pause()
            retry?.cancel()
            if (scan != null) stop()
            connection?.end("Приложение закрыто")
            scope.cancel()
        }
    }
    fun query() = submit(false) { readState() }
    // Reserve the same serial worker as file uploads for the lifetime of a stream.
    // A stop cancels pending snapshots, but never cuts a fragmented GATT packet.
    internal fun startFeed(feed:LiveFeed,target:Found) = scope.launch {
        val c=connection
        if (c==null || ui.confirmed!=target || ui.busy) {
            feed.finished.complete(Unit)
            return@launch
        }
        val accepted=c.operations.trySend {
            try {
                log.add(if (feed.paint!=null) "Рисование E20C" else "Спектр E20A")
                feed.run { data ->
                    check(ui.confirmed==target) { "Сменилось устройство" }
                    transfer.send(data)
                }
                message("Прямая передача остановлена")
            } finally {
                feed.finished.complete(Unit)
            }
        }.isSuccess
        if (accepted) ui=ui.copy(busy=true) else feed.finished.complete(Unit)
    }
    fun control(cmd: ByteArray) = submit {
        transfer.send(cmd)
        message("GATT-запись завершена. Проверьте свет на шторе.")
    }
    fun upload(name: String, profile: Profile, frames: List<Pixels>, speed: Int, brightness: Int, probe: Probe?=null) = submit {
        ui = ui.copy(lastTest = name,progress=0f)
        log.add("Тест $name · ${profile.dimensions} → ${profile.buffer} · ${profile.status} · " +
            "карта=${profile.mapping} · кадров ${frames.size} · скорость $speed · яркость $brightness")
        val raw = withContext(Dispatchers.Default) { probe?.encode() ?: frames.map(profile::render) }
        val written = transfer.upload(raw) { done,total ->
            ui = ui.copy(progress=done.toFloat()/total, message="Принято этапов $done из $total")
        }
        transfer.send(C2.play(speed,brightness))
        message((if (written) "Получены все ACK." else "Повторная запись пропущена.") +
            " Запуск отправлен. Сверьте результат со шторой.")
    }

    private fun submit(needsC2: Boolean = true, task: suspend Connection.() -> Unit) = scope.launch {
        val c = connection ?: return@launch
        if (!ui.ready || ui.busy || needsC2 && !ui.c2) return@launch
        ui = ui.copy(busy=true)
        c.operations.trySend(task)
    }

    private data class Event(val key: String, val status: Int, val mtu: Int = 23)
    private inner class Connection : BluetoothGattCallback() {
        var gatt: BluetoothGatt? = null
        private lateinit var tx: BluetoothGattCharacteristic
        private var writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        private val events = Channel<Event>(16)
        private val parser = Notifications()
        private val states = Channel<LampState>(Channel.CONFLATED)
        val operations = Channel<suspend Connection.() -> Unit>(1)
        val transfer = Transfer({ ui.limit },{ write(it) },log::add)
        private var worker: Job? = null

        fun end(reason: String) {
            if (connection !== this) return
            connection = null
            worker?.cancel()
            operations.cancel()
            events.cancel()
            states.cancel()
            runCatching { gatt?.disconnect() }
            runCatching { gatt?.close() }
            gatt = null
            ui = ui.copy(connected=false, ready=false, busy=false, progress=null)
            message(reason)
            scheduleRestore()
        }
        private fun handle(g: BluetoothGatt, f: () -> Unit) {
            scope.launch { if (connection === this@Connection && gatt === g) f() }
        }
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) = handle(g) {
            if (status != 0 || newState == BluetoothProfile.STATE_DISCONNECTED)
                end("Связь прервана · GATT $status. Подключитесь снова.")
            else if (newState == BluetoothProfile.STATE_CONNECTED) events.trySend(Event("BLE",status))
        }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = handle(g) {
            events.trySend(Event("discovery",status))
        }
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) = handle(g) {
            if (status == 0 && mtu >= 23) ui = ui.copy(mtu=mtu)
            log.add("MTU ${ui.mtu} · предел ${ui.limit} Б · статус $status")
            events.trySend(Event("MTU",status,mtu))
        }
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) = handle(g) {
            if (d.uuid == cccdId && d.characteristic.uuid == rxId) events.trySend(Event("CCCD",status))
        }
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) = handle(g) {
            if (c.uuid == txId) events.trySend(Event("FF01",status))
        }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) changed(g,c,c.value?.clone() ?: return)
        }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            changed(g,c,value.clone())
        }
        private fun changed(g: BluetoothGatt, c: BluetoothGattCharacteristic, b: ByteArray) = handle(g) {
            if (c.uuid != rxId) return@handle
            log.add("RX FF02 ${b.hex()}")
            val payload = parser.feed(b) ?: return@handle
            val body = if (payload.firstOrNull() == '{'.code.toByte()) {
                // Some related MagicHome2 devices put a hex payload inside JSON.
                runCatching {
                    val hex = org.json.JSONObject(payload.decodeToString()).getString("payload")
                    require(hex.length in 2..8192 && hex.length%2==0)
                    hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                }.getOrNull() ?: return@handle
            } else payload
            transfer.receive(body)
            C2.state(body)?.let {
                log.add("EA81 $it")
                ui = ui.copy(lamp=it)
                rememberConfirmed()
                states.trySend(it)
            }
        }

        private suspend fun await(key: String, ms: Long = 6000): Event {
            val event = withTimeoutOrNull(ms) {
                var e = events.receive()
                while (e.key != key) {
                    log.add("Вне очереди $e")
                    e = events.receive()
                }
                e
            } ?: throw GattFailure("Таймаут $key")
            log.add("GATT $key · завершено, код ${event.status}")
            if (event.status != 0 && key != "MTU") throw GattFailure("$key · ошибка ${event.status}")
            return event
        }
        private fun accepted(key: String, ok: Boolean) {
            if (!ok) throw GattFailure("Android отклонил $key")
            log.add("API $key · принято")
        }
        private suspend fun write(b: ByteArray) {
            currentCoroutineContext().ensureActive()
            val g = gatt ?: throw GattFailure("Нет подключения")
            log.add("TX FF01 ${b.hex()}")
            val ok = if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(tx,b,writeType)==BluetoothStatusCodes.SUCCESS
                else { tx.writeType = writeType; tx.value = b; g.writeCharacteristic(tx) }
            accepted("FF01",ok)
            await("FF01")
        }
        suspend fun readState() {
            states.tryReceive()
            message("Запрос состояния EA81…")
            transfer.send(C2.query)
            val s = withTimeoutOrNull(4000) { states.receive() }
            message(when {
                s == null -> "Нет ответа EA81. Повторите запрос или сохраните журнал."
                !ui.c2 -> "ID не совпадает с C2. Управление заблокировано."
                else -> "Состояние получено · C2"
            })
        }
        private suspend fun setup() {
            val a = adapter ?: error("Bluetooth недоступен")
            check(a.isEnabled) { "Включите Bluetooth" }
            val device = a.getRemoteDevice(requireNotNull(ui.selected).address)
            val g = device.connectGatt(app,false,this,BluetoothDevice.TRANSPORT_LE)
                ?: error("Не удалось создать GATT")
            gatt = g
            await("BLE",15000)
            message("Чтение сервисов…")
            accepted("discovery",g.discoverServices())
            await("discovery",12000)
            val report = buildString {
                g.services.forEach { service ->
                    appendLine("Service ${service.uuid}")
                    service.characteristics.forEach { c ->
                        appendLine("  ${c.uuid} properties=0x${c.properties.toString(16)} descriptors=${c.descriptors.map { it.uuid }}")
                    }
                }
            }
            log.add(report)
            ui = ui.copy(gatt=report)
            val service = g.getService(serviceId) ?: error("Не найден сервис FFFF")
            tx = service.getCharacteristic(txId) ?: error("Не найдена FF01")
            val rx = service.getCharacteristic(rxId) ?: error("Не найдена FF02")
            writeType = when {
                tx.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0 -> BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                tx.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0 -> BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                else -> error("Запись в FF01 недоступна")
            }
            if (g.requestMtu(186)) await("MTU") else log.add("MTU отклонён, предел ${ui.limit} Б")
            val enable = when {
                rx.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0 -> BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                rx.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0 -> BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                else -> error("Нет уведомлений FF02")
            }
            val descriptor = rx.getDescriptor(cccdId) ?: error("У FF02 нет CCCD")
            accepted("FF02",g.setCharacteristicNotification(rx,true))
            accepted("CCCD", if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(descriptor,enable)==BluetoothStatusCodes.SUCCESS
                else { descriptor.value=enable; g.writeDescriptor(descriptor) })
            await("CCCD")
            val subscription = "FF02 CCCD=${enable.hex()} · FF01 тип=$writeType · MTU=${ui.mtu} · предел=${ui.limit}"
            log.add(subscription)
            ui = ui.copy(ready=true,gatt=report+subscription)
            rememberConfirmed()
            readState()
            ui = ui.copy(busy=false)
        }
        fun start() {
            worker = scope.launch {
                try {
                    setup()
                    for (operation in operations) {
                        try { operation() }
                        catch (e: IllegalStateException) { message(e.message ?: "Передача прервана") }
                        catch (e: IllegalArgumentException) { message(e.message ?: "Ошибка кадра") }
                        finally { if (connection === this@Connection) ui = ui.copy(busy=false,progress=null) }
                    }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { end("${e.message ?: "Ошибка Bluetooth"}. Подключитесь снова.") }
            }
        }
    }
    private class GattFailure(message: String): Exception(message)
}
