package fr.vincent.monpoele.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Distance des chiffres au centre, en part du rayon : 0 à 11 h dehors, 12 à 23 h dedans. */
private const val OUTER = 0.82f
private const val INNER = 0.52f

/** Horloge à aiguille. Le poêle compte par pas de 10 minutes : l'aiguille s'arrête donc sur les dizaines. */
@Composable
fun ClockDialog(title: String, initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    var hour by rememberSaveable { mutableIntStateOf(initial / 6) }
    var ten by rememberSaveable { mutableIntStateOf(initial % 6) }
    var minutes by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismiss, { TextButton({ onPick(hour * 6 + ten) }) { Text("Valider") } }, dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Part("%02d".format(hour), "$hour heures", !minutes) { minutes = false }
                    Text(":", Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.displayMedium)
                    Part("${ten}0", "${ten}0 minutes", minutes) { minutes = true }
                }
                if (minutes) Dial(6, ten, { "${it}0" }, { "${it}0 minutes" }, { ten = it }, {})
                else Dial(24, hour, { "$it" }, { "$it heures" }, { hour = it }, { minutes = true })
            }
        },
    )
}

@Composable
private fun Part(text: String, description: String, active: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick, Modifier.semantics { contentDescription = "$description, modifier"; selected = active }, shape = RoundedCornerShape(16.dp),
        color = if (active) colors.primaryContainer else colors.surfaceContainerHighest, contentColor = if (active) colors.onPrimaryContainer else colors.onSurface,
    ) { Text(text, Modifier.padding(horizontal = 18.dp, vertical = 6.dp), style = MaterialTheme.typography.displayMedium) }
}

@Composable
private fun Dial(count: Int, selected: Int, text: (Int) -> String, describe: (Int) -> String, onChange: (Int) -> Unit, onDone: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val perRing = if (count > 12) 12 else count
    fun angle(value: Int) = (value % perRing) * 2 * PI / perRing
    fun distance(value: Int) = if (value >= perRing) INNER else OUTER

    Box(
        Modifier.widthIn(max = 280.dp).fillMaxWidth().aspectRatio(1f).clip(CircleShape).background(colors.surfaceContainerHighest)
            .pointerInput(count) {
                awaitEachGesture {
                    val radius = size.width / 2f
                    var current = -1
                    fun follow(position: Offset) {
                        val x = position.x - radius
                        val y = position.y - radius
                        val step = (atan2(x, -y) / (2 * PI) * perRing).roundToInt().mod(perRing)
                        val inner = count > perRing && Offset(x, y).getDistance() < radius * (OUTER + INNER) / 2
                        val value = if (inner) step + perRing else step
                        if (value != current) {
                            if (current >= 0) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            current = value
                            onChange(value)
                        }
                    }
                    val down = awaitFirstDown()
                    down.consume()
                    follow(down.position)
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                        change.consume()
                        if (!change.pressed) break
                        follow(change.position)
                    }
                    onDone()
                }
            }
            .drawBehind {
                val radius = size.width / 2
                val tip = center + Offset(sin(angle(selected)).toFloat(), -cos(angle(selected)).toFloat()) * (radius * distance(selected))
                drawLine(colors.primary, center, tip, 2.dp.toPx())
                drawCircle(colors.primary, 4.dp.toPx())
                drawCircle(colors.primary, 21.dp.toPx(), tip)
            },
    ) {
        for (value in 0 until count) {
            // Un chiffre de 42 dp centré sur l'aiguille : le biais tient compte de sa taille dans un cadran de 280 dp.
            val reach = distance(value) * 280f / (280f - 42f)
            Box(
                Modifier.align(BiasAlignment((sin(angle(value)) * reach).toFloat(), (-cos(angle(value)) * reach).toFloat())).size(42.dp)
                    .clearAndSetSemantics {
                        contentDescription = describe(value)
                        this.selected = value == selected
                        onClick { onChange(value); onDone(); true }
                    },
                Alignment.Center,
            ) {
                Text(
                    text(value), color = if (value == selected) colors.onPrimary else if (value >= perRing) colors.onSurfaceVariant else colors.onSurface,
                    style = if (value >= perRing) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}
