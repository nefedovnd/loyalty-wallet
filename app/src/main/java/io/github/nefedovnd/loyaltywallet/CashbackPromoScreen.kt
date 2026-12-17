package io.github.nefedovnd.loyaltywallet

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.UUID

@Composable
internal fun CashbackPromos(model: WalletModel, month: YearMonth, editPromo: (CashbackPromo) -> Unit, editOffer: (CashbackOffer) -> Unit) {
    val context = LocalContext.current
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    val promos = model.cashbackPromos.filter { it.month == month }
    val linked = model.cashbackOffers.orEmpty().filter { it.month == month && it.promoCode.isNotBlank() }
    fun copy(code: String) {
        clipboard.setPrimaryClip(ClipData.newPlainText("Промокод", code))
        model.notice = "Промокод скопирован."
    }
    if (promos.isEmpty() && linked.isEmpty()) {
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Text("На этот месяц пока нет промокодов и скидок.", Modifier.padding(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 98.dp)) {
        items(promos, key = CashbackPromo::id) { promo ->
            PromoRow(promo.title, promo.code, listOf(promo.discount, promo.bank, promo.owner,
                validity(promo.starts, promo.ends).orEmpty(), promo.conditions), !model.busy,
                onEdit = { editPromo(promo) }, copy = { copy(promo.code) })
        }
        if (linked.isNotEmpty()) item { Text("Промокоды к кешбэку", style = MaterialTheme.typography.titleMedium) }
        items(linked, key = CashbackOffer::id) { offer ->
            PromoRow(offer.name.ifBlank { offer.category }, offer.promoCode,
                listOf(offer.rateText, offer.bank, offer.owner, validity(offer.starts, offer.ends).orEmpty(), offer.conditions, offer.limit),
                !model.busy, onEdit = { editOffer(offer) }, copy = { copy(offer.promoCode) })
        }
    }
}

@Composable
private fun PromoRow(title: String, code: String, details: List<String>, enabled: Boolean, onEdit: () -> Unit, copy: () -> Unit) {
    Surface(onClick = onEdit, enabled = enabled, modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            val detail = details.filter(String::isNotBlank).joinToString(" · ")
            if (detail.isNotEmpty()) Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (code.isNotBlank()) {
                Text(code, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = copy, enabled = enabled) { Text("Скопировать код") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CashbackPromoEditor(model: WalletModel, month: YearMonth, promo: CashbackPromo?, close: () -> Unit) {
    var title by rememberSaveable(promo?.id) { mutableStateOf(promo?.title.orEmpty()) }
    var code by rememberSaveable(promo?.id) { mutableStateOf(promo?.code.orEmpty()) }
    var discount by rememberSaveable(promo?.id) { mutableStateOf(promo?.discount.orEmpty()) }
    var bank by rememberSaveable(promo?.id) { mutableStateOf(promo?.bank.orEmpty()) }
    var owner by rememberSaveable(promo?.id) { mutableStateOf(promo?.owner.orEmpty()) }
    var conditions by rememberSaveable(promo?.id) { mutableStateOf(promo?.conditions.orEmpty()) }
    var startValue by rememberSaveable(promo?.id) { mutableStateOf(promo?.starts?.toString()) }
    var endValue by rememberSaveable(promo?.id) { mutableStateOf(promo?.ends?.toString()) }
    var dateField by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val start = startValue?.let(LocalDate::parse)
    val end = endValue?.let(LocalDate::parse)
    val rangeError = start != null && end != null && start.isAfter(end)
    val available = !model.busy
    ModalBottomSheet(onDismissRequest = { if (available) close() },
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        LazyColumn(Modifier.fillMaxWidth().imePadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(if (promo == null) "Добавить промокод или скидку" else "Изменить предложение", style = MaterialTheme.typography.headlineSmall)
                Text(month.label(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item { CashbackField(title, { title = it.take(100) }, "Название предложения", available) }
            item { CashbackField(code, { code = it.take(160) }, "Промокод", available) }
            item { CashbackField(discount, { discount = it.take(200) }, "Описание скидки", available) }
            item { CashbackField(bank, { bank = it.take(60) }, "Банк (необязательно)", available) }
            item { CashbackField(owner, { owner = it.take(60) }, "Владелец (необязательно)", available) }
            item {
                OutlinedTextField(conditions, { conditions = it.take(2000) }, Modifier.fillMaxWidth(),
                    label = { Text("Условия") }, maxLines = 4, enabled = available)
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { dateField = "start" }, modifier = Modifier.weight(1f), enabled = available) {
                        Text(start?.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))?.let { "С $it" } ?: "Дата начала")
                    }
                    OutlinedButton(onClick = { dateField = "end" }, modifier = Modifier.weight(1f), enabled = available) {
                        Text(end?.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))?.let { "До $it" } ?: "Дата окончания")
                    }
                }
                if (rangeError) Text("Дата окончания раньше даты начала.", color = MaterialTheme.colorScheme.error)
            }
            item {
                Button(onClick = { model.saveCashbackPromo(CashbackPromo(
                    id = promo?.id ?: UUID.randomUUID().toString(), month = month, title = title.trim(), code = code.trim(),
                    discount = discount.trim(), bank = bank.trim(), owner = owner.trim(), conditions = conditions.trim(), starts = start, ends = end,
                ), close) }, modifier = Modifier.fillMaxWidth(),
                    enabled = available && title.isNotBlank() && (code.isNotBlank() || discount.isNotBlank()) && !rangeError) { Text("Сохранить") }
                if (promo != null) TextButton(onClick = { confirmDelete = true }, enabled = available) { Text("Удалить предложение") }
            }
        }
    }
    dateField?.let { field -> CashbackDatePicker(if (field == "start") start else end, month, dismiss = { dateField = null }) { date ->
        if (field == "start") startValue = date?.toString() else endValue = date?.toString()
        dateField = null
    } }
    if (promo != null && confirmDelete) AlertDialog(onDismissRequest = { if (available) confirmDelete = false },
        title = { Text("Удалить предложение?") },
        confirmButton = { TextButton(onClick = { model.deleteCashbackPromo(promo.id, close) }, enabled = available) { Text("Удалить") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }, enabled = available) { Text("Отмена") } })
}
