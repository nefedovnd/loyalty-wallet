package io.github.nefedovnd.loyaltywallet

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri

@Composable
internal fun ActionRow(title: String, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun TransferScreen(
    canExport: Boolean, enabled: Boolean, themeMode: ThemeMode, selectTheme: (ThemeMode) -> Unit,
    themePalette: ThemePalette, selectPalette: (ThemePalette) -> Unit, sync: () -> Unit,
    cashbackEnabled: Boolean, enableCashback: (Boolean) -> Unit,
    screenshots: () -> Unit, import: () -> Unit, backup: () -> Unit,
    csv: () -> Unit, updates: () -> Unit, appleWallet: () -> Unit, addWidget: () -> Unit,
) {
    var choosingTheme by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        ActionRow("Тема оформления", "${themeMode.label} · ${themePalette.label}") { choosingTheme = true }
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Row(
                Modifier.fillMaxWidth().toggleable(cashbackEnabled, role = Role.Switch, onValueChange = enableCashback)
                    .padding(15.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Кешбэк на месяц", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Показывать раздел на главном экране", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = cashbackEnabled, onCheckedChange = null)
            }
        }
        ActionRow("Синхронизация карт", "Между телефонами по Wi-Fi", enabled, sync)
        HorizontalDivider()
        Text("Импорт", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        ActionRow("Из mobile-pocket", "Откройте карты в mobile-pocket, сделайте скриншоты с кодами и выберите их здесь.",
            enabled, screenshots)
        ActionRow("Из файла", "Apple Wallet (.pkpass, .pkpasses), ZIP-копия, CSV или JSON", enabled, import)
        HorizontalDivider()
        Text("Экспорт", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        ActionRow("Резервная копия ZIP", "Включает изображения, номера, примечания и избранное", canExport, backup)
        ActionRow("Таблица CSV", "Названия, номера, форматы и примечания", canExport, csv)
        HorizontalDivider()
        ActionRow("Добавить виджет", "Открывать коды карт с главного экрана", onClick = addWidget)
        ActionRow("Подпись Apple Wallet", "Сертификат для экспорта .pkpass", onClick = appleWallet)
        ActionRow("Обновления приложения", "Текущая версия ${BuildConfig.VERSION_NAME} · GitHub", onClick = updates)
    }
    if (choosingTheme) {
        AlertDialog(
            onDismissRequest = { choosingTheme = false },
            title = { Text("Тема оформления") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Режим", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.selectableGroup()) {
                        for (mode in ThemeMode.entries) {
                            ThemeOption(mode.label, themeMode == mode, { selectTheme(mode) })
                        }
                    }
                    Text("Палитра", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.selectableGroup()) {
                        for (palette in ThemePalette.entries) {
                            ThemeOption(palette.label, themePalette == palette, { selectPalette(palette) }) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    for (dark in listOf(false, true)) {
                                        val colors = palette.colors(dark)
                                        Box(Modifier.size(24.dp).background(colors.surface, CircleShape)
                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                                            contentAlignment = Alignment.Center) {
                                            Box(Modifier.size(10.dp).background(colors.primary, CircleShape))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosingTheme = false }) { Text("Закрыть") } },
        )
    }
}

@Composable
private fun ThemeOption(label: String, selected: Boolean, choose: () -> Unit, swatches: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = choose),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        swatches()
    }
}

@Composable
internal fun ScanScreen(model: WalletModel) {
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 26.dp),
    ) {
        item {
            Text("Карты со скриншотов", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text("Откройте каждую карту, проверьте код и укажите своё название.",
                Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (model.scanFailures > 0) Text("Не удалось открыть изображений: ${model.scanFailures}",
                Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.error)
        }
        items(model.scans, key = WalletCard::id) { card ->
            Surface(
                onClick = { model.edit(card, Screen.SCAN) }, enabled = !model.busy,
                shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(13.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    CardArt(card, model.store, Modifier.weight(.32f).height(96.dp), back = true, thumbnail = true)
                    Column(Modifier.weight(.68f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(if (card.value.isEmpty()) "Код не распознан" else card.type.label,
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(card.value.take(90).ifEmpty { "Введите номер вручную или сохраните изображение." },
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
internal fun UpdateBanner(release: WalletRelease, enabled: Boolean, open: () -> Unit) {
    Surface(
        onClick = open, enabled = enabled, shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.Info, null)
            Text("Доступно обновление ${release.version}", Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
        }
    }
}

@Composable
internal fun UpdateScreen(model: WalletModel, install: () -> Unit) {
    val context = LocalContext.current
    var token by remember { mutableStateOf("") }
    var editingToken by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Версия ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        Button(onClick = { model.checkUpdates() }, enabled = !model.updating) { Text("Проверить обновления") }
        if (model.updating) LinearProgressIndicator(Modifier.fillMaxWidth())
        model.available?.let { release ->
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("Версия ${release.version}", style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold)
                    if (release.notes.isNotBlank()) Text(release.notes, style = MaterialTheme.typography.bodyMedium)
                    if (model.apk == null) {
                        FilledTonalButton(onClick = { model.downloadUpdate(release) }, enabled = !model.updating) {
                            Text("Скачать обновление")
                        }
                    } else {
                        FilledTonalButton(onClick = install, enabled = !model.updating) { Text("Установить обновление") }
                    }
                }
            }
        }
        if (model.updateStatus.isNotBlank()) Text(model.updateStatus, color = MaterialTheme.colorScheme.primary)
        HorizontalDivider()
        if (editingToken) {
            Text("Создайте fine-grained token в GitHub. Выберите только loyalty-wallet и разрешение Contents: Read-only.")
            TextButton(onClick = {
                val url = "https://github.com/settings/personal-access-tokens/new?name=Karman%20Android&contents=read"
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
                    .onFailure { model.notice = "Не удалось открыть настройки GitHub." }
            }) { Text("Открыть настройки токенов GitHub") }
            OutlinedTextField(
                token, { token = it.take(300) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                visualTransformation = PasswordVisualTransformation(), label = { Text("Токен GitHub") },
                enabled = !model.updating,
            )
            Button(enabled = token.isNotBlank() && !model.updating, onClick = {
                model.configureUpdates(token) {
                    token = ""
                    editingToken = false
                }
            }) { Text("Подключить доступ") }
            TextButton(enabled = !model.updating, onClick = {
                token = ""
                editingToken = false
            }) { Text("Отмена") }
        } else {
            TextButton(onClick = { editingToken = true }, enabled = !model.updating) {
                Text(if (model.configured) "Заменить токен GitHub" else "Подключить закрытый репозиторий")
            }
            if (model.configured) {
                TextButton(onClick = model::disconnectUpdates, enabled = !model.updating) { Text("Удалить токен") }
            }
        }
    }
}
