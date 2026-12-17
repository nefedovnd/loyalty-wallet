package io.github.nefedovnd.loyaltywallet

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun WalletHomePager(
    state: PagerState,
    headerVisible: Boolean,
    cards: @Composable () -> Unit,
    cashback: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        WalletHeaderVisibility(headerVisible) { WalletSectionHeadings(state) }
        HorizontalPager(state, Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.Top) { page ->
            if (page == 0) cards() else cashback()
        }
    }
}

@Composable
internal fun WalletHeaderVisibility(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible,
        enter = expandVertically(expandFrom = Alignment.Top),
        exit = shrinkVertically(shrinkTowards = Alignment.Top),
    ) { content() }
}

internal class WalletHeaderScroll(private val threshold: Float) : NestedScrollConnection {
    var expanded by mutableStateOf(true)
        private set
    private var distance = 0f

    fun expand() {
        expanded = true
        distance = 0f
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero

        val delta = if (expanded) -consumed.y else consumed.y + available.y
        if (delta < 0f) distance = 0f else distance += delta
        if (!expanded && available.y > 0f) {
            expand()
        } else if (distance >= threshold) {
            expanded = !expanded
            distance = 0f
        }
        return Offset.Zero
    }
}

@Composable
private fun WalletSectionHeadings(state: PagerState) {
    val scope = rememberCoroutineScope()
    val progress = (state.currentPage + state.currentPageOffsetFraction).coerceIn(0f, 1f)
    val activeColor = MaterialTheme.colorScheme.onBackground
    val mutedColor = lerp(MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.background, .27f)
    val activeStyle = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.SemiBold)
    val mutedStyle = MaterialTheme.typography.titleLarge
    val direction = ScrollableDefaults.reverseDirection(LocalLayoutDirection.current, Orientation.Horizontal, false)

    Layout(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp)
            .selectableGroup().scrollable(state, Orientation.Horizontal, reverseDirection = direction,
                flingBehavior = PagerDefaults.flingBehavior(state)),
        content = {
            listOf("Мои карты", "Кешбэк").forEachIndexed { index, label ->
                val prominence = if (index == 0) 1f - progress else progress
                val selected = state.currentPage == index
                Box(
                    Modifier.defaultMinSize(minHeight = 48.dp)
                        .selectable(selected, role = Role.Tab, onClick = { scope.launch { state.animateScrollToPage(index) } })
                        .semantics { if (selected) heading() },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        label,
                        Modifier.graphicsLayer { alpha = .2f + .8f * (abs(prominence - .5f) * 4f).coerceAtMost(1f) },
                        color = lerp(mutedColor, activeColor, prominence), style = lerp(mutedStyle, activeStyle, prominence),
                        maxLines = if (selected) 2 else 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val usable = (width - 8.dp.roundToPx()).coerceAtLeast(0)
        val titles = measurables.mapIndexed { index, measurable ->
            val prominence = if (index == 0) 1f - progress else progress
            measurable.measure(constraints.copy(minWidth = 0, minHeight = 0,
                maxWidth = (usable * (.36f + .28f * prominence)).roundToInt()))
        }
        val height = constraints.constrainHeight(titles.maxOf { it.height } + 4.dp.roundToPx())
        layout(width, height) {
            titles.forEachIndexed { index, title ->
                val background = if (index == 0) progress else 1f - progress
                val nextToActive = minOf(width - title.width, titles[1 - index].width + 16.dp.roundToPx())
                title.placeRelative(
                    x = (nextToActive * background).roundToInt(),
                    y = (height - title.height) / 2 + (3.dp.toPx() * background).roundToInt(),
                    zIndex = 1f - background,
                )
            }
        }
    }
}
