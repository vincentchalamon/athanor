package fr.vincent.athanor.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vincent.athanor.R
import kotlinx.coroutines.delay

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Card(
    modifier.fillMaxWidth(), RoundedCornerShape(24.dp),
    CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow),
) {
    Column(Modifier.padding(20.dp), content = content)
}

/** Information à traiter, avec au plus deux actions. */
@Composable
fun Notice(text: String, action: String? = null, onAction: () -> Unit = {}, other: String? = null, onOther: () -> Unit = {}, enabled: Boolean = true) = Card(
    Modifier.fillMaxWidth(), RoundedCornerShape(20.dp),
    CardDefaults.cardColors(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer),
) {
    Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = if (action == null) 16.dp else 4.dp)) {
        Text(text, Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyLarge)
        if (action != null) Row(Modifier.align(Alignment.End)) {
            if (other != null) TextButton(onOther, enabled = enabled) { Text(other) }
            TextButton(onAction, enabled = enabled) { Text(action) }
        }
    }
}

@Composable
fun WideButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false) =
    Button(onClick, modifier.fillMaxWidth().height(56.dp), enabled = enabled && !busy, shape = RoundedCornerShape(18.dp), contentPadding = ButtonDefaults.ContentPadding) {
        if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
        else Text(text, style = MaterialTheme.typography.titleMedium)
    }

@Composable
fun Stepper(onMinus: () -> Unit, onPlus: () -> Unit, what: String, enabled: Boolean = true, large: Boolean = false, content: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    val size = if (large) 64.dp else 48.dp
    RepeatButton(R.drawable.ic_remove, "Baisser $what", Modifier.size(size), enabled, onMinus)
    Box(Modifier.weight(1f), Alignment.Center) { content() }
    RepeatButton(R.drawable.ic_add, "Augmenter $what", Modifier.size(size), enabled, onPlus)
}

/** Un appui change d'un cran ; un appui long fait défiler. */
@Composable
private fun RepeatButton(icon: Int, description: String, modifier: Modifier, enabled: Boolean, onStep: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val step by rememberUpdatedState(onStep)
    var repeated by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        repeated = false
        delay(500)
        while (true) {
            repeated = true
            step()
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            delay(180)
        }
    }
    FilledTonalIconButton({ if (!repeated) step(); repeated = false }, modifier, enabled, interactionSource = interactions) { Icon(painterResource(icon), description) }
}

/** Marche/arrêt du poêle : braise quand il est allumé, gris sinon. Seul l'interrupteur réagit, pas toute la ligne. */
@Composable
fun PowerToggle(on: Boolean, busy: Boolean, enabled: Boolean, label: String, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val background by animateColorAsState(if (on) colors.tertiaryContainer else colors.surfaceContainerHighest, label = "fond")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 80.dp).clip(RoundedCornerShape(24.dp)).background(background).padding(horizontal = 20.dp, vertical = 12.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        val content = if (on) colors.onTertiaryContainer else colors.onSurface
        Icon(painterResource(R.drawable.ic_flame), null, Modifier.size(30.dp), if (on) colors.tertiary else colors.onSurfaceVariant)
        Text(label, Modifier.weight(1f), content, style = MaterialTheme.typography.titleLarge)
        if (busy) CircularProgressIndicator(Modifier.size(26.dp), content, strokeWidth = 3.dp)
        Switch(
            on, { haptics.performHapticFeedback(HapticFeedbackType.Confirm); onToggle() },
            Modifier.semantics { contentDescription = "Poêle" }, enabled = enabled && !busy,
            colors = SwitchDefaults.colors(checkedTrackColor = colors.tertiary, checkedThumbColor = colors.onTertiary),
        )
    }
}

/** Remplace [PowerToggle] quand la commande est bloquée : sans interrupteur, rien ne ressemble à un bouton en panne. */
@Composable
fun PowerLock(title: String, reason: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, trailing: @Composable () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().heightIn(min = 80.dp).clip(RoundedCornerShape(24.dp)).background(color.copy(alpha = 0.08f))
        .border(1.5.dp, color.copy(alpha = 0.6f), RoundedCornerShape(24.dp)).padding(horizontal = 20.dp, vertical = 14.dp)
        .semantics(mergeDescendants = true) {},
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Icon(painterResource(R.drawable.ic_lock), null, Modifier.size(30.dp), color)
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(reason, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    trailing()
}

/** Anneau qui se vide autour des minutes restantes. À zéro, il tourne sans chiffre. Le texte voisin suffit aux lecteurs d'écran. */
@Composable
fun Countdown(minutes: Long, progress: Float, color: Color) {
    // Grandit avec le texte réglé sur le téléphone, mais laisse de la place à celui d'à côté.
    val density = LocalDensity.current
    val size = 58.dp * density.fontScale.coerceIn(1f, 1.3f)
    val track = color.copy(alpha = 0.2f)
    Box(Modifier.size(size).clearAndSetSemantics {}, Alignment.Center) {
        if (minutes == 0L) CircularProgressIndicator(Modifier.fillMaxSize(), color, 5.dp, track)
        else {
            CircularProgressIndicator({ progress }, Modifier.fillMaxSize(), color, 5.dp, track)
            val (large, small) = with(density) { (size * 0.35f).toSp() to (size * 0.21f).toSp() }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$minutes", color = color, fontSize = large, lineHeight = large, fontWeight = FontWeight.Bold)
                Text("min", color = color, fontSize = small, lineHeight = small, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Choix exclusif parmi quelques valeurs, toutes visibles. */
@Composable
fun <T> Choices(options: List<Pair<T, String>>, selected: T?, enabled: Boolean = true, describe: (T) -> String, onSelect: (T) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(4.dp),
) {
    for ((value, text) in options) {
        val chosen = value == selected
        TextButton(
            { if (!chosen) onSelect(value) },
            Modifier.weight(if (text.length > 2) 1.7f else 1f).height(48.dp).semantics { contentDescription = describe(value) + if (chosen) ", choisi" else "" },
            enabled, RoundedCornerShape(12.dp),
            ButtonDefaults.textButtonColors(
                containerColor = if (chosen) MaterialTheme.colorScheme.primary else Color.Transparent,
                contentColor = if (chosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                disabledContainerColor = if (chosen) MaterialTheme.colorScheme.outlineVariant else Color.Transparent,
            ),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        ) { Text(text, maxLines = 1, style = MaterialTheme.typography.titleMedium) }
    }
}
