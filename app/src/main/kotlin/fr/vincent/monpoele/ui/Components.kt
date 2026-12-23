package fr.vincent.monpoele.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import fr.vincent.monpoele.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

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

/**
 * Interrupteur à glisser : à droite, le poêle est allumé. Il faut un vrai geste, donc ni appui accidentel ni fenêtre de
 * confirmation. Les lecteurs d'écran le voient comme un bouton.
 */
@Composable
fun SlideSwitch(on: Boolean, busy: Boolean, enabled: Boolean, label: String, onSlide: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val track = if (on) colors.tertiaryContainer else colors.surfaceContainerHighest
    val onTrack = if (on) colors.onTertiaryContainer else colors.onSurface
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val active = enabled && !busy
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(72.dp).clip(CircleShape).background(track)
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = if (active) (if (on) "Éteindre le poêle" else "Allumer le poêle") else label
                if (active) onClick { onSlide(); true } else disabled()
            },
        Alignment.CenterStart,
    ) {
        val travel = with(LocalDensity.current) { (maxWidth - 72.dp).toPx() }
        val rest = if (on) travel else 0f
        val x = remember { Animatable(rest) }
        LaunchedEffect(rest, busy) { if (!busy) x.animateTo(rest) }
        Text(
            label,
            Modifier.fillMaxWidth().padding(start = if (on) 20.dp else 80.dp, end = if (on) 80.dp else 20.dp)
                .alpha(if (busy) 1f else (1f - abs(x.value - rest) / travel * 1.5f).coerceIn(0f, 1f)),
            onTrack, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
        )
        Box(
            Modifier.offset { IntOffset(x.value.roundToInt(), 0) }.padding(6.dp).size(60.dp).clip(CircleShape)
                .background(if (!enabled) colors.outlineVariant else if (on) colors.tertiary else colors.primary)
                .draggable(
                    rememberDraggableState { delta -> scope.launch { x.snapTo((x.value + delta).coerceIn(0f, travel)) } },
                    Orientation.Horizontal, active,
                    onDragStopped = {
                        if (abs(x.value - rest) > travel * 0.7f) {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            x.animateTo(travel - rest)
                            onSlide()
                        } else x.animateTo(rest)
                    },
                ),
            Alignment.Center,
        ) {
            val tint = if (!enabled) colors.onSurfaceVariant else if (on) colors.onTertiary else colors.onPrimary
            if (busy) CircularProgressIndicator(Modifier.size(26.dp), tint, strokeWidth = 3.dp)
            else Icon(painterResource(R.drawable.ic_flame), null, Modifier.size(30.dp), tint)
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
