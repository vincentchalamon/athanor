package fr.vincent.athanor.core

import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.LocalDateTime

enum class Phase(val label: String) {
    OFF("Éteint"),
    IGNITION("Allumage en cours"),
    RUNNING("En marche"),
    CLEANING("Nettoyage du brasier"),
    COOLING("Extinction en cours"),
    STANDBY("En veille, il fait assez chaud"),
    ALARM("En alarme"),
    UNKNOWN("État inconnu"),
}

@Serializable
data class StoveState(
    val name: String,
    /** Date de la lecture, en millisecondes. */
    val readAt: Long,
    val phase: Phase,
    /** Codes d'alarme (A01...). Vide hors alarme. */
    val alarms: List<String>,
    val canIgnite: Boolean,
    val canShutDown: Boolean,
    val roomTemperature: Double?,
    val setpoint: Int?,
    val minSetpoint: Int,
    val maxSetpoint: Int,
    val smokeTemperature: Int?,
    /** Puissance réelle, de 1 à 5. */
    val actualPower: Int?,
    val power: Int?,
    /** 0 : arrêt, 1 à 5 : vitesse, 6 : automatique. */
    val fan: Int?,
    val ecoStop: Boolean?,
    /** Minutes avant l'arrêt Eco Stop. */
    val ecoDelay: Int?,
    /** Avance de l'horloge du poêle, en minutes. */
    val clockDrift: Int?,
    /** Programmes actifs dans le poêle. */
    val slots: List<StoveSlot>,
    val disabledSlots: List<StoveSlot>,
    /** Début du refroidissement, tel que vu par l'application, en millisecondes. Le poêle ne le donne pas. */
    val coolingSince: Long? = null,
) {
    val alarmed get() = phase == Phase.ALARM

    /** Fin prévue du refroidissement. Il dure plus longtemps si les fumées restent chaudes : seul [canIgnite] fait foi. */
    val coolingEnd get() = coolingSince?.plus(COOLING_MINUTES * 60_000L)
}

/** Durée fixe de l'extracteur de fumées après un arrêt, d'après la notice. */
const val COOLING_MINUTES = 10

internal const val STATUS = "status_get"
internal const val ALARMS = "alarms_get"
internal const val SWITCH = "status_managed_get"
internal const val SETPOINT = "temp_air_set"
internal const val POWER = "power_set"
internal const val FAN = "vent_main_set"
internal const val ECO_STOP = "eco_stop_set"
internal const val ECO_DELAY = "eco_temp_stop"

private val DAY_KEYS = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")

/** Variables du programme n (1 à 6) pour cette période, ou pour le désactiver. */
internal fun slotRegisters(n: Int, slot: StoveSlot?): Map<String, Int> = buildMap {
    if (slot != null) {
        put("chrono_p${n}_start_set", slot.start)
        put("chrono_p${n}_stop_set", slot.stop)
        DAY_KEYS.forEachIndexed { day, name -> put("chrono_p${n}_day_${name}_set", if (day in slot.days) 1 else 0) }
    }
    put("chrono_p${n}_enable_set", if (slot != null) 1 else 0)
}

internal fun clockRegisters(now: LocalDateTime): Map<String, Int> = mapOf(
    "clock_hour_set" to now.hour,
    "clock_minute_set" to now.minute,
    "calendar_day_week_set" to now.dayOfWeek.value,
    "calendar_day_set" to now.dayOfMonth,
    "calendar_month_set" to now.monthValue,
    "calendar_year_set" to now.year,
)

/** Valeurs du poêle à un instant donné, converties par la description des registres. */
internal class Reading(private val session: Session, private val buffer: Map<Int, Int>) {

    fun number(key: String): Double? {
        val register = session.registers[key] ?: return null
        return buffer[register.offset]?.let(register::decode)
    }

    operator fun get(key: String): Int? = number(key)?.toInt()

    fun toState(now: LocalDateTime, readAt: Long): StoveState {
        val phase = phase()
        val slots = (1..Plan.SLOTS).mapNotNull { n -> slot(n)?.let { it to (this["chrono_p${n}_enable_set"] == 1) } }
        val setpoint = session.registers[SETPOINT]
        return StoveState(
            name = session.name,
            readAt = readAt,
            phase = phase,
            alarms = if (phase == Phase.ALARM) alarmCodes() else emptyList(),
            canIgnite = phase == Phase.OFF && accepts("status_managed_on_enable"),
            canShutDown = accepts("status_managed_off_enable"),
            roomTemperature = number("temp_air_get"),
            setpoint = this[SETPOINT],
            minSetpoint = setpoint?.min?.toInt() ?: 5,
            maxSetpoint = setpoint?.max?.toInt() ?: 35,
            smokeTemperature = this["temp_gas_flue_get"],
            actualPower = this["real_power_get"],
            power = this[POWER],
            fan = this[FAN],
            ecoStop = this[ECO_STOP]?.let { it == 1 },
            ecoDelay = this[ECO_DELAY],
            clockDrift = clock()?.let { Duration.between(now, it).toMinutes().toInt() },
            slots = slots.filter { it.second }.map { it.first },
            disabledSlots = slots.filter { !it.second && it.first.days.isNotEmpty() }.map { it.first },
        )
    }

    private fun phase(): Phase {
        val alarm = this[ALARMS]
        return when (this[STATUS]) {
            8, 9 -> Phase.ALARM
            null -> Phase.UNKNOWN
            else if alarm == null -> Phase.UNKNOWN
            else if alarm != 0 -> Phase.ALARM
            0 -> Phase.OFF
            1, 2, 3 -> Phase.IGNITION
            4 -> Phase.RUNNING
            5 -> Phase.CLEANING
            6 -> Phase.COOLING
            7 -> Phase.STANDBY
            else -> Phase.UNKNOWN
        }
    }

    /**
     * Un bit par alarme. La valeur est lue sans son masque : celui de ce poêle cache A03, A05 et A09, si bien
     * qu'Easy Connect n'affiche aucun code pour elles.
     */
    private fun alarmCodes(): List<String> {
        val register = session.registers[ALARMS] ?: return emptyList()
        val raw = buffer[register.offset]?.takeIf { it != Register.READ_FAILED } ?: return emptyList()
        val names = register.labels.associate { it.value to it.description.trim().substringBefore(' ') }
        return (0..14).map { 1 shl it }.filter { raw and it != 0 }.map { names[it] ?: "n° $it" }.sorted()
    }

    /** Le poêle accepte-t-il cette commande dans son état actuel ? */
    private fun accepts(key: String): Boolean {
        val value = this[key]
        return session.registers[key]?.enabledWhen.orEmpty().any { it.value == value }
    }

    private fun slot(n: Int): StoveSlot? {
        val days = DAY_KEYS.indices.filter { this["chrono_p${n}_day_${DAY_KEYS[it]}_set"] == 1 }.toSet()
        return StoveSlot(days, this["chrono_p${n}_start_set"] ?: return null, this["chrono_p${n}_stop_set"] ?: return null)
    }

    private fun clock(): LocalDateTime? = runCatching {
        LocalDateTime.of(
            this["calendar_year_set"]!!, this["calendar_month_set"]!!, this["calendar_day_set"]!!,
            this["clock_hour_set"]!!, this["clock_minute_set"]!!,
        )
    }.getOrNull()
}
