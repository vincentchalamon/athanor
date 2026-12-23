package fr.vincent.monpoele.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** Échec dont le message est destiné à être lu tel quel. */
class StoveException(
    message: String,
    /** Réessayer plus tard a une chance d'aboutir. */
    val retryable: Boolean = false,
    /** Le serveur refuse le jeton ou les identifiants. */
    val unauthorized: Boolean = false,
) : Exception(message)

@Serializable
data class Account(val email: String, val password: String, val appId: String)

/** Tout ce qu'il faut pour parler au poêle sans se reconnecter. */
@Serializable
data class Session(
    val token: String,
    val idDevice: String,
    val idProduct: String,
    val name: String,
    val registers: Map<String, Register>,
)

internal val json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

/**
 * Dialogue avec le serveur MCZ (plateforme Micronova Agua IOT).
 * Protocole d'après github.com/vincentwolsink/home_assistant_micronova_agua_iot
 */
internal class MicronovaClient(private val baseUrl: String, private val sleep: (Long) -> Unit) {

    fun connect(account: Account): Session {
        post("/appSignup") {
            put("phone_type", "Android")
            put("phone_id", account.appId)
            put("phone_version", "1.0")
            put("language", "en")
            put("id_app", account.appId)
            put("push_notification_token", account.appId)
            put("push_notification_active", false)
        }
        val token = post("/userLogin", mapOf("local" to "true", "Authorization" to account.appId)) {
            put("email", account.email)
            put("password", account.password)
        }.text("token")

        val device = post("/deviceList", bearer(token)) {}.getValue("device").jsonArray.firstOrNull()?.jsonObject
            ?: throw StoveException("Aucun poêle n'est associé à ce compte. Associe-le d'abord dans Easy Connect.")
        val session = Session(token, device.text("id_device"), device.text("id_product"), device.text("name").trim(), emptyMap())
        val mapId = post("/deviceGetInfo", bearer(token)) { ids(session) }
            .getValue("device_info").jsonArray.first().jsonObject.text("id_registers_map")
        val map = post("/deviceGetRegistersMap", bearer(token)) {
            ids(session)
            put("last_update", "2018-06-03T08:59:54.043")
        }.getValue("device_registers_map").jsonObject.getValue("registers_map").jsonArray
            .map { it.jsonObject }.first { it.text("id") == mapId }
        return session.copy(
            registers = json.decodeFromJsonElement<List<Register>>(map.getValue("registers")).associateBy { it.key.lowercase() },
        )
    }

    /** Valeurs brutes du poêle, par adresse. */
    fun read(session: Session): Map<Int, Int> {
        val job = post("/deviceGetBufferReading", bearer(session.token)) {
            ids(session)
            put("BufferId", 1)
        }
        val answer = await(session, job.text("idRequest"))
        return answer.ints("Items").zip(answer.ints("Values")).toMap()
    }

    /** Écrit plusieurs variables en une commande, et attend la confirmation du poêle. */
    fun write(session: Session, values: Map<Register, Int>) {
        val job = post("/deviceRequestWriting", bearer(session.token)) {
            ids(session)
            put("Protocol", "RWMSmaster")
            putJsonArray("BitData") { values.forEach { _ -> add(8) } }
            putJsonArray("Endianess") { values.forEach { _ -> add("L") } }
            putJsonArray("Items") { values.keys.forEach { add(it.offset) } }
            putJsonArray("Masks") { values.keys.forEach { add(it.mask) } }
            putJsonArray("Values") { values.forEach { (register, value) -> add(register.encode(value)) } }
        }
        if ("Cmd" !in await(session, job.text("idRequest"))) throw StoveException("Le poêle n'a pas confirmé le changement.", retryable = true)
    }

    private fun await(session: Session, job: String): JsonObject {
        for (delay in POLL_DELAYS) {
            sleep(delay)
            val reply = call("GET", "/deviceJobStatus/$job", bearer(session.token), null)
            when (reply["jobAnswerStatus"]?.jsonPrimitive?.content) {
                "completed" -> return reply.getValue("jobAnswerData").jsonObject
                "waiting" -> continue
                else -> break
            }
        }
        throw StoveException("Le poêle ne répond pas. Il est peut-être débranché, ou le Wi-Fi de la maison est coupé.", retryable = true)
    }

    private fun bearer(token: String) = mapOf("local" to "false", "Authorization" to token)

    private fun JsonObjectBuilder.ids(session: Session) {
        put("id_device", session.idDevice)
        put("id_product", session.idProduct)
    }

    private fun post(path: String, headers: Map<String, String> = emptyMap(), body: JsonObjectBuilder.() -> Unit) =
        call("POST", path, headers, buildJsonObject(body))

    private fun call(method: String, path: String, headers: Map<String, String>, body: JsonElement?): JsonObject {
        val http = URI(baseUrl + path).toURL().openConnection() as HttpURLConnection
        try {
            http.requestMethod = method
            http.instanceFollowRedirects = false
            http.connectTimeout = 10_000
            http.readTimeout = 20_000
            val common = mapOf(
                "Accept" to "application/json, text/javascript, */*; q=0.01", "Content-Type" to "application/json",
                "Origin" to "file://", "id_brand" to "1", "customer_code" to EASY_CONNECT,
            )
            (common + headers).forEach { (name, value) -> http.setRequestProperty(name, value) }
            if (body != null) {
                http.doOutput = true
                http.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val status = http.responseCode
            if (status !in 200..299) {
                val refused = status == 401 || status == 403 || (path == "/userLogin" && status < 500)
                throw StoveException(
                    if (refused) "MCZ refuse la connexion. Vérifie l'e-mail et le mot de passe de ton compte Easy Connect."
                    else "Le serveur MCZ est en panne (code $status). Réessaie dans quelques minutes.",
                    retryable = !refused, unauthorized = refused,
                )
            }
            return json.parseToJsonElement(http.inputStream.use { it.readBytes().decodeToString() }).jsonObject
        } catch (_: IOException) {
            throw StoveException("Serveur MCZ injoignable. Vérifie la connexion internet du téléphone.", retryable = true)
        } catch (_: SerializationException) {
            throw StoveException("Le serveur MCZ a envoyé une réponse illisible.", retryable = true)
        } finally {
            http.disconnect()
        }
    }

    private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.content
        ?: throw StoveException("Le serveur MCZ a envoyé une réponse incomplète ($key).", retryable = true)

    private fun JsonObject.ints(key: String) = getValue(key).jsonArray.map { it.jsonPrimitive.int }

    private companion object {
        /** Code de l'application Easy Connect chez Micronova. */
        const val EASY_CONNECT = "354924"
        val POLL_DELAYS = listOf(300L, 500L, 700L, 1000L, 1500L) + List(10) { 2000L }
    }
}
