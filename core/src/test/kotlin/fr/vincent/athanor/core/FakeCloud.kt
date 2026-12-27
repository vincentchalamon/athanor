package fr.vincent.athanor.core

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.*
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/** Faux serveur MCZ : la description des registres et l'état de départ viennent du vrai poêle. */
class FakeCloud(port: Int = 0) : AutoCloseable {
    private val fixture = Json.parseToJsonElement(javaClass.getResource("/minta-air-8.json")!!.readText()).jsonObject
    val memory = ConcurrentHashMap(fixture.getValue("buffer").jsonObject.map { (k, v) -> k.toInt() to v.jsonPrimitive.int }.toMap())
    /** Écritures reçues, par adresse. */
    val writes = CopyOnWriteArrayList<Map<Int, Int>>()
    var password = "secret"
    var token = "jeton-1"
    var logins = 0
    var online = true
    var broken = false
    /** Confirme les commandes marche/arrêt sans les exécuter. */
    var deaf = false

    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0)
    val url get() = "http://127.0.0.1:${server.address.port}"

    init {
        server.executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
        server.createContext("/") { x -> runCatching { handle(x) }.onFailure { it.printStackTrace(); x.close() } }
        server.start()
        healthy()
    }

    override fun close() = server.stop(0)

    fun healthy() = set(status = 0, alarm = 0)

    fun set(status: Int, alarm: Int = 0) {
        memory[STATUS_AT] = status
        memory[ALARM_AT] = alarm
    }

    private fun handle(x: HttpExchange) {
        val path = x.requestURI.path
        val text = x.requestBody.readBytes().decodeToString()
        // Pour les essais à la main : curl -d '{"33": 9, "51": 64}' localhost:8098/memory
        if (path == "/memory") {
            if (text.isNotEmpty()) Json.parseToJsonElement(text).jsonObject.forEach { (k, v) -> memory[k.toInt()] = v.jsonPrimitive.int }
            return x.reply(JsonObject(memory.toSortedMap().map { (k, v) -> "$k" to JsonPrimitive(v) }.toMap()))
        }
        if (path == "/online") { online = text == "1"; return x.reply(buildJsonObject { }) }
        if (broken) return x.reply(buildJsonObject { }, 500)
        val body = if (text.isEmpty()) JsonObject(emptyMap()) else Json.parseToJsonElement(text).jsonObject
        if (path == "/appSignup") return x.reply(buildJsonObject { put("id_app", "x") }, 201)
        if (path == "/userLogin") {
            logins++
            return if (body["password"]?.jsonPrimitive?.content == password) x.reply(buildJsonObject { put("token", token) }) else x.reply(buildJsonObject { }, 401)
        }
        if (x.requestHeaders.getFirst("Authorization") != token) return x.reply(buildJsonObject { }, 401)
        when {
            path == "/deviceList" -> x.reply(Json.parseToJsonElement("""{"device":[{"id_device":"d","id_product":"p","name":"Poêle salon"}]}""").jsonObject)
            path == "/deviceGetInfo" -> x.reply(Json.parseToJsonElement("""{"device_info":[{"id_registers_map":"m"}]}""").jsonObject)
            path == "/deviceGetRegistersMap" -> x.reply(buildJsonObject {
                putJsonObject("device_registers_map") {
                    putJsonArray("registers_map") { addJsonObject { put("id", "m"); put("registers", fixture.getValue("registers")) } }
                }
            })
            path == "/deviceGetBufferReading" -> x.reply(buildJsonObject { put("idRequest", "read") })
            path == "/deviceRequestWriting" -> {
                fun ints(key: String) = body.getValue(key).jsonArray.map { it.jsonPrimitive.int }
                require(listOf("BitData", "Endianess", "Masks").all { body.getValue(it).jsonArray.size == ints("Items").size })
                val written = ints("Items").zip(ints("Values")).toMap()
                writes += written
                memory += written
                if (!deaf) when (written[SWITCH_AT]) {
                    85 -> memory[STATUS_AT] = 1
                    170 -> memory[STATUS_AT] = 6
                }
                x.reply(buildJsonObject { put("idRequest", "write") })
            }
            path.startsWith("/deviceJobStatus/") -> x.reply(buildJsonObject {
                put("jobAnswerStatus", if (online) "completed" else "terminated")
                if (online) putJsonObject("jobAnswerData") {
                    if (path.endsWith("/write")) put("Cmd", 1) else {
                        val snapshot = memory.toList()
                        putJsonArray("Items") { snapshot.forEach { add(it.first) } }
                        putJsonArray("Values") { snapshot.forEach { add(it.second) } }
                    }
                }
            })
            else -> x.reply(buildJsonObject { }, 404)
        }
    }

    private fun HttpExchange.reply(body: JsonObject, status: Int = 200) {
        val bytes = body.toString().encodeToByteArray()
        sendResponseHeaders(status, bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }

    companion object {
        const val STATUS_AT = 33
        const val ALARM_AT = 51
        const val SWITCH_AT = 232
        const val SETPOINT_AT = 32893
    }
}

fun main() {
    println("Faux serveur MCZ : ${FakeCloud(8098).url}, mot de passe « secret »")
    Thread.currentThread().join()
}
