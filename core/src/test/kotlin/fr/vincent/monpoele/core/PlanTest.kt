package fr.vincent.monpoele.core

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

private val ALL = (0..6).toSet()
private val WEEKDAYS = (0..4).toSet()
private val WEEKEND = setOf(5, 6)

private fun program(name: String, days: Set<Int>, start: String, end: String, temperature: Int, enabled: Boolean = true): Program {
    fun tick(hour: String) = hour.split(":").let { (h, m) -> h.toInt() * 6 + m.toInt() / 10 }
    return Program(name, name, days, tick(start), tick(end), temperature, enabled)
}

class PlanTest {
    // 23/12/2026 : un mercredi.
    private fun at(day: Int, hour: String) = LocalDateTime.parse("2026-12-%02dT$hour".format(day))

    private val nightAndDay = Plan(listOf(program("Nuit", ALL, "22:00", "07:00", 16), program("Journée", ALL, "07:00", "22:00", 18)))
    private val mornings = Plan(listOf(program("Matin", WEEKDAYS, "06:30", "08:30", 19), program("Soir", WEEKDAYS, "17:00", "22:00", 20)))

    @Test
    fun `16 la nuit et 18 le jour - le poele reste allume et seule la temperature change`() {
        assertNull(nightAndDay.problem())
        assertTrue(nightAndDay.continuous)
        assertEquals(emptyList<StoveSlot>(), nightAndDay.toStove())

        assertEquals(16, nightAndDay.current(at(23, "06:59"))!!.temperature)
        assertEquals(at(22, "22:00"), nightAndDay.current(at(23, "06:59"))!!.at)
        assertEquals(18, nightAndDay.current(at(23, "07:00"))!!.temperature)
        assertEquals(Step(at(23, "22:00"), 16, nightAndDay.programs[0], ignition = false), nightAndDay.next(at(23, "07:00")))
    }

    @Test
    fun `des periodes qui se suivent n'eteignent pas le poele entre deux`() {
        val plan = Plan(listOf(program("Matin", ALL, "06:00", "09:00", 20), program("Journée", ALL, "09:00", "18:00", 18), program("Soir", ALL, "18:00", "23:00", 20)))
        assertEquals(listOf(StoveSlot(ALL, 36, 138)), plan.toStove())
    }

    @Test
    fun `une periode qui passe minuit est coupee en deux, comme dans la notice`() {
        val plan = Plan(listOf(program("Nuit", setOf(0), "17:00", "06:00", 18)))
        assertEquals(listOf(StoveSlot(setOf(1), 0, 36), StoveSlot(setOf(0), 102, 144)), plan.toStove())
        assertTrue(plan.programs[0].endsNextDay)
        // Du dimanche au lundi aussi.
        assertEquals(setOf(0), Plan(listOf(program("Nuit", setOf(6), "17:00", "06:00", 18))).toStove()[0].days)
    }

    @Test
    fun `finir a minuit ne deborde pas sur le lendemain`() {
        val evening = program("Soir", ALL, "17:00", "00:00", 20)
        assertFalse(evening.endsNextDay)
        assertEquals(listOf(StoveSlot(ALL, 102, 144)), Plan(listOf(evening)).toStove())
    }

    @Test
    fun `pendant un arret la temperature du prochain allumage est preparee`() {
        val pause = mornings.current(at(23, "08:30"))!!
        assertEquals(Step(at(23, "08:30"), 20, null, ignition = false), pause)
        val evening = mornings.next(at(23, "08:30"))!!
        assertEquals(at(23, "17:00"), evening.at)
        assertTrue(evening.ignition)
        // Vendredi soir : la température du lundi matin part tout de suite.
        assertEquals(19, mornings.current(at(25, "22:00"))!!.temperature)
        assertEquals(at(28, "06:30"), mornings.next(at(26, "12:00"))!!.at)
    }

    @Test
    fun `les jours aux memes horaires partagent un programme`() {
        val plan = mornings.copy(programs = mornings.programs + program("Week-end", WEEKEND, "08:00", "23:00", 20))
        assertEquals(listOf(StoveSlot(WEEKDAYS, 39, 51), StoveSlot(WEEKEND, 48, 138), StoveSlot(WEEKDAYS, 102, 132)), plan.toStove())
    }

    @Test
    fun `refuse les chevauchements, y compris apres minuit`() {
        val plan = Plan(listOf(program("Nuit", setOf(6), "22:00", "07:00", 16), program("Matin", setOf(0), "06:30", "08:00", 19)))
        assertEquals("Se chevauche avec « Nuit » le lundi à 06:30.", plan.problem())
        assertNull(plan.copy(programs = plan.programs.map { if (it.name == "Nuit") it.copy(enabled = false) else it }).problem())
    }

    @Test
    fun `refuse plus de 6 horaires differents`() {
        val seven = Plan((0..6).map { program("P$it", setOf(it), "0$it:00", "12:00", 19) })
        assertTrue(seven.problem()!!.contains("6 allumages"))
    }

    @Test
    fun `planning vide ou desactive`() {
        for (plan in listOf(Plan(), mornings.copy(enabled = false), Plan(mornings.programs.map { it.copy(enabled = false) }))) {
            assertFalse(plan.isActive)
            assertEquals(emptyList<StoveSlot>(), plan.toStove())
            assertNull(plan.current(at(23, "12:00")))
            assertNull(plan.next(at(23, "12:00")))
        }
    }

    @Test
    fun `une seule periode en continu`() {
        val plan = Plan(listOf(program("Toujours", ALL, "00:00", "00:00", 18)))
        assertTrue(plan.continuous)
        assertEquals(18, plan.current(at(23, "12:00"))!!.temperature)
        assertEquals(plan.current(at(23, "12:00")), plan.current(at(24, "03:00")))
        assertNull(plan.next(at(23, "12:00")))
    }
}
