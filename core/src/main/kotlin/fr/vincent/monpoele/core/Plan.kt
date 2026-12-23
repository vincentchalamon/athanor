package fr.vincent.monpoele.core

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Le poêle compte par pas de 10 minutes : 144 par jour, 1008 par semaine (lundi 0 h = 0). */
const val DAY = 144
const val WEEK = 7 * DAY

val DAY_NAMES = listOf("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche")

fun hour(tick: Int): String = "%02d:%d0".format(tick / 6 % 24, tick % 6)

/** Une période de chauffe. Une fin inférieure ou égale au début tombe le lendemain. */
@Serializable
data class Program(
    val id: String,
    val name: String,
    /** Jours où la période commence, de lundi (0) à dimanche (6). */
    val days: Set<Int>,
    val start: Int,
    val end: Int,
    val temperature: Int,
    val enabled: Boolean = true,
) {
    val length get() = if (end > start) end - start else end + DAY - start
    val endsNextDay get() = start + length > DAY

    internal fun ticks() = days.asSequence().flatMap { day -> (0 until length).map { (day * DAY + start + it) % WEEK } }
}

/** Un programme tel que le poêle le connaît : allumage et arrêt le même jour, sans température. */
@Serializable
data class StoveSlot(val days: Set<Int>, val start: Int, val stop: Int)

/** Changement de température prévu. */
data class Step(
    val at: LocalDateTime,
    val temperature: Int,
    /** Période qui commence, ou null si le poêle s'éteint (la température est alors celle de la période suivante). */
    val program: Program?,
    /** Le poêle s'allume à cet instant. */
    val ignition: Boolean,
) {
    val key get() = "$at/$temperature"
}

@Serializable
data class Plan(val programs: List<Program> = emptyList(), val enabled: Boolean = true) {

    /** Programme en charge de chaque pas de la semaine. */
    private val owners: List<Program?> by lazy {
        arrayOfNulls<Program>(WEEK).also { week ->
            if (enabled) programs.filter { it.enabled }.forEach { p -> p.ticks().forEach { week[it] = p } }
        }.asList()
    }

    /** Vrai si le poêle doit chauffer sans interruption : il n'y a alors ni allumage ni arrêt à programmer. */
    val continuous get() = owners.none { it == null }
    val isActive get() = owners.any { it != null }

    /** Explique pourquoi ce planning n'est pas possible, ou null s'il l'est. */
    fun problem(): String? {
        val week = arrayOfNulls<Program>(WEEK)
        for (p in programs.filter { it.enabled }) {
            if (p.days.isEmpty()) return "Choisis au moins un jour."
            for (tick in p.ticks()) {
                val other = week[tick]
                if (other != null) return "Se chevauche avec « ${other.name} » le ${DAY_NAMES[tick / DAY]} à ${hour(tick % DAY)}."
                week[tick] = p
            }
        }
        val slots = toStove().size
        return if (slots > SLOTS) "Le poêle mémorise $SLOTS allumages différents au maximum, il en faudrait $slots. Utilise les mêmes horaires plusieurs jours." else null
    }

    /**
     * Allumages et arrêts à enregistrer dans le poêle. Les périodes qui se suivent sont réunies, pour que le poêle
     * ne s'éteigne pas entre deux ; minuit coupe un programme en deux (24:00 puis 00:00), comme le demande la notice.
     */
    fun toStove(): List<StoveSlot> {
        if (continuous) return emptyList()
        val days = sortedMapOf<Pair<Int, Int>, MutableSet<Int>>(compareBy({ it.first }, { it.second }))
        for (day in 0..6) {
            var start = -1
            for (t in 0..DAY) {
                val heating = t < DAY && owners[day * DAY + t] != null
                if (heating && start < 0) start = t
                if (!heating && start >= 0) {
                    days.getOrPut(start to t) { sortedSetOf() } += day
                    start = -1
                }
            }
        }
        return days.map { (hours, on) -> StoveSlot(on.toSet(), hours.first, hours.second) }
    }

    /** Température en vigueur à cette date. Pendant un arrêt, c'est celle du prochain allumage. */
    fun current(now: LocalDateTime): Step? {
        if (!isActive) return null
        val tick = now.tick()
        val back = (0 until WEEK).firstOrNull { changesAt(tick - it) }
            ?: return Step(LocalDate.EPOCH.atStartOfDay(), owners[tick]!!.temperature, owners[tick], ignition = false)
        return step(now, -back)
    }

    /** Prochain changement, ou null si la température ne change jamais. */
    fun next(now: LocalDateTime): Step? {
        if (!isActive) return null
        val tick = now.tick()
        return (1..WEEK).firstOrNull { changesAt(tick + it) }?.let { step(now, it) }
    }

    private fun owner(tick: Int) = owners[Math.floorMod(tick, WEEK)]

    private fun changesAt(tick: Int) = owner(tick)?.id != owner(tick - 1)?.id

    private fun step(now: LocalDateTime, offset: Int): Step {
        val tick = now.tick() + offset
        val program = owner(tick)
        val temperature = (program ?: (1..WEEK).firstNotNullOf { owner(tick + it) }).temperature
        val at = now.truncatedTo(ChronoUnit.DAYS).plusMinutes((now.tick() % DAY + offset) * 10L)
        return Step(at, temperature, program, ignition = program != null && owner(tick - 1) == null)
    }

    private fun LocalDateTime.tick() = (dayOfWeek.value - 1) * DAY + (hour * 60 + minute) / 10

    companion object {
        /** Nombre de programmes que le poêle sait mémoriser. */
        const val SLOTS = 6
    }
}
