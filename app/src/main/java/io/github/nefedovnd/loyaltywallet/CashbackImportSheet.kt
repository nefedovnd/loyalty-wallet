package io.github.nefedovnd.loyaltywallet

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.json.JSONException
import java.time.YearMonth
import java.time.format.DateTimeParseException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CashbackImportSheet(model: WalletModel, month: YearMonth, close: () -> Unit, done: (YearMonth, Boolean) -> Unit) {
    val context = LocalContext.current
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    val prompt = remember(month) { cashbackExportPrompt(month) }
    var showPrompt by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<CashbackImport?>(null) }
    var selected by remember { mutableStateOf(emptySet<String>()) }

    fun enter(value: String) {
        text = value.take(CASHBACK_IMPORT_LIMIT + 1)
        error = null
    }

    fun toggle(id: String) {
        selected = if (id in selected) selected - id else selected + id
    }

    ModalBottomSheet(onDismissRequest = { if (!model.busy) close() },
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        val batch = result
        Column(Modifier.fillMaxWidth().imePadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (batch == null) "Добавить с помощью ИИ" else "Проверить импорт", style = MaterialTheme.typography.headlineSmall)
            if (batch == null) {
                LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                    item {
                        Text("Добавь текст формата к своему промпту в ChatGPT. Затем отправь «Экспорт для Кармана» и вставь сюда ответ за нужный месяц.")
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { showPrompt = !showPrompt }) {
                                Text(if (showPrompt) "Скрыть текст" else "Текст формата")
                            }
                            TextButton(onClick = {
                                clipboard.setPrimaryClip(ClipData.newPlainText("Формат импорта «Карман»", prompt))
                                copied = true
                            }) { Text(if (copied) "Скопировано" else "Скопировать промпт") }
                        }
                    }
                    if (showPrompt) item {
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            SelectionContainer { Text(prompt, Modifier.fillMaxWidth().padding(13.dp), style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                    item {
                        OutlinedTextField(text, ::enter, Modifier.fillMaxWidth().heightIn(min = 132.dp),
                            label = { Text("Ответ ChatGPT в формате JSON") }, maxLines = 7, isError = error != null)
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    }
                    item {
                        TextButton(onClick = {
                            val clip = clipboard.primaryClip
                            val value = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).text?.toString() else null
                            if (value.isNullOrBlank()) error = "В буфере обмена нет текста." else enter(value)
                        }) { Text("Вставить из буфера") }
                    }
                }
                Button(onClick = {
                    try {
                        val parsed = CashbackImport.read(text)
                        selected = (parsed.offers.map { it.id } + parsed.promos.map { it.id }).toSet()
                        result = parsed
                    } catch (_: JSONException) {
                        error = "Не удалось прочитать JSON. Скопируй ответ целиком и попробуй снова."
                    } catch (_: DateTimeParseException) {
                        error = "Проверь месяц в поле month. Нужен формат ГГГГ-ММ."
                    } catch (problem: IllegalArgumentException) {
                        error = problem.message ?: "Проверь формат ответа."
                    } catch (problem: IllegalStateException) {
                        error = problem.message ?: "Проверь формат ответа."
                    }
                }, enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Проверить данные") }
            } else {
                Text("Месяц импорта · ${batch.month.label()}", style = MaterialTheme.typography.titleMedium)
                LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (batch.review.isNotEmpty()) item {
                        Text("Нужно проверить", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                    }
                    items(batch.review) { warning -> Text(warning, style = MaterialTheme.typography.bodySmall) }
                    if (batch.offers.isNotEmpty()) item { Text("Кешбэк", style = MaterialTheme.typography.titleMedium) }
                    items(batch.offers, key = CashbackOffer::id) { offer ->
                        ImportRow("${offer.rateText} · ${offer.name.ifBlank { offer.category }}",
                            listOf(offer.category.takeUnless { it.equals(offer.name, true) }.orEmpty(), offer.bank, offer.owner,
                                validity(offer.starts, offer.ends).orEmpty(), offer.conditions, offer.limit, offer.promoCode),
                            offer.id in selected, !model.busy) { toggle(offer.id) }
                    }
                    if (batch.promos.isNotEmpty()) item { Text("Промокоды и скидки", style = MaterialTheme.typography.titleMedium) }
                    items(batch.promos, key = CashbackPromo::id) { promo ->
                        ImportRow(promo.title, listOf(promo.discount, promo.code, promo.bank, promo.owner,
                            validity(promo.starts, promo.ends).orEmpty(), promo.conditions), promo.id in selected, !model.busy) { toggle(promo.id) }
                    }
                    if (batch.offers.isEmpty() && batch.promos.isEmpty()) item { Text("Нет записей для импорта.") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { result = null }, enabled = !model.busy) { Text("Назад") }
                    Button(onClick = {
                        model.importCashback(batch, selected) { done(batch.month, batch.offers.none { it.id in selected }) }
                    }, enabled = selected.isNotEmpty() && !model.busy) { Text("Импортировать (${selected.size})") }
                }
            }
        }
    }
}

@Composable
private fun ImportRow(title: String, details: List<String>, selected: Boolean, enabled: Boolean, toggle: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().toggleable(selected, enabled = enabled, role = Role.Checkbox, onValueChange = { toggle() })
            .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Checkbox(selected, onCheckedChange = null, enabled = enabled)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                val detail = details.filter(String::isNotBlank).joinToString(" · ")
                if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
