package ru.lumen.curtain

internal fun lightId(value:String)=value.length<=255 && Regex("light\\.[a-z0-9]+(?:_[a-z0-9]+)*").matches(value)

// Home Assistant package for one Surplife BLE light. Play commands operate
// on the curtain's existing slot. They never upload or replace media.
internal fun homePackage(entity:String,calibration:Calibration):String {
    require(lightId(entity))
    val id=entity.substringAfter('.')
    return buildString {
        appendLine("template:")
        appendLine("  - button:")
        fun button(key:String,label:String,mode:Int,speed:Int) {
            appendLine("      - name: \"$label\"")
            appendLine("        unique_id: svetotochki_${id}_$key")
            appendLine("        press:")
            appendLine("          - action: light.turn_on")
            appendLine("            target:")
            appendLine("              entity_id: $entity")
            appendLine("          - action: surplife_ble.play_animation")
            appendLine("            target:")
            appendLine("              entity_id: $entity")
            appendLine("            data:")
            appendLine("              mode: $mode")
            appendLine("              speed: $speed")
            appendLine("              brightness: ${calibration.brightness}")
        }
        button("play","Анимация гирлянды",1,calibration.speed)
        button("fast","Быстрая анимация",1,100)
        button("first","Первый кадр",2,calibration.speed)
    }
}
