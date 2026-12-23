package fr.vincent.monpoele.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.vincent.monpoele.StoveViewModel
import fr.vincent.monpoele.UiState
import fr.vincent.monpoele.core.DAY
import fr.vincent.monpoele.core.DAY_NAMES
import fr.vincent.monpoele.core.Plan
import fr.vincent.monpoele.core.Program
import fr.vincent.monpoele.core.hour
import java.util.UUID

private val SHORT_DAYS = listOf("L", "M", "M", "J", "V", "S", "D")

private fun days(days: Set<Int>) = when (days) {
    (0..6).toSet() -> "Tous les jours"
    (0..4).toSet() -> "Du lundi au vendredi"
    setOf(5, 6) -> "Le week-end"
    emptySet<Int>() -> "Aucun jour"
    else -> days.sorted().joinToString { DAY_NAMES[it].take(3) + "." }.replaceFirstChar(Char::uppercase)
}

private fun newProgram(ui: UiState) = Program(UUID.randomUUID().toString(), "", (0..6).toSet(), 7 * 6, 22 * 6, ui.stove?.setpoint ?: 19)

@Composable
fun PlanScreen(ui: UiState, model: StoveViewModel, onEdit: (Program) -> Unit) = Column(
    Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp),
) {
    val plan = ui.plan
    if (!ui.planInStove && !ui.sending) {
        if (ui.stove?.alarmed == true) Notice("Ces horaires seront à envoyer au poêle une fois l'alarme levée.")
        else Notice(
            "Le poêle a d'autres horaires en mémoire que ceux affichés ici.",
            "Envoyer les miens", { model.sendPlan() }, "Prendre ceux du poêle", { model.importPlan() }, ui.fresh,
        )
    }
    if (plan.programs.isEmpty()) {
        Panel {
            Text("Aucun programme", style = MaterialTheme.typography.titleLarge)
            Text("Choisis une température par période, par exemple 16° la nuit et 18° le jour.", Modifier.padding(top = 6.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
        WideButton("Ajouter un programme", { onEdit(newProgram(ui)) })
        return@Column
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
            .toggleable(plan.enabled, !ui.sending, Role.Switch) { model.enablePlan(it) }.padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(if (plan.enabled) "Planning actif" else "Planning en pause", style = MaterialTheme.typography.titleMedium)
            Text(
                when {
                    !plan.enabled -> "Le poêle ne s'allume et ne s'éteint plus tout seul."
                    !plan.isActive -> "Tous les programmes sont désactivés."
                    plan.continuous -> "Chauffe en continu, seule la température change."
                    else -> "Allume et éteint le poêle tout seul."
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(plan.enabled, null, enabled = !ui.sending)
    }
    if (plan.isActive) Week(plan, ui)
    for (program in plan.programs) ProgramCard(program, ui, model) { onEdit(program) }
    WideButton("Ajouter un programme", { onEdit(newProgram(ui)) }, enabled = !ui.sending)
    Text(
        "Le poêle connaît les horaires, mais pas les températures : c'est ce téléphone qui les envoie. Sans connexion, le poêle garde la dernière température jusqu'à son retour.",
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun ProgramCard(program: Program, ui: UiState, model: StoveViewModel, onClick: () -> Unit) {
    val active = program.enabled && ui.plan.enabled
    Card(onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(16.dp), color = if (active) temperatureColor(program.temperature) else MaterialTheme.colorScheme.surfaceVariant) {
                Text(
                    "${program.temperature}°", Modifier.width(64.dp).padding(vertical = 16.dp),
                    if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                )
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(program.name, style = MaterialTheme.typography.titleMedium)
                Text("${hour(program.start)} à ${hour(program.end)}", style = MaterialTheme.typography.bodyLarge)
                Text(days(program.days), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                program.enabled, { model.save(program.copy(enabled = it)) },
                Modifier.semantics { contentDescription = "Activer ${program.name}" }, enabled = !ui.sending,
            )
        }
    }
}

@Composable
private fun Week(plan: Plan, ui: UiState) = Panel(Modifier.clearAndSetSemantics { }) {
    val colors = MaterialTheme.colorScheme
    val today = ui.today.dayOfWeek.value - 1
    for (day in 0..6) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(26.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            SHORT_DAYS[day], Modifier.width(24.dp), if (day == today) colors.primary else colors.onSurfaceVariant,
            fontWeight = if (day == today) FontWeight.Bold else FontWeight.Medium,
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(colors.surfaceContainerHigh)) {
            for (program in plan.programs.filter { it.enabled }) for (start in program.days) {
                // Une période peut déborder sur le lendemain : elle donne alors un morceau par jour.
                for (offset in listOf(0, -7 * DAY)) {
                    val from = (start * DAY + program.start + offset).coerceAtLeast(day * DAY)
                    val to = (start * DAY + program.start + program.length + offset).coerceAtMost((day + 1) * DAY)
                    if (from >= to) continue
                    val width = maxWidth * (to - from) / DAY
                    Box(
                        Modifier.offset(x = maxWidth * (from - day * DAY) / DAY).width(width).fillMaxHeight().background(temperatureColor(program.temperature)),
                        Alignment.Center,
                    ) { if (width > 30.dp) Text("${program.temperature}°", color = Color.White, maxLines = 1, style = MaterialTheme.typography.labelMedium) }
                }
            }
            if (day == today) Box(Modifier.offset(x = maxWidth * (ui.today.hour * 60 + ui.today.minute) / 1440).width(2.dp).fillMaxHeight().background(colors.onSurface))
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, top = 4.dp), Arrangement.SpaceBetween) {
        for (h in listOf("0 h", "6 h", "12 h", "18 h", "24 h")) Text(h, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgramEditor(original: Program, ui: UiState, onChange: (Program) -> Unit, onSave: () -> Unit, onDelete: (() -> Unit)?) {
    val problem = ui.plan.copy(programs = ui.plan.programs.filter { it.id != original.id } + original).problem()
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxHeight()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp)) {
            Panel {
                OutlinedTextField(
                    original.name, { onChange(original.copy(name = it.take(24))) }, Modifier.fillMaxWidth(), label = { Text("Nom") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences), shape = RoundedCornerShape(14.dp),
                )
                if (original.name.isBlank()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (name in listOf("Matin", "Journée", "Soir", "Nuit")) SuggestionChip({ onChange(original.copy(name = name)) }, { Text(name) })
                }
            }
            Panel {
                Stepper(
                    { onChange(original.copy(temperature = (original.temperature - 1).coerceAtLeast(ui.stove?.minSetpoint ?: 5))) },
                    { onChange(original.copy(temperature = (original.temperature + 1).coerceAtMost(ui.stove?.maxSetpoint ?: 35))) },
                    "la température", large = true,
                ) {
                    Surface(shape = RoundedCornerShape(20.dp), color = temperatureColor(original.temperature)) {
                        Text("${original.temperature}°", Modifier.padding(horizontal = 26.dp, vertical = 10.dp), Color.White, style = MaterialTheme.typography.displaySmall)
                    }
                }
            }
            Panel {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TimeButton("Début", hour(original.start), "", Modifier.weight(1f)) { picking = "start" }
                    TimeButton("Fin", hour(original.end), if (original.endsNextDay) "le lendemain" else "", Modifier.weight(1f)) { picking = "end" }
                }
            }
            Panel {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                    for (day in 0..6) {
                        val on = day in original.days
                        Box(
                            Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(14.dp))
                                .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
                                .toggleable(on, role = Role.Checkbox) { onChange(original.copy(days = if (on) original.days - day else original.days + day)) }
                                .semantics { contentDescription = DAY_NAMES[day] },
                            Alignment.Center,
                        ) { Text(SHORT_DAYS[day], color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium) }
                    }
                }
                FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp)) {
                    for ((label, set) in listOf("Tous" to (0..6), "Semaine" to (0..4), "Week-end" to (5..6))) SuggestionChip({ onChange(original.copy(days = set.toSet())) }, { Text(label) })
                }
            }
            if (onDelete != null) TextButton({ deleting = true }, Modifier.align(Alignment.CenterHorizontally)) {
                Text("Supprimer ce programme", color = MaterialTheme.colorScheme.error)
            }
        }
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
            if (problem != null) Text(problem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleSmall)
            WideButton("Enregistrer", onSave, enabled = problem == null)
        }
    }
    picking?.let { which ->
        ClockDialog(if (which == "start") "Début" else "Fin", if (which == "start") original.start else original.end, { picking = null }) {
            onChange(if (which == "start") original.copy(start = it) else original.copy(end = it))
            picking = null
        }
    }
    if (deleting && onDelete != null) AlertDialog(
        { deleting = false }, { TextButton(onDelete) { Text("Supprimer", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ deleting = false }) { Text("Annuler") } }, title = { Text("Supprimer « ${original.name.ifBlank { "Programme" }} » ?") },
    )
}

@Composable
private fun TimeButton(label: String, time: String, detail: String, modifier: Modifier, onClick: () -> Unit) = Surface(
    onClick, modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    Column(Modifier.heightIn(min = 100.dp).padding(14.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(time, style = MaterialTheme.typography.headlineMedium)
        if (detail.isNotEmpty()) Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}
