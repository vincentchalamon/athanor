package fr.vincent.athanor.core

import kotlinx.serialization.encodeToString
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

/** Mémoire du téléphone. */
interface Store {
    operator fun get(key: String): String?
    operator fun set(key: String, value: String?)
}

/**
 * Tout ce que l'application sait faire du poêle. Chaque commande relit d'abord son état : une décision de sécurité
 * ne repose jamais sur un affichage périmé. Les appels sont bloquants et ne s'exécutent qu'un à la fois.
 */
class StoveController(
    private val store: Store,
    url: String = MCZ,
    private val now: () -> Instant = Instant::now,
    private val sleep: (Long) -> Unit = Thread::sleep,
) {
    private val client = MicronovaClient(url, sleep)

    /** Heure qu'il est chez le poêle. */
    val today: LocalDateTime get() = ZonedDateTime.ofInstant(now(), STOVE_ZONE).toLocalDateTime()

    val account: Account? get() = load("account")
    val lastState: StoveState? get() = load("state")
    val plan: Plan get() = load("plan") ?: Plan()

    /** Vrai après une alarme, tant que le poêle n'a pas retrouvé une marche normale. */
    val brazierToEmpty: Boolean get() = store["brazierToEmpty"] != null

    /** Température prévue maintenant par le planning, et prochain changement. */
    val currentStep: Step? get() = plan.current(today)
    val nextStep: Step? get() = plan.next(today)

    /** Vrai si la température prévue n'a pas encore été envoyée. */
    val isTemperatureDue: Boolean get() = currentStep?.let { it.key != store["applied"] } ?: false

    /** Le poêle a-t-il en mémoire les horaires du planning ? */
    fun isPlanInStove(state: StoveState) = state.slots.toSet() == plan.toStove().toSet()

    // ---------- compte ----------

    @Synchronized
    fun login(email: String, password: String): StoveState {
        val account = Account(email.trim(), password, UUID.randomUUID().toString())
        val session = guarded { client.connect(account) }
        save("account", account)
        save("session", session)
        return refresh()
    }

    @Synchronized
    fun logout() = KEYS.forEach { store[it] = null }

    // ---------- lecture ----------

    @Synchronized
    fun refresh(): StoveState {
        val buffer = withSession { client.read(it) }
        var state = Reading(load("session")!!, buffer).toState(today, now().toEpochMilli())
        val previous = lastState
        state = state.copy(coolingSince = when (state.phase) {
            Phase.COOLING -> previous?.coolingSince ?: coolingStart(previous?.readAt, state.readAt)
            Phase.UNKNOWN -> previous?.coolingSince // lecture ratée : le décompte continue
            else -> null
        })
        if (state.alarmed) {
            store["brazierToEmpty"] = "1"
            // Une fois l'alarme mémorisée, le poêle peut oublier son code : on garde le dernier vu.
            if (state.alarms.isEmpty()) state = state.copy(alarms = load("alarms") ?: emptyList()) else save("alarms", state.alarms)
        } else if (state.phase != Phase.UNKNOWN) {
            store["alarms"] = null
            if (state.phase == Phase.RUNNING) store["brazierToEmpty"] = null
        }
        save("state", state)
        if (store["plan"] == null) importPlan(state)
        return state
    }

    // ---------- commandes ----------

    /**
     * Allume le poêle. Jamais pendant une alarme, ni après une alarme sans confirmation que le brasier est vide :
     * des granulés non brûlés peuvent exploser au rallumage.
     */
    @Synchronized
    fun ignite(brazierEmptied: Boolean): StoveState {
        val state = readForWriting()
        if (!state.canIgnite) throw StoveException("Le poêle ne peut pas s'allumer maintenant : ${state.phase.label.lowercase()}.")
        if (brazierToEmpty && !brazierEmptied) throw StoveException("Vide et nettoie le brasier avant de rallumer après une alarme.")
        write(mapOf(SWITCH to IGNITE))
        return awaitChange(state)
    }

    @Synchronized
    fun shutDown(): StoveState {
        val state = refresh()
        if (!state.canShutDown) throw StoveException("Le poêle ne peut pas s'éteindre maintenant : ${state.phase.label.lowercase()}.")
        write(mapOf(SWITCH to SHUT_DOWN))
        return awaitChange(state)
    }

    @Synchronized
    fun setSetpoint(degrees: Int): StoveState {
        val state = change(SETPOINT, degrees)
        store["applied"] = currentStep?.key // ce réglage manuel tient jusqu'au prochain changement prévu
        return state
    }

    @Synchronized
    fun setPower(level: Int) = change(POWER, level)

    @Synchronized
    fun setFan(level: Int) = change(FAN, level)

    @Synchronized
    fun setEcoStop(on: Boolean) = change(ECO_STOP, if (on) 1 else 0)

    @Synchronized
    fun setEcoDelay(minutes: Int) = change(ECO_DELAY, minutes)

    @Synchronized
    fun setClock(): StoveState {
        readForWriting()
        write(clockRegisters(today))
        return refresh()
    }

    // ---------- planning ----------

    /** Enregistre le planning sur le téléphone. [sendPlan] le transmet ensuite au poêle. */
    @Synchronized
    fun savePlan(plan: Plan) {
        plan.problem()?.let { throw StoveException(it) }
        save("plan", plan)
    }

    @Synchronized
    fun sendPlan(): StoveState {
        readForWriting()
        val reading = Reading(load("session")!!, withSession { client.read(it) })
        val slots = plan.toStove()
        for (n in 1..Plan.SLOTS) {
            val changed = slotRegisters(n, slots.getOrNull(n - 1)).filter { (key, value) -> reading[key] != value }
            if (changed.isNotEmpty()) write(changed)
        }
        val state = refresh()
        if (!isPlanInStove(state)) throw StoveException("Le poêle n'a pas retenu tous les horaires. Réessaie.", retryable = true)
        return applyPlannedTemperature(state)
    }

    /** Reprend les horaires enregistrés dans le poêle, par exemple après une modification sur son panneau. */
    @Synchronized
    fun importPlan(state: StoveState) {
        val temperature = state.setpoint ?: 20
        val slots = state.slots.map { it to true } + state.disabledSlots.map { it to false }
        save("plan", Plan(slots.mapIndexed { i, (slot, enabled) ->
            Program(UUID.randomUUID().toString(), "Programme ${i + 1}", slot.days, slot.start, slot.stop % DAY, temperature, enabled)
        }))
    }

    /**
     * Envoie la température prévue par le planning, une seule fois par changement : un réglage manuel tient donc
     * jusqu'au suivant. Sans effet pendant une alarme ; elle partira quand l'alarme sera levée.
     */
    @Synchronized
    fun applyPlannedTemperature(state: StoveState): StoveState {
        val step = currentStep ?: return state
        if (!isTemperatureDue || state.alarmed || state.phase == Phase.UNKNOWN) return state
        val updated = if (state.setpoint == step.temperature) state else {
            write(mapOf(SETPOINT to step.temperature))
            refresh()
        }
        store["applied"] = step.key
        return updated
    }

    /** Quand l'application doit se réveiller : au prochain changement, ou peu après un allumage pour vérifier qu'il a réussi. */
    fun nextWakeUp(): Instant? {
        val check = currentStep?.takeIf { it.ignition }?.at?.plusMinutes(IGNITION_CHECK_MINUTES)?.takeIf { it > today }
        val next = nextStep?.at
        return listOfNotNull(check, next).minOrNull()?.atZone(STOVE_ZONE)?.toInstant()
    }

    // ---------- outils ----------

    /**
     * L'arrêt a eu lieu entre les deux dernières lectures, et depuis moins que la durée du refroidissement. On le suppose
     * aux 80 % de cet intervalle : mieux vaut un décompte un peu long, que le poêle écourte, qu'un décompte dépassé.
     */
    private fun coolingStart(previous: Long?, now: Long): Long {
        val longest = COOLING_MINUTES * 60_000L
        val gap = if (previous == null) longest else (now - previous).coerceIn(0, longest)
        return now - gap / 5
    }

    private fun change(key: String, value: Int): StoveState {
        readForWriting()
        write(mapOf(key to value))
        return refresh()
    }

    /** Relit le poêle, et refuse d'aller plus loin s'il est en alarme ou illisible. */
    private fun readForWriting(): StoveState {
        val state = refresh()
        if (state.alarmed) {
            throw StoveException("Poêle en alarme : ${alarmHelp(state.alarms.firstOrNull().orEmpty()).title.lowercase()}. Rien n'est envoyé tant qu'elle n'est pas levée.")
        }
        if (state.phase == Phase.UNKNOWN) throw StoveException("L'état du poêle est illisible, je n'envoie rien. Réessaie.", retryable = true)
        return state
    }

    /** Après une commande marche/arrêt, le poêle met quelques secondes à changer d'état. */
    private fun awaitChange(before: StoveState): StoveState {
        repeat(5) {
            val state = refresh()
            if (state.phase != before.phase) return state
            sleep(2000)
        }
        val state = refresh()
        if (state.phase == before.phase) throw StoveException("Le poêle a reçu la commande mais n'a pas réagi. Vérifie-le, puis réessaie.", retryable = true)
        return state
    }

    private fun write(values: Map<String, Int>) {
        if (SWITCH !in values) countWrite()
        withSession { session ->
            client.write(session, values.mapKeys { (key, _) ->
                session.registers[key] ?: throw StoveException("Ce poêle ne propose pas ce réglage ($key).")
            })
        }
    }

    /** La mémoire du poêle s'use à chaque écriture : garde-fou contre un emballement. L'allumage et l'arrêt n'y touchent pas. */
    private fun countWrite() {
        val day = today.toLocalDate().toString()
        val count = store["writes"]?.takeIf { it.startsWith(day) }?.substringAfter(' ')?.toInt() ?: 0
        if (count >= MAX_WRITES) throw StoveException("$count réglages déjà envoyés aujourd'hui. Pause jusqu'à demain pour ménager la mémoire du poêle.")
        store["writes"] = "$day ${count + 1}"
    }

    private fun <T> withSession(action: (Session) -> T): T = guarded {
        val account = account ?: throw StoveException("Connecte-toi d'abord.", unauthorized = true)
        val known = load<Session>("session")
        try {
            action(known ?: client.connect(account).also { save("session", it) })
        } catch (e: StoveException) {
            if (!e.unauthorized || known == null) throw e
            // Le jeton dure un jour : on se reconnecte une fois.
            action(client.connect(account).also { save("session", it) })
        }
    }

    private fun <T> guarded(action: () -> T): T = try {
        action()
    } catch (e: NoSuchElementException) {
        throw StoveException("Le serveur MCZ a envoyé une réponse incomplète.", retryable = true)
    } catch (e: IllegalArgumentException) {
        throw StoveException("Le serveur MCZ a envoyé une réponse inattendue.", retryable = true)
    }

    private inline fun <reified T> load(key: String): T? =
        store[key]?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() }

    private inline fun <reified T> save(key: String, value: T) {
        store[key] = json.encodeToString(value)
    }

    companion object {
        /** Le poêle est en France : ses horaires ne changent pas quand le téléphone voyage. */
        val STOVE_ZONE: ZoneId = ZoneId.of("Europe/Paris")
        const val MCZ = "https://remote.mcz.it"
        const val MAX_WRITES = 40
        private const val IGNITE = 85
        private const val SHUT_DOWN = 170
        private const val IGNITION_CHECK_MINUTES = 25L
        private val KEYS = listOf("account", "session", "state", "plan", "applied", "alarms", "brazierToEmpty", "writes")
    }
}
