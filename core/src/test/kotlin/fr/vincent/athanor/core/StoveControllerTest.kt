package fr.vincent.athanor.core

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class StoveControllerTest {
    private val paris = StoveController.STOVE_ZONE
    private val cloud = FakeCloud()
    private val store = MemoryStore()
    private var clock = LocalDateTime.parse("2026-12-23T12:13:00")
    private val stove = controller()

    private fun controller() = StoveController(store, cloud.url, { clock.atZone(paris).toInstant() }, {})
    private fun login() = stove.login(" moi@exemple.fr ", "secret")
    private fun refused(message: String, action: () -> Unit) {
        val e = assertThrows(StoveException::class.java) { action() }
        assertTrue(message in e.message!!, e.message)
    }

    private val night = Program("n", "Nuit", (0..6).toSet(), 132, 42, 16)
    private val day = Program("j", "Journée", (0..6).toSet(), 42, 132, 18)

    @AfterEach
    fun stop() = cloud.close()

    // ---------- lecture ----------

    @Test
    fun `lit l'etat du vrai poele`() {
        cloud.memory += mapOf(33017 to 0x12, 33018 to 0x13) // 12:13
        val state = login()
        assertEquals("Poêle salon", state.name)
        assertEquals(Phase.OFF, state.phase)
        assertEquals(19, state.setpoint)
        assertEquals(5 to 35, state.minSetpoint to state.maxSetpoint)
        assertEquals(listOf<Any?>(1, 6, true, 5), listOf(state.power, state.fan, state.ecoStop, state.ecoDelay))
        assertEquals(0, state.clockDrift)
        assertTrue(state.canIgnite)
        assertFalse(state.canShutDown)
        assertEquals("moi@exemple.fr", stove.account!!.email)
    }

    @Test
    fun `reprend les programmes deja dans le poele`() {
        login()
        assertEquals(listOf(132 to 42, 42 to 132), stove.plan.programs.map { it.start to it.end })
        assertTrue(stove.plan.programs.none { it.enabled })
        assertTrue(cloud.writes.isEmpty())
    }

    @Test
    fun `mauvais mot de passe`() {
        cloud.password = "autre"
        refused("Vérifie l'e-mail") { login() }
        assertNull(stove.account)
    }

    @Test
    fun `se reconnecte seul quand le jeton expire, meme apres un redemarrage de l'application`() {
        login()
        cloud.token = "jeton-2"
        assertEquals(Phase.OFF, controller().refresh().phase)
        assertEquals(2, cloud.logins)
    }

    @Test
    fun `signale un poele hors ligne ou un serveur en panne`() {
        login()
        cloud.online = false
        refused("ne répond pas") { stove.refresh() }
        cloud.broken = true
        refused("en panne") { stove.refresh() }
        assertNotNull(stove.lastState)
    }

    // ---------- alarmes ----------

    @Test
    fun `montre A03 A05 et A09, que le masque du registre cache`() {
        login()
        for ((bits, codes) in mapOf(64 to listOf("A05"), 32 to listOf("A03"), 1 to listOf("A09"), 16 to listOf("A02"), 72 to listOf("A01", "A05"))) {
            cloud.set(status = 9, alarm = bits)
            assertEquals(codes, stove.refresh().alarms)
        }
    }

    @Test
    fun `garde le code vu quand le poele l'oublie`() {
        login()
        cloud.set(status = 8, alarm = 8)
        stove.refresh()
        cloud.set(status = 9, alarm = 0)
        assertEquals(listOf("A01"), stove.refresh().alarms)
        cloud.healthy()
        assertEquals(emptyList<String>(), stove.refresh().alarms)
    }

    @Test
    fun `aucun allumage possible en alarme, ni aucun autre envoi`() {
        login()
        // L'écran croit le poêle éteint ; l'alarme arrive juste avant l'appui.
        for ((status, alarm) in listOf(8 to 8, 9 to 0, 9 to 64, 0 to 16)) {
            cloud.set(status, alarm)
            refused("Poêle en alarme") { stove.ignite(brazierEmptied = true) }
            refused("Poêle en alarme") { stove.setSetpoint(22) }
            refused("Poêle en alarme") { stove.sendPlan() }
        }
        assertTrue(cloud.writes.isEmpty())
    }

    @Test
    fun `aucun allumage si l'etat est illisible ou inconnu`() {
        login()
        for ((status, alarm) in listOf(0x8000 to 0, 0 to 0x8000, 42 to 0)) {
            cloud.set(status, alarm)
            refused("illisible") { stove.ignite(brazierEmptied = true) }
        }
        cloud.set(status = 6)
        refused("extinction en cours") { stove.ignite(brazierEmptied = true) }
        assertTrue(cloud.writes.isEmpty())
    }

    @Test
    fun `apres une alarme, exige un brasier vide jusqu'au retour en marche normale`() {
        login()
        cloud.set(status = 9, alarm = 16)
        stove.refresh()
        cloud.healthy()
        refused("brasier") { stove.ignite(brazierEmptied = false) }
        assertTrue(cloud.writes.isEmpty())

        assertEquals(Phase.IGNITION, stove.ignite(brazierEmptied = true).phase)
        assertTrue(stove.brazierToEmpty) // l'allumage peut encore échouer
        cloud.set(status = 4)
        stove.refresh()
        assertFalse(stove.brazierToEmpty)
    }

    // ---------- commandes ----------

    @Test
    fun `allume puis eteint`() {
        login()
        assertEquals(Phase.IGNITION, stove.ignite(brazierEmptied = false).phase)
        assertEquals(Phase.COOLING, stove.shutDown().phase)
        assertEquals(listOf(mapOf(232 to 85), mapOf(232 to 170)), cloud.writes)
        refused("extinction en cours") { stove.shutDown() }
    }

    @Test
    fun `retient le debut du refroidissement jusqu'a l'extinction`() {
        login()
        cloud.set(status = 4)
        val start = clock.atZone(paris).toInstant().toEpochMilli()
        assertEquals(start, stove.shutDown().coolingSince)

        clock = clock.plusMinutes(3)
        cloud.set(status = 0x8000) // lecture ratée
        stove.refresh()
        cloud.set(status = 6)
        assertEquals(start + 10 * 60_000, controller().refresh().coolingEnd)

        clock = clock.plusMinutes(20) // plus long que prévu : seul le poêle débloque l'allumage
        assertFalse(stove.refresh().canIgnite)
        cloud.set(status = 0)
        assertNull(stove.refresh().coolingSince)
        assertTrue(stove.lastState!!.canIgnite)
    }

    @Test
    fun `estime le debut d'un refroidissement commence entre deux lectures`() {
        login()
        // minutes depuis la lecture précédente -> secondes restantes affichées
        for ((gap, left) in listOf(0L to 600L, 1L to 588L, 5L to 540L, 10L to 480L, 180L to 480L)) {
            cloud.set(status = 4)
            stove.refresh()
            clock = clock.plusMinutes(gap)
            cloud.set(status = 6)
            val state = stove.refresh()
            assertEquals(left, (state.coolingEnd!! - state.readAt) / 1000, "$gap min")
        }
    }

    @Test
    fun `signale un poele qui ignore la commande`() {
        login()
        cloud.deaf = true
        refused("n'a pas réagi") { stove.ignite(brazierEmptied = false) }
        cloud.set(status = 4)
        refused("n'a pas réagi") { stove.shutDown() }
    }

    @Test
    fun `regle la consigne dans les limites du poele`() {
        login()
        assertEquals(21, stove.setSetpoint(21).setpoint)
        refused("refusée") { stove.setSetpoint(36) }
        assertEquals(listOf(mapOf(FakeCloud.SETPOINT_AT to 21)), cloud.writes)
    }

    @Test
    fun `remet le poele a l'heure`() {
        login()
        clock = LocalDateTime.parse("2027-03-28T08:05:00")
        assertTrue(stove.refresh().clockDrift!! < -1000)
        assertEquals(0, stove.setClock().clockDrift)
        assertEquals(mapOf(33017 to 0x08, 33018 to 0x05, 33016 to 7, 33019 to 0x28, 33020 to 0x03, 33021 to 0x27), cloud.writes.single())
    }

    @Test
    fun `limite les ecritures quotidiennes, sans jamais bloquer l'arret`() {
        login()
        repeat(StoveController.MAX_WRITES) { stove.setSetpoint(18 + it % 2) }
        refused("demain") { stove.setSetpoint(20) }
        stove.ignite(brazierEmptied = true)
        stove.shutDown()
        clock = clock.plusDays(1)
        cloud.healthy()
        stove.setSetpoint(20)
    }

    // ---------- planning ----------

    @Test
    fun `envoie les horaires au poele, en n'ecrivant que les differences`() {
        login()
        val evening = Program("s", "Soir", (0..4).toSet(), 102, 132, 20)
        stove.savePlan(Plan(listOf(evening)))
        assertFalse(stove.isPlanInStove(stove.refresh()))

        val state = stove.sendPlan()
        assertEquals(listOf(StoveSlot((0..4).toSet(), 102, 132)), state.slots)
        assertEquals(mapOf(32826 to 102, 32827 to 132, 32833 to 0, 32834 to 0, 32825 to 1), cloud.writes[0])
        assertEquals(20, state.setpoint) // la température du soir est déjà prête

        cloud.writes.clear()
        stove.sendPlan()
        assertTrue(cloud.writes.isEmpty())

        stove.savePlan(Plan(listOf(evening.copy(enabled = false))))
        assertEquals(emptyList<StoveSlot>(), stove.sendPlan().slots)
        assertEquals(listOf(mapOf(32825 to 0)), cloud.writes)
    }

    @Test
    fun `change la temperature a l'heure dite, une seule fois`() {
        login()
        stove.savePlan(Plan(listOf(night, day)))
        assertEquals(18, stove.sendPlan().setpoint)
        assertEquals(LocalDateTime.parse("2026-12-23T22:00").atZone(paris).toInstant(), stove.nextWakeUp())

        stove.setSetpoint(21) // réglage manuel : il tient jusqu'à 22 h
        clock = LocalDateTime.parse("2026-12-23T21:59:00")
        assertEquals(21, stove.applyPlannedTemperature(stove.refresh()).setpoint)
        clock = LocalDateTime.parse("2026-12-23T22:00:00")
        assertEquals(16, stove.applyPlannedTemperature(stove.refresh()).setpoint)
        // Téléphone éteint toute la nuit : rattrapage au réveil.
        clock = LocalDateTime.parse("2026-12-24T09:41:00")
        assertEquals(18, controller().let { it.applyPlannedTemperature(it.refresh()) }.setpoint)
    }

    @Test
    fun `attend la fin de l'alarme pour envoyer la temperature`() {
        login()
        stove.savePlan(Plan(listOf(night, day)))
        cloud.set(status = 9, alarm = 64)
        stove.applyPlannedTemperature(stove.refresh())
        assertTrue(cloud.writes.isEmpty())
        cloud.healthy()
        assertEquals(18, stove.applyPlannedTemperature(stove.refresh()).setpoint)
    }

    @Test
    fun `verifie que l'allumage programme a reussi`() {
        login()
        stove.savePlan(Plan(listOf(Program("s", "Soir", (0..6).toSet(), 102, 132, 20))))
        fun wake(at: String): String {
            clock = LocalDateTime.parse(at)
            return stove.nextWakeUp()!!.atZone(paris).toLocalDateTime().toString()
        }
        assertEquals("2026-12-23T17:00", wake("2026-12-23T12:00:00"))
        assertEquals("2026-12-23T17:25", wake("2026-12-23T17:00:00"))
        assertEquals("2026-12-23T22:00", wake("2026-12-23T17:25:00"))
        assertEquals("2026-12-24T17:00", wake("2026-12-23T22:00:00"))
    }

    @Test
    fun `respecte l'heure locale au changement d'heure`() {
        login()
        stove.savePlan(Plan(listOf(night, day)))
        clock = LocalDateTime.parse("2027-03-27T23:00:00")
        // 7 h, heure d'été : 5 h UTC (6 h la veille).
        assertEquals("2027-03-28T05:00:00Z", stove.nextWakeUp().toString())
    }

    @Test
    fun `la deconnexion efface tout`() {
        login()
        stove.logout()
        assertTrue(store.values.isEmpty())
        refused("Connecte-toi") { stove.refresh() }
    }
}
