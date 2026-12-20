package ru.lumen.curtain

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable fun Tabs(items:List<String>,index:Int,select:(Int)->Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Panel).padding(4.dp).selectableGroup()) {
        items.forEachIndexed { i,title ->
            val active = i==index
            Box(Modifier.weight(if (items.size>2 && title.length<=4) .67f else 1f).clip(RoundedCornerShape(12.dp))
                .background(if (active) Mint else Color.Transparent)
                .selectable(active,role=Role.Tab) { select(i) }.heightIn(min=42.dp),
                contentAlignment=Alignment.Center) {
                Text(title,color=if (active) Ink else Muted,fontWeight=FontWeight.SemiBold,fontSize=13.sp)
            }
        }
    }
}

@Composable fun importAction(vm:CurtainModel,open:()->Unit):()->Unit {
    var dialog by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    val picker=rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri!=null) {
            vm.importMedia(uri,name)
            open()
        }
    }
    if (dialog) Sheet("Добавить в «Мои»",{dialog=false},"Выбрать файл",{
        dialog=false
        picker.launch(arrayOf("image/png","image/jpeg","image/gif"))
    }) {
        Info("PNG, JPEG или GIF до 16 МБ. Копия сохранится на телефоне под размер ${vm.profile.dimensions}.")
        OutlinedTextField(name,{name=it.take(50)},singleLine=true,label={Text("Название по желанию")})
        Toggle("Обрезать по краям",vm.options.crop) { vm.options=vm.options.copy(crop=it) }
        Toggle("Сглаживание фото",vm.options.smooth) { vm.options=vm.options.copy(smooth=it) }
        Toggle("Цвет кисти для фона",vm.options.background!=0) {
            vm.options=vm.options.copy(background=if (it) vm.color else 0)
        }
    }
    return { name=""; dialog=true }
}

@Composable fun SaveProject(vm:CurtainModel,project:Project,close:()->Unit) {
    var name by rememberSaveable { mutableStateOf(project.name) }
    Sheet("Сохранить в «Мои»",close,"Сохранить",{vm.save(name,project);close()}) {
        OutlinedTextField(name,{name=it.take(50)},label={Text("Название")},singleLine=true)
        Info("Будет создана копия в галерее на телефоне.")
    }
}
