package fr.vincent.athanor.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vincent.athanor.R
import fr.vincent.athanor.StoveViewModel
import fr.vincent.athanor.UiState
import fr.vincent.athanor.core.CLEAR_ALARM
import fr.vincent.athanor.core.COOLING_MINUTES
import fr.vincent.athanor.core.DAY_NAMES
import fr.vincent.athanor.core.Phase
import fr.vincent.athanor.core.StoveState
import fr.vincent.athanor.core.alarmHelp
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun HomeScreen(ui: UiState, model: StoveViewModel) {
    val stove = ui.stove ?: return
    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp)) {
        if (ui.connectionError != null) Notice("${ui.connectionError} Dernières valeurs connues ci-dessous.", "Réessayer", { model.refreshNow() }, enabled = !ui.refreshing)
        if (stove.alarmed) {
            Alarm(ui, stove, model)
            return@Column
        }
        if (stove.clockDrift.let { it != null && abs(it) >= 5 }) {
            val drift = abs(stove.clockDrift!!)
            val gap = if (drift < 120) "$drift minutes" else if (drift < 2880) "${drift / 60} heures" else "${drift / 1440} jours"
            Notice(
                "L'horloge du poêle ${if (stove.clockDrift!! > 0) "avance" else "retarde"} de $gap : les allumages programmés sont décalés.",
                "Mettre à l'heure", { model.setClock() }, enabled = !ui.sending,
            )
        }
        Glass(stove)
        Setpoint(ui, stove, model)
        PowerSwitch(ui, stove, model)
        Settings(ui, stove, model)
    }
}

