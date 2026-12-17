package io.github.nefedovnd.loyaltywallet

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CashbackCategoryOrderSheet(
    labels: Map<String, String>,
    currentOrder: List<String>,
    hasSavedOrder: Boolean,
    busy: Boolean,
    close: () -> Unit,
    save: (List<String>?) -> Unit,
) {
    var order by rememberSaveable { mutableStateOf(ArrayList(currentOrder)) }
    var automatic by rememberSaveable { mutableStateOf(!hasSavedOrder) }
    var dragged by remember { mutableStateOf<String?>(null) }
    var dragCenter by remember { mutableFloatStateOf(0f) }
    var viewportHeight by remember { mutableIntStateOf(0) }
    val scroll = rememberScrollState()
    val rowHeight = 54.dp
    val density = LocalDensity.current
    val rowPx = with(density) { rowHeight.roundToPx().toFloat() }
    val edge = with(density) { 40.dp.toPx() }

    fun move(category: String, target: Int): Boolean {
        val index = order.indexOf(category)
        if (index < 0 || target !in order.indices || index == target) return false
        order = ArrayList(order).apply { add(target, removeAt(index)) }
        automatic = false
        return true
    }

    fun dragBy(category: String, delta: Float) {
        dragCenter = (dragCenter + delta).coerceIn(rowPx / 2f, (order.size - .5f) * rowPx)
        move(category, (dragCenter / rowPx).toInt().coerceIn(0, order.lastIndex))
    }

    LaunchedEffect(dragged, rowPx) {
        val category = dragged ?: return@LaunchedEffect
        while (dragged == category) {
            withFrameNanos { }
            if (viewportHeight <= 0) continue
            val position = dragCenter - scroll.value
            val speed = when {
                position < edge -> ((position - edge) / edge).coerceIn(-1f, 0f)
                position > viewportHeight - edge -> ((position - viewportHeight + edge) / edge).coerceIn(0f, 1f)
                else -> 0f
            }
            if (speed != 0f) {
                val distance = scroll.scrollBy(speed * rowPx * .16f)
                if (distance != 0f) dragBy(category, distance)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!busy) close() },
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Порядок категорий", style = MaterialTheme.typography.headlineSmall)
            Text("Перетащите категории за значок справа.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.fillMaxWidth().heightIn(max = 330.dp).onSizeChanged { viewportHeight = it.height }
                .verticalScroll(scroll)) {
                order.forEachIndexed { index, category -> key(category) {
                    val label = labels.getValue(category)
                    val dragging = dragged == category
                    Surface(
                        modifier = Modifier.fillMaxWidth().height(rowHeight).zIndex(if (dragging) 1f else 0f)
                            .offset { IntOffset(0, if (dragging) (dragCenter - (index + .5f) * rowPx).roundToInt() else 0) }
                            .padding(vertical = 2.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = if (dragging) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CashbackCategoryIcon(label)
                            Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Box(
                                Modifier.size(48.dp).semantics {
                                    contentDescription = "Переместить $label"
                                    customActions = buildList {
                                        if (!busy && index > 0) add(CustomAccessibilityAction("Выше") { move(category, index - 1) })
                                        if (!busy && index < order.lastIndex) add(CustomAccessibilityAction("Ниже") { move(category, index + 1) })
                                    }
                                }.draggable(
                                    state = rememberDraggableState { delta -> if (dragged == category) dragBy(category, delta) },
                                    orientation = Orientation.Vertical,
                                    enabled = !busy,
                                    startDragImmediately = true,
                                    onDragStarted = { dragCenter = (order.indexOf(category) + .5f) * rowPx; dragged = category },
                                    onDragStopped = { if (dragged == category) dragged = null },
                                ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(painterResource(R.drawable.ic_cashback_reorder), null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                } }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    order = ArrayList(labels.keys)
                    automatic = true
                }, enabled = !busy && dragged == null && !automatic) { Text("По проценту") }
                Button(onClick = { save(order.takeUnless { automatic }) }, enabled = !busy && dragged == null) {
                    Text("Сохранить порядок")
                }
            }
        }
    }
}
