package ru.lumen.curtain

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.OffsetDateTime

fun Profile.json(): JSONObject = JSONObject().apply {
    put("schemaVersion",1)
    put("name","JM-P-1164 — профиль для проверки")
    put("physicalWidth",cols)
    put("physicalHeight",lines)
    put("addressOffset",start)
    put("pitch",pitch ?: JSONObject.NULL)
    put("protocolPixelCount",count ?: JSONObject.NULL)
    put("protocolWidth",width ?: JSONObject.NULL)
    put("protocolHeight",height ?: JSONObject.NULL)
    put("controllerIndexByPhysicalPixel",mapping?.let { JSONArray(it) } ?: JSONObject.NULL)
    put("mappingStatus",status)
    put("verifiedCount",verified.size)
    put("verifiedPhysicalIndices",JSONArray(verified.toList().sorted()))
    put("hardwareVerified",verified.size == size)
    put("rows",rows)
    put("flipX",flipX)
    put("flipY",flipY)
    put("snake",snake)
    put("custom",custom)
}

fun parseProfile(source: String): Profile {
    val obj = JSONObject(source)
    val cols = obj.getInt("physicalWidth")
    val lines = obj.getInt("physicalHeight")
    require(obj.getInt("schemaVersion")==1 && cols in 1..MAX_PIXELS && lines in 1..MAX_PIXELS && cols*lines<=MAX_PIXELS) {
        "Проверьте размер профиля и версию JSON"
    }
    val size = cols*lines
    fun number(key: String) = if (obj.isNull(key)) null else obj.get(key) as? Int ?: error("Ожидается целое число в $key")
    val table = if (obj.isNull("controllerIndexByPhysicalPixel")) null else obj.getJSONArray("controllerIndexByPhysicalPixel")
    val mapping = table?.let { a ->
        require(a.length() == size) { "Нужно $size ячеек в таблице" }
        List(size) { if (a.isNull(it)) null else a.get(it) as? Int ?: error("Адрес должен быть целым") }
    }
    val verified = obj.optJSONArray("verifiedPhysicalIndices")?.let { a ->
        List(a.length()) { a.get(it) as? Int ?: error("Неверный индекс") }.toSet()
    } ?: emptySet()
    val candidate = Profile(number("protocolPixelCount"),number("protocolWidth"),number("protocolHeight"),
        mapping,verified,obj.optBoolean("rows"),obj.optBoolean("flipX"),obj.optBoolean("flipY"),
        obj.optBoolean("snake"),cols=cols,lines=lines,start=number("addressOffset") ?: 0,pitch=number("pitch"))
    val regular = runCatching {
        wired(cols,lines,candidate.rows,candidate.flipX,candidate.flipY,candidate.snake,candidate.start,
            candidate.pitch ?: (if(candidate.rows) candidate.width ?: cols else candidate.height ?: lines),
            requireNotNull(candidate.count))
    }.getOrNull()
    return candidate.copy(custom=mapping != null && mapping != regular?.mapping)
}

fun Calibration.json() = map.json().apply {
    put("name",name)
    put("fit",fit.name)
    put("brightness",brightness)
    put("speed",speed)
    put("sensitivity",sensitivity)
    put("musicEffect",effect)
}

fun parseCalibration(s: String): Calibration {
    val obj = JSONObject(s)
    val map = parseProfile(s)
    val name = obj.optString("name","Импорт").trim().take(64).ifEmpty { "Импорт" }
    return Calibration(name,map,Fit.valueOf(obj.optString("fit","CONTAIN")),
        obj.optInt("brightness",20),obj.optInt("speed",50),obj.optInt("sensitivity",50),obj.optInt("musicEffect",3))
}

data class Project(val name: String, val frames: List<Frame>, val original: String? = null)
class Store(private val context: Context) {
    private val dir = File(context.filesDir,"drawings").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("curtain",Context.MODE_PRIVATE)
    fun profiles(): List<Calibration> {
        val saved = prefs.getString("calibrations",null)
        if (saved==null) {
            val old = prefs.getString("profile",null)?.let { parseCalibration(it) }
            return listOfNotNull(p01,old?.copy(name="Карта из 0.2"))
        }
        val list = JSONArray(saved)
        return List(list.length()) { parseCalibration(list.getJSONObject(it).toString()) }.ifEmpty { listOf(p01) }
    }
    fun active() = prefs.getString("active",if (prefs.contains("profile")) "Карта из 0.2" else p01.name)
    fun profiles(items: List<Calibration>,name: String) = prefs.edit {
        putString("calibrations",JSONArray(items.map { it.json() }).toString())
        putString("active",name)
    }
    fun notes() = prefs.getString("notes","").orEmpty()
    fun notes(s: String) = prefs.edit { putString("notes",s.takeLast(20000)) }

    fun original(data: ByteArray): String {
        val id = java.security.MessageDigest.getInstance("SHA-256").digest(data).hex()
        val f = File(context.filesDir,"$id.source")
        if (!f.exists()) f.writeBytes(data)
        return id
    }
    fun list() = dir.listFiles()?.filter { it.extension=="led" }?.sortedByDescending { it.lastModified() }.orEmpty()
    fun save(project: Project) {
        val temp = File.createTempFile("drawing",".tmp",dir)
        temp.outputStream().buffered().let { java.io.DataOutputStream(it) }.use { out ->
            out.writeUTF(project.name.take(80))
            out.writeUTF(project.original.orEmpty())
            out.writeInt(-project.frames.size)
            out.writeInt(project.frames.first().w)
            out.writeInt(project.frames.first().h)
            for (f in project.frames) {
                out.writeInt(f.ms)
                f.pixels.forEach(out::writeInt)
            }
        }
        check(temp.renameTo(File(dir,"${temp.nameWithoutExtension}.led"))) { "Не удалось сохранить" }
    }
    fun read(file: File) = java.io.DataInputStream(file.inputStream().buffered()).use { input ->
        val name = input.readUTF()
        val original = input.readUTF().ifEmpty { null }
        val marker = input.readInt()
        val count = kotlin.math.abs(marker)
        val w = if (marker<0) input.readInt() else W
        val h = if (marker<0) input.readInt() else H
        require(w in 1..MAX_PIXELS && h in 1..MAX_PIXELS && w*h<=MAX_PIXELS)
        require(count in 1..MAX_FRAMES)
        Project(name,List(count) {
            val duration = input.readInt()
            Frame(IntArray(w*h) { input.readInt() },duration,w)
        },original)
    }
}

fun report(link: Link, profile: Calibration, notes: String, log: Diagnostics): String = buildString {
    appendLine("Светоточки ${BuildConfig.VERSION_NAME} · ${BuildConfig.BUILD_TYPE} · ${OffsetDateTime.now()}")
    appendLine("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
    appendLine("Устройство: ${link.selected ?: "не выбрано"}")
    appendLine(link.gatt)
    appendLine("MTU=${link.mtu}, предел=${link.limit} Б, подписка=${link.ready}")
    appendLine("Последнее состояние: ${link.lamp}")
    appendLine("Последняя попытка: ${link.lastTest}")
    appendLine("Наблюдения пользователя\n$notes")
    appendLine("Профиль\n${profile.json().toString(2)}")
    appendLine("События\n${log.text()}")
}
