package fr.vincent.monpoele

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.vincent.monpoele.core.Phase
import fr.vincent.monpoele.core.Plan
import fr.vincent.monpoele.core.Program
import fr.vincent.monpoele.core.Step
import fr.vincent.monpoele.core.StoveException
import fr.vincent.monpoele.core.StoveState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

data class UiState(
    val email: String? = null,
    /** Dernier état connu ; [fresh] dit s'il vient d'être lu. */
    val stove: StoveState? = null,
    val fresh: Boolean = false,
    val plan: Plan = Plan(),
    val planInStove: Boolean = true,
    val today: LocalDateTime = LocalDateTime.MIN,
    val currentStep: Step? = null,
    val nextStep: Step? = null,
    val brazierToEmpty: Boolean = false,
    val refreshing: Boolean = false,
    /** Une commande est en route vers le poêle. */
    val sending: Boolean = false,
    /** Consigne choisie, pas encore confirmée par le poêle. */
    val pendingSetpoint: Int? = null,
    /** Le poêle ou le serveur ne répond pas. */
    val connectionError: String? = null,
    /** Message ponctuel à montrer une fois. */
    val message: String? = null,
)

class StoveViewModel(application: Application) : AndroidViewModel(application) {
    private val controller = application.stove
    private val _ui = MutableStateFlow(UiState().withMemory())
    val ui = _ui.asStateFlow()
    /** Programme en cours de saisie. Gardé ici pour survivre à une rotation ou à un changement de thème. */
    var editing by mutableStateOf<Program?>(null)
    private var setpointJob: Job? = null

    init {
        Background.schedule(application)
    }

    private fun UiState.withMemory(): UiState {
        val stove = controller.lastState
        return copy(
            email = controller.account?.email,
            stove = stove,
            plan = controller.plan,
            planInStove = stove == null || controller.isPlanInStove(stove),
            today = controller.today,
            currentStep = controller.currentStep,
            nextStep = controller.nextStep,
            brazierToEmpty = controller.brazierToEmpty,
        )
    }

    /** Vrai si une lecture rapprochée est utile. */
    suspend fun refresh(): Boolean {
        _ui.update { it.copy(refreshing = true) }
        withContext(Dispatchers.IO) {
            try {
                val state = controller.refresh()
                Notifications.showAlarm(getApplication(), state)
                // Rattrapage, si le téléphone était éteint à l'heure du changement.
                controller.applyPlannedTemperature(state)
                _ui.update { it.withMemory().copy(fresh = true, connectionError = null) }
            } catch (e: StoveException) {
                _ui.update { it.withMemory().copy(fresh = false, connectionError = e.message) }
            }
        }
        _ui.update { it.copy(refreshing = false) }
        return _ui.value.stove?.phase in listOf(Phase.IGNITION, Phase.COOLING)
    }

    fun refreshNow() = viewModelScope.launch { refresh() }

    private fun send(success: String? = null, action: () -> Unit) = viewModelScope.launch(Dispatchers.IO) {
        _ui.update { it.copy(sending = true) }
        val message = try {
            action()
            success
        } catch (e: StoveException) {
            e.message
        }
        _ui.update { it.withMemory().copy(sending = false, message = message) }
    }

    fun login(email: String, password: String) = send {
        controller.login(email, password)
        _ui.update { it.copy(fresh = true, connectionError = null) }
        Background.schedule(getApplication())
    }

    fun logout() = send {
        controller.logout()
        _ui.value = UiState()
        Background.schedule(getApplication())
    }

    fun ignite(brazierEmptied: Boolean) = send { controller.ignite(brazierEmptied) }
    fun shutDown() = send { controller.shutDown() }
    fun setPower(level: Int) = send { controller.setPower(level) }
    fun setFan(level: Int) = send { controller.setFan(level) }
    fun setEcoStop(on: Boolean) = send { controller.setEcoStop(on) }
    fun setEcoDelay(minutes: Int) = send { controller.setEcoDelay(minutes) }
    fun setClock() = send("Le poêle est à l'heure.") { controller.setClock() }

    /** Plusieurs appuis rapprochés ne font qu'un seul envoi. */
    fun changeSetpoint(by: Int) {
        val stove = _ui.value.stove ?: return
        val target = ((_ui.value.pendingSetpoint ?: stove.setpoint ?: return) + by).coerceIn(stove.minSetpoint, stove.maxSetpoint)
        _ui.update { it.copy(pendingSetpoint = target) }
        setpointJob?.cancel()
        setpointJob = viewModelScope.launch {
            delay(1200)
            send { if (target != controller.lastState?.setpoint) controller.setSetpoint(target) }.join()
            _ui.update { if (it.pendingSetpoint == target) it.copy(pendingSetpoint = null) else it }
        }
    }

    fun save(program: Program) = changePlan { plan ->
        plan.copy(programs = plan.programs.filter { it.id != program.id } + program)
    }

    fun delete(program: Program) = changePlan { plan -> plan.copy(programs = plan.programs - program) }

    fun enablePlan(on: Boolean) = changePlan { it.copy(enabled = on) }

    private fun changePlan(change: (Plan) -> Plan) = send {
        val plan = change(controller.plan)
        controller.savePlan(plan.copy(programs = plan.programs.sortedBy { it.start }))
        _ui.update { it.withMemory() }
        Background.schedule(getApplication())
        controller.sendPlan()
    }

    fun sendPlan() = send("Programmes envoyés au poêle.") { controller.sendPlan() }

    fun importPlan() = send {
        controller.importPlan(controller.refresh())
        Background.schedule(getApplication())
    }

    fun messageShown() = _ui.update { it.copy(message = null) }
}
