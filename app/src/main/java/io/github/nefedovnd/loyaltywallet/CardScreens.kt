package io.github.nefedovnd.loyaltywallet

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import java.text.Collator
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(
    model: WalletModel, headerScroll: WalletHeaderScroll, showHeading: Boolean, openFiles: () -> Unit,
    openMigration: () -> Unit, scan: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var favorites by rememberSaveable { mutableStateOf(false) }
    var add by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var choosingSort by rememberSaveable { mutableStateOf(false) }
    val categories = model.categories
    val activeCategory = category?.takeIf { it in categories }
    LaunchedEffect(headerScroll, query, favorites, activeCategory) { headerScroll.expand() }
    val collator = Collator.getInstance(Locale.getDefault())
    val filtered = model.cards.filter { card ->
        (!favorites || card.favorite) && (activeCategory == null || card.category.equals(activeCategory, true)) &&
            listOf(card.name, card.value, card.caption, card.note, card.category).any { it.contains(query.trim(), true) }
    }
    val visible = when (model.sort) {
        CardSort.NEWEST -> filtered.sortedByDescending(WalletCard::createdAt)
        CardSort.NAME -> filtered.sortedWith { first, second -> collator.compare(first.name, second.name) }
        CardSort.RECENT -> filtered.sortedByDescending(WalletCard::lastOpenedAt)
    }
    val pinned = visible.filter(WalletCard::pinned)
    val recent = if (!favorites && activeCategory == null && query.isBlank()) {
        model.cards.filter { it.lastOpenedAt > 0L && !it.pinned }.sortedByDescending(WalletCard::lastOpenedAt).take(4)
    } else emptyList()

    Box(Modifier.fillMaxSize()) {
        when {
            model.loadError -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Не удалось открыть карты", style = MaterialTheme.typography.headlineSmall)
                FilledTonalButton(onClick = model::load, enabled = !model.busy) { Text("Повторить") }
            }
            model.cards.isEmpty() -> Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 22.dp, end = 22.dp, bottom = 100.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (showHeading) Text("Мои карты", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
                if (!model.busy) {
                    val blue = LocalWalletPalette.current == ThemePalette.BLUE
                    val gradient = if (blue) listOf(Color(0xFF082F67), Color(0xFF24599B))
                        else listOf(Color(0xFF3B285F), Color(0xFF685097))
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(
                            Brush.linearGradient(gradient),
                        ),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(24.dp)) {
                            CardStackArtwork(Modifier.fillMaxWidth().height(164.dp))
                            Text("Здесь будут ваши карты", color = if (blue) Color.White else Color(0xFFF9F2FF),
                                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(8.dp))
                            Text("Добавьте карту вручную, из Apple Wallet или перенесите её из mobile-pocket.",
                                color = if (blue) Color(0xFFD7E3FF) else Color(0xFFE7D9F7), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    OutlinedButton(onClick = openMigration, modifier = Modifier.fillMaxWidth()) { Text("Перенести из mobile-pocket") }
                }
            }
            else -> Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                if (showHeading) {
                    WalletHeaderVisibility(headerScroll.expanded) {
                        Text("Мои карты", Modifier.padding(bottom = 14.dp), style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.SemiBold)
                    }
                }
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("Найти карту") },
                    singleLine = true, shape = RoundedCornerShape(26.dp),
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = if (query.isNotEmpty()) {
                        { IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Очистить поиск") } }
                    } else null,
                )
                Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!favorites, { favorites = false }, label = { Text("Все") })
                    FilterChip(favorites, { favorites = true }, label = { Text("Избранные") },
                        leadingIcon = { Icon(Icons.Default.FavoriteBorder, null, Modifier.size(16.dp)) })
                    Spacer(Modifier.weight(1f))
                    Box {
                        IconButton(onClick = { choosingSort = true }) { Icon(Icons.Default.MoreVert, "Сортировка") }
                        DropdownMenu(choosingSort, onDismissRequest = { choosingSort = false }) {
                            for (sort in CardSort.entries) {
                                DropdownMenuItem(text = {
                                    Text(sort.label, fontWeight = if (model.sort == sort) FontWeight.Bold else FontWeight.Normal)
                                }, onClick = {
                                    model.sortCards(sort)
                                    choosingSort = false
                                })
                            }
                        }
                    }
                }
                if (categories.isNotEmpty()) LazyRow(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item { FilterChip(activeCategory == null, { category = null }, label = { Text("Все категории") }) }
                    rowItems(categories) { label ->
                        FilterChip(activeCategory == label, { category = label }, label = { Text(label) })
                    }
                }
                if (visible.isEmpty()) {
                    Text(if (query.isBlank()) "Здесь появятся избранные карты" else "Карты не найдены",
                        Modifier.padding(top = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(140.dp), modifier = Modifier.nestedScroll(headerScroll),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 98.dp),
                ) {
                    if (pinned.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text("Закреплённые", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        items(pinned, key = WalletCard::id) { card -> CardTile(model, card) }
                    }
                    if (recent.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column {
                                Text("Недавние", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    rowItems(recent, key = WalletCard::id) { card ->
                                        SuggestionChip(onClick = { model.requestCard(card.id) }, enabled = !model.busy,
                                            label = { Text(card.name.take(35), maxLines = 1, overflow = TextOverflow.Ellipsis) })
                                    }
                                }
                            }
                        }
                    }
                    if ((pinned.isNotEmpty() || recent.isNotEmpty()) && visible.any { !it.pinned }) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text("Карты", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                    items(visible.filterNot(WalletCard::pinned), key = WalletCard::id) { card -> CardTile(model, card) }
                }
            }
        }
        if (!model.busy && !model.loadError) {
            ExtendedFloatingActionButton(
                onClick = { add = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Добавить") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            )
        }
    }
    if (add) ModalBottomSheet(onDismissRequest = { add = false }) {
        Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 24.dp)) {
            Text("Добавить карту", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            ActionRow("Вручную", "Название, изображения и номер карты") { add = false; model.edit(null) }
            ActionRow("Сканировать код", "QR-код или штрихкод через камеру") { add = false; scan() }
            ActionRow("Из файла", "PKPASS, PKPASSES, ZIP, CSV или JSON") { add = false; openFiles() }
            ActionRow("Из mobile-pocket", "Перенос по скриншотам") { add = false; openMigration() }
        }
    }
}

