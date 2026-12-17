package io.github.nefedovnd.loyaltywallet

import android.app.Activity
import android.security.KeyChain
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AppleWalletScreen(model: WalletModel) {
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val install = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) model.notice = "Сертификат установлен. Выберите его для подписи."
    }
    val browse = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val data = withContext(Dispatchers.IO) { model.store.open(uri).use { readLimited(it, 128 * 1024) } }
                install.launch(KeyChain.createInstallIntent().putExtra(KeyChain.EXTRA_PKCS12, data))
            }.onFailure { model.notice = "Не удалось открыть хранилище сертификата .p12." }
        }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Сертификат Pass Type ID", style = MaterialTheme.typography.headlineSmall)
        Text("Apple Wallet принимает файлы .pkpass с подписью Apple. Для подписи выберите сертификат Pass Type ID с закрытым ключом из хранилища Android.")
        if (model.appleSigningName != null) {
            Text("Подключён сертификат ${model.appleSigningName}", color = MaterialTheme.colorScheme.primary)
        }
        Button(enabled = !model.busy && activity != null, onClick = {
            if (activity != null) KeyChain.choosePrivateKeyAlias(activity, { alias ->
                if (alias != null) activity.runOnUiThread { model.setAppleSigning(alias) }
            }, arrayOf("RSA"), null, null, -1, model.appleSigningName)
        }) { Text("Выбрать сертификат") }
        TextButton(onClick = { browse.launch(arrayOf("application/x-pkcs12", "application/pkcs12", "application/octet-stream")) },
            enabled = !model.busy) { Text("Установить сертификат из .p12") }
        if (model.appleSigningName != null) {
            TextButton(onClick = { model.setAppleSigning(null) }, enabled = !model.busy) { Text("Отключить подпись") }
        }
        Text("Файл без подписи можно открыть в «Кармане». Для Apple Wallet отправляйте подписанный .pkpass.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
