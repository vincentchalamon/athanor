package fr.vincent.monpoele.core

import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Path
import kotlin.io.path.readText

/** Lecture seule. N'affiche jamais les identifiants. */
fun main() {
    val config = json.parseToJsonElement(Path.of("config.json").readText()).jsonObject
    val controller = StoveController(MemoryStore())
    val state = controller.login(config.getValue("email").jsonPrimitive.content, config.getValue("mdp").jsonPrimitive.content)
    println(state)
    if (state.alarmed) state.alarms.ifEmpty { listOf("") }.forEach { println(alarmHelp(it)) }
    println(controller.plan)
}