@Composable
private fun CardTile(model: WalletModel, card: WalletCard) {
    Card(onClick = { model.select(card) }, enabled = !model.busy, shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(8.dp)) {
            CardArt(card, model.store, Modifier.fillMaxWidth().aspectRatio(CardImageRatio), thumbnail = true)
            Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(card.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (card.favorite) Icon(Icons.Default.Favorite, "Избранная карта", Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
internal fun DetailScreen(model: WalletModel, card: WalletCard) {
    var back by rememberSaveable(card.id) { mutableStateOf(false) }
    var largeCode by rememberSaveable(card.id) { mutableStateOf(false) }
    var largePhoto by rememberSaveable(card.id) { mutableStateOf(false) }
    var delete by rememberSaveable(card.id) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val copy: () -> Unit = {
        clipboard.setText(AnnotatedString(card.value))
        model.notice = "Номер скопирован"
    }
    val hasCode = card.hasBarcode
    LaunchedEffect(model.requestedCode, card.id) {
        if (model.requestedCode == card.id) {
            if (hasCode) largeCode = true
            else if (card.back != null) {
                back = true
                largePhoto = true
            }
            model.consumeCodeRequest()
        }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(card.name, Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = { model.favorite(card) }, enabled = !model.busy) {
                Icon(if (card.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    if (card.favorite) "Убрать из избранных" else "В избранное", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = { model.edit(card) }, enabled = !model.busy) { Icon(Icons.Default.Edit, "Редактировать") }
        }
        if (card.category.isNotBlank()) {
            Text(card.category, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        if (card.back != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!back, { back = false }, label = { Text("Лицевая сторона") })
                FilterChip(back, { back = true }, label = { Text("Оборотная сторона") })
            }
        }
        val photo = if (back) card.back else card.front
        CardArt(card, model.store, Modifier.align(Alignment.CenterHorizontally)
            .widthIn(max = 480.dp).fillMaxWidth().aspectRatio(CardImageRatio)
            .clip(RoundedCornerShape(25.dp)).clickable(enabled = photo != null, onClickLabel = "Увеличить изображение") {
                largePhoto = true
            }, back && card.back != null)
        if (hasCode) {
            Card(
                onClick = { largeCode = true }, shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White, contentColor = Color(0xFF221B2B)),
            ) {
                Column(Modifier.fillMaxWidth().padding(13.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    BarcodeImage(card, Modifier.fillMaxWidth().height(if (card.type.square) 178.dp else 90.dp))
                    Text("Увеличить код", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        if (card.value.isNotEmpty()) {
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(if (hasCode) card.type.label else "Номер карты", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(card.caption.ifBlank { card.value }, style = MaterialTheme.typography.titleMedium)
                    if (card.value != card.caption && card.caption.isNotBlank()) {
                        Text(card.value, style = MaterialTheme.typography.bodyMedium)
                    }
                    TextButton(onClick = copy, contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Скопировать номер") }
                }
            }
        }
        if (card.note.isNotBlank()) {
            Text("Примечание", style = MaterialTheme.typography.titleMedium)
            CardNoteText(card.note) { model.notice = "Не удалось открыть ссылку" }
        }
        HorizontalDivider()
        TextButton(onClick = { delete = true }, enabled = !model.busy) {
            Icon(Icons.Default.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
            Text("Удалить карту", Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.error)
        }
    }
    if (largeCode) BarcodeDialog(card, { largeCode = false })
    if (largePhoto) {
        val photo = if (back) card.back else card.front
        if (photo != null) ScanDialog(card.name, { largePhoto = false }) {
            StoreImage(model.store, photo, 2200, "Изображение карты",
                Modifier.fillMaxWidth().heightIn(max = 500.dp).aspectRatio(.85f), ContentScale.Fit)
        }
    }
    if (delete) AlertDialog(
        onDismissRequest = { delete = false }, title = { Text("Удалить карту?") }, text = { Text(card.name) },
        confirmButton = { TextButton(onClick = { delete = false; model.delete(card) }) { Text("Удалить") } },
        dismissButton = { TextButton(onClick = { delete = false }) { Text("Отмена") } },
    )
}

@Composable
private fun BarcodeDialog(card: WalletCard, dismiss: () -> Unit) {
    ScanDialog(card.name, dismiss) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            BarcodeImage(card, Modifier.fillMaxWidth().height(if (card.type.square) maxWidth.coerceAtMost(330.dp) else 140.dp))
        }
        Text(card.caption.ifBlank { card.value }, Modifier.padding(top = 8.dp, bottom = 12.dp),
            maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ScanDialog(name: String, dismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val view = LocalView.current
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            val previous = window?.attributes?.screenBrightness
            if (window != null) window.attributes = window.attributes.apply { screenBrightness = 1f }
            onDispose {
                if (window != null && previous != null) {
                    window.attributes = window.attributes.apply { screenBrightness = previous }
                }
            }
        }
        Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp), shape = RoundedCornerShape(24.dp), color = Color.White,
            contentColor = Color(0xFF221B2B)) {
            Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = dismiss) { Icon(Icons.Default.Close, "Закрыть") }
                }
                content()
            }
        }
    }
}

@Composable
internal fun EditScreen(
    model: WalletModel, card: WalletCard, front: () -> Unit, back: () -> Unit,
    scanCamera: () -> Unit, scanPhoto: () -> Unit,
) {
    var formats by rememberSaveable(card.id) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        OutlinedTextField(
            card.name, { value -> model.changeDraft { it.copy(name = value.take(100)) } }, Modifier.fillMaxWidth(),
            label = { Text("Название") }, singleLine = true, enabled = !model.busy,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        OutlinedTextField(
            card.category, { value -> model.changeDraft { it.copy(category = value.take(50)) } }, Modifier.fillMaxWidth(),
            label = { Text("Категория") }, singleLine = true, enabled = !model.busy,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        val matchingCategories = model.categories.filter { it != card.category && it.startsWith(card.category, true) }.take(8)
        if (matchingCategories.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            rowItems(matchingCategories) { category ->
                SuggestionChip(onClick = { model.changeDraft { it.copy(category = category) } },
                    label = { Text(category) }, enabled = !model.busy)
            }
        }
        Text("Изображения карты", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            PhotoEditor("Лицевая сторона", card.front, card.frontFrame, model.store, !model.busy, front,
                clear = { model.changeDraft { it.copy(front = null, frontFrame = PhotoFrame()) } },
                applyFrame = { frame -> model.changeDraft { it.copy(frontFrame = frame) } },
                modifier = Modifier.weight(1f))
            PhotoEditor("Оборотная сторона", card.back, card.backFrame, model.store, !model.busy, back,
                clear = { model.changeDraft { it.copy(back = null, backFrame = PhotoFrame()) } },
                applyFrame = { frame -> model.changeDraft { it.copy(backFrame = frame) } },
                modifier = Modifier.weight(1f))
        }
        Text("Номер и код", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = scanCamera, enabled = !model.busy) { Text("Сканировать код") }
            OutlinedButton(onClick = scanPhoto, enabled = !model.busy) { Text("Код с фото") }
        }
        OutlinedTextField(
            card.value, { value -> model.changeDraft { it.copy(value = value.take(4096), caption = "", charset = "UTF-8") } },
            Modifier.fillMaxWidth(), label = { Text("Номер карты или текст QR") },
            minLines = 1, maxLines = 3, enabled = !model.busy,
        )
        Box {
            OutlinedButton(onClick = { formats = true }, enabled = !model.busy) { Text("Формат · ${card.type.label}") }
            DropdownMenu(expanded = formats, onDismissRequest = { formats = false }) {
                CodeType.entries.forEach { type ->
                    DropdownMenuItem(text = { Text(type.label) }, onClick = {
                        model.changeDraft { it.copy(type = type) }
                        formats = false
                    })
                }
            }
        }
        OutlinedTextField(
            card.note, { value -> model.changeDraft { it.copy(note = value.take(8000)) } }, Modifier.fillMaxWidth(),
            label = { Text("Примечание") }, minLines = 2, maxLines = 8, enabled = !model.busy,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        Button(onClick = model::saveDraft, enabled = !model.busy && card.name.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text("Сохранить карту")
        }
    }
}

@Composable
private fun PhotoEditor(
    label: String, name: String?, frame: PhotoFrame, store: WalletStore, enabled: Boolean,
    choose: () -> Unit, clear: () -> Unit, applyFrame: (PhotoFrame) -> Unit, modifier: Modifier,
) {
    var adjustFrame by rememberSaveable(name) { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Surface(
            Modifier.fillMaxWidth().aspectRatio(CardImageRatio).clip(RoundedCornerShape(16.dp)),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (name == null) {
                    Box(Modifier.fillMaxSize().clickable(enabled = enabled, onClick = choose), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Add, "Добавить изображение")
                    }
                } else {
                    FramedPhoto(store, name, 850, label, frame, Modifier.fillMaxSize()
                        .clickable(enabled = enabled, onClickLabel = "Настроить кадр", onClick = { adjustFrame = true }))
                    Surface(Modifier.align(Alignment.BottomEnd).padding(3.dp), shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface) {
                        IconButton(onClick = { adjustFrame = true }, enabled = enabled, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Edit, "Настроить кадр")
                        }
                    }
                    Surface(Modifier.align(Alignment.TopEnd).padding(3.dp), shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface) {
                        IconButton(onClick = clear, enabled = enabled, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Close, "Убрать изображение")
                        }
                    }
                }
            }
        }
    }
    if (adjustFrame && name != null) {
        PhotoFrameDialog(store, name, label, frame, dismiss = { adjustFrame = false },
            replace = { adjustFrame = false; choose() },
            apply = { result -> applyFrame(result); adjustFrame = false })
    }
}
