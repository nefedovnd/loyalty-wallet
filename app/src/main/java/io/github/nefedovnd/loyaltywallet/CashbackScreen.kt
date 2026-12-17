package io.github.nefedovnd.loyaltywallet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

private val Russian = Locale.forLanguageTag("ru-RU")
private val MonthLabel = DateTimeFormatter.ofPattern("LLLL yyyy", Russian)
private val ShortDate = DateTimeFormatter.ofPattern("d MMM", Russian)
private val FullDate = DateTimeFormatter.ofPattern("dd.MM.yyyy", Russian)

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun CashbackScreen(model: WalletModel, headerScroll: WalletHeaderScroll) {
    var monthValue by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var byBank by rememberSaveable { mutableStateOf(false) }
    var toggled by rememberSaveable(monthValue, byBank) { mutableStateOf(arrayListOf<String>()) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var reordering by rememberSaveable(monthValue) { mutableStateOf(false) }
    var showPromos by rememberSaveable { mutableStateOf(false) }
    var addMenu by rememberSaveable { mutableStateOf(false) }
    var importing by rememberSaveable { mutableStateOf(false) }
    var promoEditing by rememberSaveable { mutableStateOf(false) }
    var promoId by rememberSaveable { mutableStateOf<String?>(null) }
    val month = YearMonth.parse(monthValue)
    val offers = model.cashbackOffers
    val groups = remember(offers, month, byBank) {
        offers.orEmpty().filter { it.month == month }.sortedByDescending(CashbackOffer::rate).groupBy {
            if (byBank) it.bank.lowercase(Russian) else cashbackCategoryKey(it.category)
        }
    }
    val savedOrder = model.cashbackCategoryOrders[month]
    val order = if (byBank) groups.keys.toList() else orderCashbackCategories(groups.keys, savedOrder.orEmpty())

    LaunchedEffect(offers, model.busy, model.cashbackLoadError) {
        if (offers == null && !model.busy && !model.cashbackLoadError) model.loadCashback()
    }
    LaunchedEffect(headerScroll, month, byBank, showPromos) { headerScroll.expand() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).nestedScroll(headerScroll)) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { monthValue = month.minusMonths(1).toString() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Предыдущий месяц")
                    }
                    Text(month.label(), Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center)
                    IconButton(onClick = { monthValue = month.plusMonths(1).toString() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, "Следующий месяц")
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!showPromos && !byBank, { showPromos = false; byBank = false }, label = { Text("По категориям") })
                    FilterChip(!showPromos && byBank, { showPromos = false; byBank = true }, label = { Text("По банкам") })
                    FilterChip(showPromos, { showPromos = true }, label = { Text("Промокоды") })
                }
                if (!showPromos && !byBank && (groups.size > 1 || savedOrder != null)) {
                    IconButton(onClick = { reordering = true }, enabled = !model.busy) {
                        Icon(painterResource(R.drawable.ic_cashback_reorder), "Изменить порядок категорий")
                    }
                }
            }
            when {
                model.cashbackLoadError -> {
                    Text("Не удалось открыть список кешбэка.", style = MaterialTheme.typography.bodyLarge)
                    FilledTonalButton(onClick = model::loadCashback, enabled = !model.busy) { Text("Повторить") }
                }
                offers == null -> CircularProgressIndicator(Modifier.padding(12.dp))
                showPromos -> CashbackPromos(
                    model, month,
                    editPromo = { promoId = it.id; promoEditing = true },
                    editOffer = { editId = it.id; editing = true },
                )
                groups.isEmpty() -> Surface(
                    modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Text("На этот месяц пока ничего не добавлено.", Modifier.padding(18.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(5.dp), contentPadding = PaddingValues(bottom = 98.dp),
                ) {
                    order.forEachIndexed { index, key ->
                        val entries = groups.getValue(key)
                        val expanded = (groups.keys.first() == key) != (key in toggled)
                        val title = if (byBank) entries.first().bank else entries.first().category
                        item("group:$key") {
                            Surface(
                                onClick = {
                                    toggled = ArrayList(toggled).apply { if (!remove(key)) add(key) }
                                },
                                modifier = Modifier.fillMaxWidth().padding(top = if (index == 0) 0.dp else 5.dp),
                                shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Row(Modifier.padding(horizontal = 15.dp, vertical = 13.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (!byBank) CashbackCategoryIcon(title)
                                    Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                                    if (!expanded) Text("до ${entries.first().rateText}", color = MaterialTheme.colorScheme.primary)
                                    Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        if (expanded) "Свернуть" else "Развернуть", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        if (expanded) {
                            items(entries, key = { "offer:${it.id}" }) { offer ->
                                CashbackRow(offer, byBank, !model.busy) { editId = offer.id; editing = true }
                            }
                        }
                    }
                }
            }
        }
        if (offers != null && !model.busy && !model.cashbackLoadError) {
            ExtendedFloatingActionButton(
                onClick = { addMenu = true },
                icon = { Icon(Icons.Default.Add, null) }, text = { Text("Добавить") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)
                    .semantics { contentDescription = if (showPromos) "Добавить промокод" else "Добавить кешбэк" },
            )
        }
    }
    if (addMenu) {
        ModalBottomSheet(onDismissRequest = { addMenu = false }) {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
                ActionRow("Вручную", if (showPromos) "Промокод или скидка" else "Категория, банк и процент") {
                    addMenu = false
                    if (showPromos) { promoId = null; promoEditing = true } else { editId = null; editing = true }
                }
                ActionRow("Добавить с помощью ИИ", "Импорт из ответа ChatGPT") { addMenu = false; importing = true }
            }
        }
    }
    if (importing) CashbackImportSheet(model, month, close = { importing = false }) { importedMonth, promosOnly ->
        monthValue = importedMonth.toString()
        showPromos = promosOnly
        importing = false
    }
    if (promoEditing) {
        val promo = model.cashbackPromos.firstOrNull { it.id == promoId }
        if (promoId == null || promo != null) CashbackPromoEditor(model, month, promo, close = { promoEditing = false })
    }
    if (editing && offers != null) {
        val offer = offers.firstOrNull { it.id == editId }
        if (editId == null || offer != null) {
            CashbackEditor(model, month, offer, close = { editing = false })
        }
    }
    if (reordering && !showPromos && !byBank && offers != null && !model.cashbackLoadError) {
        CashbackCategoryOrderSheet(
            labels = groups.mapValues { (_, entries) -> entries.first().category },
            currentOrder = order,
            hasSavedOrder = savedOrder != null,
            busy = model.busy,
            close = { reordering = false },
        ) { updated -> model.saveCashbackCategoryOrder(month, updated) { reordering = false } }
    }
}

@Composable
private fun CashbackRow(offer: CashbackOffer, byBank: Boolean, enabled: Boolean, edit: () -> Unit) {
    val title = offer.name.ifBlank { if (byBank) offer.category else offer.bank }
    val groupDetail = if (byBank) offer.category else offer.bank
    val detail = listOfNotNull(groupDetail.takeUnless { it.equals(title, true) }, offer.owner.takeIf { it.isNotBlank() },
        validity(offer.starts, offer.ends), offer.conditions.takeIf { it.isNotBlank() }, offer.limit.takeIf { it.isNotBlank() },
        offer.promoCode.takeIf { it.isNotBlank() }?.let { "Промокод $it" }).joinToString(" · ")
    Surface(
        onClick = edit, enabled = enabled, modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (byBank) CashbackCategoryIcon(offer.category)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(offer.rateText, style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CashbackEditor(model: WalletModel, month: YearMonth, offer: CashbackOffer?, close: () -> Unit) {
    var category by rememberSaveable(offer?.id) { mutableStateOf(offer?.category.orEmpty()) }
    var bank by rememberSaveable(offer?.id) { mutableStateOf(offer?.bank.orEmpty()) }
    var rate by rememberSaveable(offer?.id) { mutableStateOf(offer?.rateInput.orEmpty()) }
    var name by rememberSaveable(offer?.id) { mutableStateOf(offer?.name.orEmpty()) }
    var owner by rememberSaveable(offer?.id) { mutableStateOf(offer?.owner.orEmpty()) }
    var startValue by rememberSaveable(offer?.id) { mutableStateOf(offer?.starts?.toString()) }
    var endValue by rememberSaveable(offer?.id) { mutableStateOf(offer?.ends?.toString()) }
    var conditions by rememberSaveable(offer?.id) { mutableStateOf(offer?.conditions.orEmpty()) }
    var limit by rememberSaveable(offer?.id) { mutableStateOf(offer?.limit.orEmpty()) }
    var promoCode by rememberSaveable(offer?.id) { mutableStateOf(offer?.promoCode.orEmpty()) }
    var details by rememberSaveable(offer?.id) { mutableStateOf(conditions.isNotBlank() || limit.isNotBlank() || promoCode.isNotBlank()) }
    var dateField by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val start = startValue?.let(LocalDate::parse)
    val end = endValue?.let(LocalDate::parse)
    val parsedRate = CashbackOffer.parseRate(rate)
    val rangeError = start != null && end != null && start.isAfter(end)
    val available = !model.busy
    ModalBottomSheet(
        onDismissRequest = { if (available) close() },
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Text(if (offer == null) "Добавить кешбэк" else "Изменить кешбэк", style = MaterialTheme.typography.headlineSmall)
            Text(month.label(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            CashbackChoiceField(
                value = category, label = "Категория", customLabel = "Своя категория", inputLabel = "Название категории",
                options = CashbackCategory.entries.map(CashbackCategory::label) + model.cashbackCategories,
                enabled = available, optionIcon = { CashbackCategoryIcon(it) },
            ) { category = CashbackCategory.presetName(it) ?: it }
            CashbackChoiceField(
                value = bank, label = "Банк", customLabel = "Свой банк", inputLabel = "Название банка",
                options = CashbackBank.entries.map(CashbackBank::label) + model.cashbackBanks,
                enabled = available,
            ) { bank = CashbackBank.presetName(it) ?: it }
            OutlinedTextField(rate, { rate = it.take(6) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Кешбэк, %") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                enabled = available, isError = rate.isNotBlank() && parsedRate == null,
                supportingText = if (rate.isNotBlank() && parsedRate == null) {
                    { Text("Введите процент от 0,01 до 100") }
                } else null)
            CashbackField(name, { name = it.take(100) }, "Название предложения (необязательно)", available)
            CashbackField(owner, { owner = it.take(60) }, "Владелец (необязательно)", available)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { dateField = "start" }, enabled = available, modifier = Modifier.weight(1f)) {
                    Text(start?.format(FullDate)?.let { "С $it" } ?: "Дата начала")
                }
                OutlinedButton(onClick = { dateField = "end" }, enabled = available, modifier = Modifier.weight(1f)) {
                    Text(end?.format(FullDate)?.let { "До $it" } ?: "Дата окончания")
                }
            }
            if (rangeError) Text("Дата окончания раньше даты начала.", color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { details = !details }) { Text(if (details) "Скрыть дополнительные поля" else "Условия, лимит и промокод") }
            if (details) {
                OutlinedTextField(conditions, { conditions = it.take(2000) }, Modifier.fillMaxWidth(),
                    label = { Text("Условия") }, maxLines = 4, enabled = available)
                CashbackField(limit, { limit = it.take(160) }, "Лимит кешбэка", available)
                CashbackField(promoCode, { promoCode = it.take(160) }, "Промокод", available)
            }
            Button(
                onClick = {
                    if (parsedRate != null) model.saveCashback(CashbackOffer(
                        id = offer?.id ?: UUID.randomUUID().toString(), month = month, category = category.trim(),
                        bank = bank.trim(), rate = parsedRate, name = name.trim(), owner = owner.trim(), starts = start, ends = end,
                        conditions = conditions.trim(), limit = limit.trim(), promoCode = promoCode.trim(),
                    ), close)
                },
                enabled = available && category.isNotBlank() && bank.isNotBlank() && parsedRate != null && !rangeError,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Сохранить") }
            if (offer != null) TextButton(onClick = { confirmDelete = true }, enabled = available) {
                Text("Удалить запись", color = MaterialTheme.colorScheme.error)
            }
        }
    }
    dateField?.let { field ->
        CashbackDatePicker(if (field == "start") start else end, month, dismiss = { dateField = null }) { date ->
            if (field == "start") startValue = date?.toString() else endValue = date?.toString()
            dateField = null
        }
    }
    if (confirmDelete && offer != null) {
        AlertDialog(
            onDismissRequest = { if (available) confirmDelete = false }, title = { Text("Удалить запись?") },
            confirmButton = {
                TextButton(onClick = { model.deleteCashback(offer.id, close) }, enabled = available) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }, enabled = available) { Text("Отмена") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CashbackChoiceField(
    value: String,
    label: String,
    customLabel: String,
    inputLabel: String,
    options: List<String>,
    enabled: Boolean,
    optionIcon: (@Composable (String) -> Unit)? = null,
    select: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }

    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (enabled) expanded = it }) {
        OutlinedTextField(
            value = value, onValueChange = {}, readOnly = true, enabled = enabled, singleLine = true,
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled),
            label = { Text(label) }, leadingIcon = if (optionIcon == null) null else { { optionIcon(value) } },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(customLabel) },
                leadingIcon = { Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.primary) },
                onClick = { expanded = false; newName = ""; adding = true },
            )
            HorizontalDivider()
            for (option in options) DropdownMenuItem(
                text = { Text(option) }, leadingIcon = if (optionIcon == null) null else { { optionIcon(option) } },
                onClick = { expanded = false; select(option) },
            )
        }
    }
    if (adding) {
        AlertDialog(
            onDismissRequest = { adding = false }, title = { Text(customLabel) },
            text = { CashbackField(newName, { newName = it.take(60) }, inputLabel, true) },
            confirmButton = {
                TextButton(onClick = {
                    val name = newName.trim()
                    select(options.firstOrNull { it.equals(name, true) } ?: name)
                    adding = false
                }, enabled = newName.isNotBlank()) { Text("Выбрать") }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Отмена") } },
        )
    }
}

@Composable
internal fun CashbackCategoryIcon(category: String) {
    Icon(painterResource(CashbackCategory.iconFor(category)), null, Modifier.size(19.dp),
        tint = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun CashbackField(value: String, change: (String) -> Unit, label: String, enabled: Boolean) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        enabled = enabled, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CashbackDatePicker(current: LocalDate?, month: YearMonth, dismiss: () -> Unit, select: (LocalDate?) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = current?.utcMillis(),
        initialDisplayedMonthMillis = (current ?: month.atDay(1)).utcMillis())
    DatePickerDialog(
        onDismissRequest = dismiss,
        confirmButton = {
            TextButton(onClick = { select(state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate() }) },
                enabled = state.selectedDateMillis != null) { Text("Готово") }
        },
        dismissButton = {
            if (current != null) TextButton(onClick = { select(null) }) { Text("Убрать дату") }
            TextButton(onClick = dismiss) { Text("Отмена") }
        },
    ) { DatePicker(state) }
}

private fun LocalDate.utcMillis() = atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
internal fun YearMonth.label() = format(MonthLabel).replaceFirstChar { it.titlecase(Russian) }

internal fun validity(start: LocalDate?, end: LocalDate?): String? = when {
    start != null && end != null -> "${start.format(ShortDate)} – ${end.format(ShortDate)}"
    start != null -> "С ${start.format(ShortDate)}"
    end != null -> "До ${end.format(ShortDate)}"
    else -> null
}
