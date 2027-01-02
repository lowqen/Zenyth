package dev.gomoku.zenyth.feature.research

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.CalmCard
import dev.gomoku.zenyth.core.designsystem.component.CardFace
import dev.gomoku.zenyth.core.designsystem.component.IconTile
import dev.gomoku.zenyth.core.designsystem.component.softItem
import dev.gomoku.zenyth.core.designsystem.component.softItems

/*
 * What the four research tabs are built from, so they read as one screen: each
 * opens with a lead card (its tile, what is on show, its one main control), a
 * board sits in a card with its keys under it, lists are joined rows under an
 * accent title, and everything else folds. Same edges and gaps on all four.
 */

internal val ResearchEdges = PaddingValues(start = 12.dp, end = 12.dp, top = 0.dp, bottom = 12.dp)

/** Between joined rows; a [Block] adds the rest of the 10dp between cards. */
internal val RowGap = 3.dp
private val BlockLead = 7.dp

/** Anything in a research list that is not a joined row: keeps 10dp above itself. */
@Composable
internal fun Block(content: @Composable () -> Unit) {
    Box(Modifier.padding(top = BlockLead)) { content() }
}

internal fun LazyListScope.block(key: Any, content: @Composable LazyItemScope.() -> Unit) =
    softItem(key) {
        val item = this
        Block { item.content() }
    }

/** [list] as joined rows; each is told its place, for its corners. */
internal fun <T> LazyListScope.joinedRows(list: List<T>, key: (T) -> Any, content: @Composable (index: Int, item: T) -> Unit) =
    softItems(list.indices.toList(), key = { key(list[it]) }) { i -> content(i, list[i]) }

/** The card every tab opens with. */
@Composable
internal fun ResearchLead(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    trailing: @Composable RowScope.() -> Unit = {},
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    CalmCard(modifier, contentPadding = PaddingValues(16.dp), spacing = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, size = 44.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (!note.isNullOrEmpty()) {
                    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            trailing()
        }
        content?.invoke(this)
    }
}

/** A list's name over its rows, as a settings group has it. */
@Composable
internal fun ResearchTitle(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.primary,
    )
}

/** One of [count] joined rows: round where the list begins and ends, tight between. */
@Composable
internal fun JoinedRow(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val outer = MaterialTheme.shapes.large.topStart
    val inner = CornerSize(4.dp)
    val first = index == 0
    val last = index == count - 1
    val shape = RoundedCornerShape(
        topStart = if (first) outer else inner,
        topEnd = if (first) outer else inner,
        bottomStart = if (last) outer else inner,
        bottomEnd = if (last) outer else inner,
    )
    val press = if (onClick == null) Modifier else Modifier.clip(shape).clickable(role = Role.Button, onClick = onClick)
    CardFace(shape, modifier.fillMaxWidth().then(press)) {
        Column(Modifier.padding(padding), content = content)
    }
}

/** A board in its card, with the line's keys along the bottom. */
@Composable
internal fun BoardCard(modifier: Modifier = Modifier, board: @Composable () -> Unit, keys: @Composable RowScope.() -> Unit) {
    CalmCard(modifier, contentPadding = PaddingValues(8.dp), spacing = 4.dp) {
        board()
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            content = keys,
        )
    }
}

@Composable
internal fun BoardKey(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
        Icon(icon, contentDescription = label)
    }
}
