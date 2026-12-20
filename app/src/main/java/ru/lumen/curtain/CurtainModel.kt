package ru.lumen.curtain

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.io.File
import java.time.OffsetDateTime

enum class Tool(val title: String) { PEN("Кисть"), ERASE("Ластик"), FILL("Заливка") }
data class Drawing(val project: Project,val index: Int = 0) {
    val frame get() = project.frames[index]
}

fun blankProject(p:Profile)=Project("Новый рисунок",listOf(Frame(IntArray(p.size),w=p.cols)))

class CurtainModel(app: Application): AndroidViewModel(app) {
    private val store = Store(app)
    private val resolver = app.contentResolver
    val log = Diagnostics()
    val ble = BleSession(app,log)
    val alerts = Channel<String>(Channel.CONFLATED)
    val musicClips = mutableStateMapOf<Visual,Project>()
    fun alert(text: String) { alerts.trySend(text) }
    var profiles by mutableStateOf(runCatching { store.profiles() }.getOrElse { listOf(p01) })
        private set
    var calibration by mutableStateOf(profiles.find { it.name==store.active() } ?: profiles.first())
        private set
    val profile get() = calibration.map
    var notes by mutableStateOf(store.notes())
        private set
    var brightness: Int
        get() = calibration.brightness
        set(value) { select(calibration.copy(brightness=value)) }
    var speed: Int
        get() = calibration.speed
        set(value) { select(calibration.copy(speed=value)) }
    var color by mutableIntStateOf(0x00ff90)
    var tool by mutableStateOf(Tool.PEN)
    var drawing by mutableStateOf(Drawing(blankProject(profile)))
        private set
    var options by mutableStateOf(ImportOptions())
    var library by mutableStateOf<List<Pair<File,Project>>>(emptyList())
        private set
    var working by mutableStateOf(false)
        private set
    private val history = ArrayDeque<Drawing>()
    var canUndo by mutableStateOf(false)
        private set
    private fun snapshot() {
        history.addLast(drawing)
        if (history.size > 40) history.removeFirst()
        canUndo = true
    }
    fun undo() {
        drawing = history.removeLastOrNull() ?: return
        canUndo = history.isNotEmpty()
    }
    fun show(project: Project) { snapshot(); drawing = Drawing(project) }
    fun frame(i: Int) { drawing = drawing.copy(index=i.coerceIn(drawing.project.frames.indices)) }
    private fun replace(p: Pixels) {
        val d = drawing
        val frames = d.project.frames.toMutableList()
        frames[d.index] = d.frame.copy(pixels=p)
        drawing = d.copy(project=d.project.copy(frames=frames))
    }
    fun clear() { snapshot(); replace(IntArray(drawing.frame.pixels.size)) }
    fun duplicate() {
        val d = drawing
        if (d.project.frames.size >= MAX_FRAMES) return alert("Достигнут предел $MAX_FRAMES кадров")
        snapshot()
        val frames = d.project.frames.toMutableList()
        frames.add(d.index+1,d.frame)
        drawing = Drawing(d.project.copy(frames=frames),d.index+1)
    }
    fun remove() {
        val d = drawing
        if (d.project.frames.size==1) return
        snapshot()
        val frames = d.project.frames.toMutableList()
        frames.removeAt(d.index)
        drawing = Drawing(d.project.copy(frames=frames),minOf(d.index,frames.lastIndex))
    }
    private var previous = 0
    fun paint(pos: Int, start: Boolean) {
        if (start) { snapshot(); previous=pos }
        val w = drawing.frame.w
        val p = drawing.frame.pixels.clone()
        val c = if (tool == Tool.ERASE) 0 else color
        if (tool == Tool.FILL) {
            if (!start || p[pos]==c) return
            val old = p[pos]
            val queue = ArrayDeque<Int>()
            fun visit(i: Int) { if (p[i]==old) { p[i]=c; queue.addLast(i) } }
            visit(pos)
            while (queue.isNotEmpty()) {
                val i = queue.removeFirst()
                if (i%w>0) visit(i-1)
                if (i%w<w-1) visit(i+1)
                if (i>=w) visit(i-w)
                if (i<p.size-w) visit(i+w)
            }
        } else {
            val x = previous%w
            val y = previous/w
            val dx = pos%w-x
            val dy = pos/w-y
            val n = maxOf(1,kotlin.math.abs(dx),kotlin.math.abs(dy))
            for (step in 0..n) p[(y+dy*step/n)*w+x+dx*step/n] = c
            previous = pos
        }
        replace(p)
    }
    fun select(next: Calibration) {
        if (next==calibration) return
        val list = profiles.toMutableList()
        val index = list.indexOfFirst { it.name==next.name }
        if (index<0) list.add(next) else list[index]=next
        if (profile.dimensions!=next.map.dimensions && !canUndo && drawing.project.frames.size==1 &&
            drawing.frame.pixels.all { it==0 }) drawing=Drawing(blankProject(next.map))
        calibration=next
        profiles=list
        store.profiles(list,next.name)
    }
    fun removeCalibration() {
        if (profiles.size<=1) return
        profiles=profiles.filterNot { it.name==calibration.name }
        calibration=profiles.first()
        store.profiles(profiles,calibration.name)
    }
    fun change(p: Profile) {
        select(calibration.copy(map=p))
        log.add("Карта ${p.status} · ${p.buffer} · ${p.verified.size} из ${p.size}")
    }
    fun observe(test: String, text: String) {
        val last = ble.state.value
        notes = ("${OffsetDateTime.now()} · ${last.selected?.address ?: "локально"} · $test\n" +
            "Последняя попытка: ${last.lastTest.ifEmpty { "нет" }}\n$text\n\n"+notes).take(20000)
        store.notes(notes)
        alert("Наблюдение записано")
    }
    private fun work(block: suspend () -> Unit) {
        if (working) return alert("Дождитесь завершения операции")
        working = true
        viewModelScope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { alert(e.message ?: "Не удалось выполнить операцию") }
            finally { working=false }
        }
    }
    private suspend fun refresh() {
        library = withContext(Dispatchers.IO) {
            store.list().mapNotNull { f -> runCatching { f to store.read(f) }.getOrNull() }
        }
    }
    init { work { refresh() } }
    fun save(title: String,source:Project=drawing.project) {
        val d = drawing
        val project = source.copy(name=title.trim().ifBlank { "Рисунок" }.take(50))
        work {
            withContext(Dispatchers.IO) { store.save(project) }
            if (drawing === d && source === d.project) drawing=d.copy(project=project)
            refresh()
            alert("«${project.name}» в библиотеке")
        }
    }
    fun delete(file: File) = work {
        withContext(Dispatchers.IO) { check(file.delete()) { "Не удалось удалить рисунок" } }
        refresh()
    }
    fun importMedia(uri: Uri, title:String) {
        val opts=options
        val p=profile
        work {
            val project = withContext(Dispatchers.IO) {
                val data = resolver.openInputStream(uri)?.bounded(16*1024*1024) ?: error("Файл недоступен")
                val frames = loadMedia(data,opts,p.cols,p.lines)
                val label=title.trim().ifBlank { if (frames.size>1) "GIF" else "Изображение" }
                Project(label.take(50),frames,store.original(data)).also { store.save(it) }
            }
            refresh()
            alert("«${project.name}» добавлено в «Мои работы»")
        }
    }
    fun loadProfile(uri: Uri) = work {
        val p = withContext(Dispatchers.IO) {
            parseCalibration(resolver.openInputStream(uri)?.bounded(128*1024)?.decodeToString() ?: error("Профиль недоступен"))
        }
        var name=p.name
        var n=2
        while (profiles.any { it.name==name }) name=p.name.take(54)+" "+n++
        select(p.copy(name=name))
        alert("Профиль загружен · $name")
    }
    fun exportPackage(uri:Uri,content:String) = work {
        withContext(Dispatchers.IO) {
            val out=resolver.openOutputStream(uri,"wt") ?: error("Запись недоступна")
            out.bufferedWriter().use { it.write(content) }
        }
        alert("Пакет Home Assistant сохранён")
    }
    fun export(uri: Uri, onlyProfile: Boolean) = work {
        val snapshot = ble.state.value
        val current = calibration
        val observations = notes
        withContext(Dispatchers.IO) {
            val output = if (onlyProfile) current.json().toString(2) else report(snapshot,current,observations,log)
            val stream = resolver.openOutputStream(uri,"wt") ?: error("Запись недоступна")
            stream.bufferedWriter().use { it.write(output) }
        }
        alert("Файл сохранён")
    }
    override fun onCleared() = ble.close()
}