/** La vitre du poêle : toujours sombre, elle rougeoie selon la puissance. */
@Composable
private fun Glass(stove: StoveState) {
    val heat by animateFloatAsState(
        when (stove.phase) {
            Phase.RUNNING, Phase.CLEANING -> 0.55f + 0.09f * (stove.actualPower ?: 1)
            Phase.IGNITION -> 0.4f
            Phase.COOLING -> 0.25f
            Phase.STANDBY -> 0.15f
            else -> 0f
        },
        tween(1200), label = "chaleur",
    )
    val flicker = if (heat == 0f) 1f else rememberInfiniteTransition(label = "braise")
        .animateFloat(0.94f, 1.06f, infiniteRepeatable(tween(2600), RepeatMode.Reverse), label = "braise").value
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(Color(0xFF17120F)).drawBehind {
            if (heat == 0f) return@drawBehind
            fun ember(x: Float, width: Float, color: Color, strength: Float) {
                val radius = size.width * width * (0.6f + heat * 0.6f) * strength
                val center = Offset(size.width * x, size.height * 1.12f)
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = heat.coerceAtMost(0.95f)), color.copy(alpha = heat * 0.35f), Color.Transparent), center, radius), radius, center)
            }
            ember(0.5f, 0.75f, Color(0xFFE8590C), flicker)
            ember(0.24f, 0.45f, Color(0xFFFF8A2B), 2f - flicker)
            ember(0.76f, 0.48f, Color(0xFFD9480F), flicker)
            ember(0.52f, 0.34f, Color(0xFFFFC15A), 2f - flicker)
        }.padding(24.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stove.phase.label, color = Color.White, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(stove.roomTemperature?.let(::degrees) ?: "–", color = Color.White, fontSize = 92.sp, lineHeight = 100.sp, style = MaterialTheme.typography.displayLarge)
        Text("dans la pièce", color = Color(0xFFEADFD8), style = MaterialTheme.typography.bodyLarge)
        val details = listOfNotNull(
            stove.actualPower?.takeIf { stove.phase == Phase.RUNNING }?.let { "Puissance $it sur 5" },
            stove.smokeTemperature?.takeIf { stove.phase != Phase.OFF }?.let { "Fumées $it°" },
        )
        if (details.isNotEmpty()) Text(details.joinToString("  ·  "), Modifier.padding(top = 20.dp), Color(0xFFFFF1E6), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun Setpoint(ui: UiState, stove: StoveState, model: StoveViewModel) {
    val setpoint = ui.pendingSetpoint ?: stove.setpoint ?: return
    Panel {
        Stepper({ model.changeSetpoint(-1) }, { model.changeSetpoint(1) }, "la température", ui.fresh, large = true) {
            Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Température voulue", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                Text("$setpoint°", style = MaterialTheme.typography.displaySmall)
                if (ui.pendingSetpoint != null) Text("Envoi au poêle…", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        val next = ui.nextStep
        if (next != null) {
            val time = moment(ui.today, next.at)
            val text = when {
                next.ignition -> "Allumage $time à ${next.temperature}°"
                next.program == null -> "Arrêt $time"
                else -> "$time : ${next.temperature}° (${next.program!!.name})"
            }
            Text(text.replaceFirstChar(Char::uppercase), Modifier.fillMaxWidth().padding(top = 12.dp), MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun PowerSwitch(ui: UiState, stove: StoveState, model: StoveViewModel) {
    var emptied by rememberSaveable { mutableStateOf(false) }
    val mustCheck = stove.canIgnite && ui.brazierToEmpty
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (stove.phase == Phase.OFF && ui.plan.continuous && ui.plan.isActive) {
            Text("Ton planning chauffe en continu : allume le poêle une fois, il restera allumé.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (mustCheck) Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.errorContainer)
                .toggleable(emptied, role = Role.Checkbox) { emptied = it }.padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(emptied, null, Modifier.padding(12.dp))
            Text("Le poêle sort d'une alarme. J'ai vidé et nettoyé le brasier.", color = MaterialTheme.colorScheme.onErrorContainer)
        }
        val busy = ui.sending && ui.pendingSetpoint == null
        when {
            stove.phase == Phase.COOLING && ui.connectionError == null -> Cooling(stove, ui.fresh)
            ui.connectionError != null -> PowerLock("Commande indisponible", "Le poêle doit d'abord répondre.")
            mustCheck && !emptied && !busy -> PowerLock("Allumage bloqué", "Confirme ci-dessus que le brasier est propre.")
            ui.fresh && !stove.canShutDown && !stove.canIgnite -> PowerLock("Commande indisponible", "L'état du poêle est illisible. Nouvel essai dans une minute.")
            else -> PowerToggle(
                on = stove.canShutDown,
                busy = busy || !ui.fresh,
                enabled = ui.fresh,
                label = if (stove.canShutDown) "Poêle allumé" else "Poêle éteint",
            ) {
                if (stove.canShutDown) model.shutDown() else model.ignite(emptied)
                emptied = false
            }
        }
    }
}

/** MCZ n'autorise pas l'allumage à distance tant que le poêle refroidit. */
@Composable
private fun Cooling(stove: StoveState, fresh: Boolean) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val end = stove.coolingEnd ?: return
    val total = COOLING_MINUTES * 60_000L
    val left = (end - now).coerceIn(0, total)
    val minutes = (left + 59_999) / 60_000
    val reason = when {
        left > 0 -> "Rallumage possible dans environ $minutes min."
        !fresh -> "Vérification en cours…"
        else -> "Plus long que prévu, encore un instant."
    }
    PowerLock("Le poêle refroidit", reason, cold) { Countdown(minutes, left.toFloat() / total, cold) }
}

@Composable
private fun Settings(ui: UiState, stove: StoveState, model: StoveViewModel) {
    val enabled = ui.fresh && !ui.sending
    Panel {
        stove.power?.let { power ->
            Text("Puissance", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
            Choices((1..5).map { it to "$it" }, power, enabled, { "Puissance $it" }) { model.setPower(it) }
        }
        stove.fan?.let { fan ->
            Text("Ventilation", Modifier.padding(top = 20.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
            Choices(listOf(6 to "Auto") + (0..5).map { it to "$it" }, fan, enabled, { if (it == 6) "Ventilation automatique" else if (it == 0) "Ventilation arrêtée" else "Ventilation $it" }) { model.setFan(it) }
        }
        stove.ecoStop?.let { eco ->
            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp).toggleable(eco, enabled, Role.Switch) { model.setEcoStop(it) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 16.dp)) {
                    Text("Eco Stop", style = MaterialTheme.typography.titleMedium)
                    Text("S'éteint quand il fait 1° de trop, se rallume quand il manque 1°.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(eco, null, enabled = enabled)
            }
            val delay = stove.ecoDelay
            if (eco && delay != null) {
                // Envoyé une seule fois, quand le doigt se lève.
                var chosen by remember(delay) { mutableFloatStateOf(delay.toFloat()) }
                Text("Délai avant l'arrêt : ${chosen.roundToInt()} min", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
                Slider(
                    chosen, { chosen = it }, Modifier.semantics { contentDescription = "Délai Eco Stop en minutes" }, enabled, 1f..30f,
                    onValueChangeFinished = { if (chosen.roundToInt() != delay) model.setEcoDelay(chosen.roundToInt()) },
                )
            }
        }
    }
}

@Composable
private fun Alarm(ui: UiState, stove: StoveState, model: StoveViewModel) {
    val helps = stove.alarms.ifEmpty { listOf("") }.map(::alarmHelp)
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(28.dp), color = colors.errorContainer, contentColor = colors.onErrorContainer) {
        Column(Modifier.fillMaxWidth().padding(24.dp), Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_warning), null, Modifier.size(28.dp))
                Text(
                    if (stove.alarms.isEmpty()) "Alarme" else "Alarme ${stove.alarms.joinToString()}",
                    Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium,
                )
            }
            for (help in helps) {
                Text(help.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                Text(help.cause, style = MaterialTheme.typography.bodyLarge)
            }
            Text("L'allumage est bloqué tant que l'alarme n'est pas levée.", style = MaterialTheme.typography.titleMedium)
        }
    }
    Panel {
        Text("Que faire", Modifier.padding(bottom = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        (helps.flatMap { it.steps }.distinct() + CLEAR_ALARM).forEachIndexed { i, step ->
            Row(Modifier.padding(top = 14.dp).semantics(mergeDescendants = true) {}) {
                Box(Modifier.size(30.dp).clip(CircleShape).background(colors.primaryContainer), Alignment.Center) {
                    Text("${i + 1}", color = colors.onPrimaryContainer, style = MaterialTheme.typography.labelLarge)
                }
                Text(step, Modifier.padding(start = 14.dp, top = 3.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (stove.slots.isNotEmpty()) Text(
            "Attention : une fois l'alarme levée, le poêle peut se rallumer seul à la prochaine heure programmée. Vide le brasier avant.",
            Modifier.padding(top = 18.dp), colors.error, style = MaterialTheme.typography.titleMedium,
        )
        Text("Si l'alarme revient", Modifier.padding(top = 20.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
        for (text in helps.map { it.ifItReturns }.distinct()) Text(text, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    }
    WideButton("Vérifier le poêle", { model.refreshNow() }, busy = ui.refreshing)
    stove.roomTemperature?.let { Text("Il fait ${degrees(it)} dans la pièce.", Modifier.fillMaxWidth(), colors.onSurfaceVariant, textAlign = TextAlign.Center) }
}

fun degrees(value: Double) = (if (value % 1 == 0.0) "${value.toInt()}" else "$value".replace('.', ',')) + "°"

private fun moment(now: LocalDateTime, at: LocalDateTime): String {
    val time = "%02d:%02d".format(at.hour, at.minute)
    return when (at.toLocalDate()) {
        now.toLocalDate() -> "à $time"
        now.toLocalDate().plusDays(1) -> "demain à $time"
        else -> "${DAY_NAMES[at.dayOfWeek.value - 1]} à $time"
    }
}
