package ru.lumen.curtain

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest

// One transfer per BLE session. The caller serializes all operations, including E209.
class Transfer(
    private val limit: () -> Int,
    private val write: suspend (ByteArray) -> Unit,
    private val log: (String) -> Unit,
    private val timeout: Long = 4000
) {
    private var sequence = 0
    private var lastUpload: String? = null
    private val replies = Channel<ByteArray>(64)
    fun receive(body: ByteArray) {
        if (body.size >= 3 && body.u(0) == 0xea && body.u(1) in 1..4)
            if (!replies.trySend(body).isSuccess) log("Очередь ACK заполнена")
    }
    suspend fun send(payload: ByteArray) {
        sequence = (sequence+1) and 255
        C2.packets(payload,sequence,limit()).forEach { write(it) }
    }
    private suspend fun confirmed(step: Step) {
        while (replies.tryReceive().isSuccess) log("Пропущен устаревший ACK")
        repeat(3) { attempt ->
            log("${step.name} · попытка ${attempt+1}")
            send(step.request)
            val status = withTimeoutOrNull(timeout) {
                var value: Int? = null
                while (value == null) {
                    val p = replies.receive()
                    value = step.status(p)
                    if (value == null) log("Другой ACK ${p.hex()} при ожидании ${step.name}")
                }
                value
            }
            when (status) {
                0 -> { log("ACK ${step.name} · 00"); return }
                null -> log("Таймаут ACK ${step.name}")
                2 -> error("${step.name} · отказ 02, не хватает памяти. Сократите анимацию.")
                else -> error("${step.name} · отказ устройства 0x${status.toString(16)}")
            }
        }
        error("Нет ACK ${step.name} после трёх попыток")
    }

    suspend fun upload(raw: List<ByteArray>, progress: (Int,Int) -> Unit): Boolean {
        val steps = uploadSteps(raw)
        val digest = MessageDigest.getInstance("SHA-256")
        steps.forEach { digest.update(it.request) }
        val id = digest.digest().hex()
        log("Кадров ${raw.size}, ${raw.sumOf { it.size }} → ${steps.filter { it.frame != null }.sumOf { it.request.size-4 }} Б, sha256=$id")
        if (id == lastUpload) {
            log("Данные уже приняты в текущем сеансе. Запись пропущена.")
            return false
        }
        lastUpload = null
        steps.forEachIndexed { index, step ->
            confirmed(step)
            progress(index+1,steps.size)
        }
        lastUpload = id
        return true
    }
}
