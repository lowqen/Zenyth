package dev.gomoku.zenyth.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.theme.ChromeMotion
import dev.gomoku.zenyth.core.designsystem.theme.MOTION_QUICK

class ConnectedOption<T>(val value: T, val label: String, val icon: ImageVector? = null)

/**
 * A few choices joined in one row: the chosen one filled in the accent and round
 * at both ends, the others soft squares that are round only where the row ends.
 * The shape moves with the choice. [fill] shares the width out equally; without
 * it each is as wide as its words (the design page's two tabs).
 */
@Composable
fun <T> ConnectedButtons(
    options: List<ConnectedOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    fill: Boolean = true,
    height: Dp = 56.dp,
    role: Role = Role.RadioButton,
    rest: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    val scheme = MaterialTheme.colorScheme
    val still = ChromeMotion.still
    Row(
        (if (fill) modifier.fillMaxWidth() else modifier).height(IntrinsicSize.Min).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEachIndexed { i, option ->
            val on = option.value == selected
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val spec = if (still) snap() else spring<Dp>(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)
            val round = if (pressed && !still) 14.dp else height / 2
            val start by animateDpAsState(if (on || i == 0) round else 8.dp, spec, label = "connectedStart")
            val end by animateDpAsState(if (on || i == options.lastIndex) round else 8.dp, spec, label = "connectedEnd")
            val face by animateColorAsState(if (on) scheme.primary else rest, tween(MOTION_QUICK), label = "connectedFace")
            val ink by animateColorAsState(if (on) scheme.onPrimary else scheme.onSurfaceVariant, tween(MOTION_QUICK), label = "connectedInk")
            Surface(
                selected = on,
                onClick = { onSelect(option.value) },
                modifier = (if (fill) Modifier.weight(1f).fillMaxHeight() else Modifier).semantics { this.role = role },
                interactionSource = interaction,
                shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end),
                color = face,
                contentColor = ink,
            ) {
                Row(
                    Modifier.heightIn(min = height).padding(horizontal = if (fill) 8.dp else 22.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    option.icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(20.dp)) }
                    Text(
                        option.label,
                        style = if (fill) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
