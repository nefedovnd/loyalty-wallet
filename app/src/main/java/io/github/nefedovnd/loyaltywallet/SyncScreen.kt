package io.github.nefedovnd.loyaltywallet

import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.Date

@Composable
internal fun SyncScreen(model: WalletModel, scan: () -> Unit, pick: () -> Unit) {
    val context = LocalContext.current
    val peer = model.syncPeer
    var disconnect by rememberSaveable { mutableStateOf(false) }
    var conflictId by rememberSaveable { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.large) {
            Text(
                "Подключите оба телефона к одной сети Wi-Fi или к точке доступа одного из них. " +
                    "Откройте этот экран на обоих телефонах. Синхронизация работает без аккаунта, почты и интернета.",
                Modifier.fillMaxWidth().padding(16.dp), color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        val invite = model.syncInvitation
        if (invite != null) {
            val bitmap = remember(invite) { WalletCard(type = CodeType.QR, value = invite.qrText()).barcodeBitmap().asImageBitmap() }
            Image(bitmap, "QR-код для привязки телефона", Modifier.sizeIn(maxWidth = 264.dp).fillMaxWidth()
                .aspectRatio(1f).align(Alignment.CenterHorizontally), filterQuality = FilterQuality.None)
        }
        if (model.syncStatus.isNotBlank()) Text(model.syncStatus, color = MaterialTheme.colorScheme.primary)
        if (model.syncRunning) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(onClick = model::stopSync) { Text("Остановить") }
        } else if (peer == null) {
            Text("Привяжите телефоны один раз через QR-код.")
            ActionRow("Показать QR-код", "На первом телефоне", !model.busy, model::showSyncQr)
            ActionRow("Отсканировать QR-код", "На втором телефоне", !model.busy, scan)
            TextButton(onClick = pick, enabled = !model.busy) { Text("QR-код с изображения") }
        } else {
            Text("Телефон привязан", style = MaterialTheme.typography.titleLarge)
            Text(if (peer.host) "Нажмите «Синхронизировать» здесь, затем на втором телефоне."
                else "Нажмите «Синхронизировать» на первом телефоне, затем здесь.")
            Button(onClick = model::synchronizeCards, enabled = !model.busy) { Text("Синхронизировать") }
            if (model.lastSync > 0) {
                val date = Date(model.lastSync)
                Text("Последняя синхронизация · ${DateFormat.getDateFormat(context).format(date)} " +
                    DateFormat.getTimeFormat(context).format(date), style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = { disconnect = true }, enabled = !model.busy) { Text("Удалить привязку") }
        }
        if (model.syncConflicts.isNotEmpty()) {
            HorizontalDivider()
            Text("Карты с разными версиями", style = MaterialTheme.typography.titleMedium)
            for ((id, choices) in model.syncConflicts) {
                val name = choices.firstNotNullOfOrNull { it.card?.name } ?: "Карта"
                ActionRow(name, "Выбрать версию", !model.busy) { conflictId = id }
            }
        }
    }
    if (disconnect) {
        AlertDialog(
            onDismissRequest = { disconnect = false }, title = { Text("Удалить привязку?") },
            text = { Text("Карты останутся на обоих телефонах. Чтобы снова синхронизировать их, удалите привязку и на втором телефоне, затем свяжите устройства заново.") },
            confirmButton = { TextButton(onClick = { disconnect = false; model.forgetSyncPeer() }) { Text("Удалить привязку") } },
            dismissButton = { TextButton(onClick = { disconnect = false }) { Text("Отмена") } },
        )
    }
    val id = conflictId
    val choices = model.syncConflicts[id]
    if (id != null && choices != null) {
        AlertDialog(
            onDismissRequest = { conflictId = null }, title = { Text("Выбрать версию карты") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (choice in choices) {
                        val card = choice.card
                        if (card == null) {
                            Text("В этой версии карта удалена.")
                        } else {
                            Text(card.name, style = MaterialTheme.typography.titleMedium)
                            val details = listOf(card.value, card.type.label, card.caption, card.category, card.note,
                                if (card.favorite) "В избранном" else "Без отметки «Избранное»",
                                if (card.pinned) "Закреплена" else "Не закреплена").filter(String::isNotBlank)
                            Text(details.joinToString("\n"), style = MaterialTheme.typography.bodyMedium)
                            if (card.front != null || card.back != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (card.front != null) CardArt(card, model.store, Modifier.weight(1f).height(72.dp))
                                    if (card.back != null) CardArt(card, model.store, Modifier.weight(1f).height(72.dp), back = true)
                                }
                            }
                        }
                        TextButton(onClick = { conflictId = null; model.resolveSyncConflict(id, choice) }) {
                            Text(if (card == null) "Подтвердить удаление" else "Оставить эту версию")
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { conflictId = null }) { Text("Закрыть") } },
        )
    }
}
