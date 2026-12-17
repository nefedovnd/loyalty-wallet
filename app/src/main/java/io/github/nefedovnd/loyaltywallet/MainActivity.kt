package io.github.nefedovnd.loyaltywallet

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat

class MainActivity : ComponentActivity() {
    private val model by viewModels<WalletModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) receive(intent)
        setContent { WalletTheme { WalletApp(model) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        val uris = when (intent.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE ->
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
        }
        model.receive(ImportRequest(uris, intent.type?.startsWith("image/") == true))
    }
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF5C408E), onPrimary = Color.White,
    primaryContainer = Color(0xFFEADDFF), onPrimaryContainer = Color(0xFF2C174D),
    secondary = Color(0xFF256653), secondaryContainer = Color(0xFFBCEED9), onSecondaryContainer = Color(0xFF15392F),
    tertiary = Color(0xFF875063), tertiaryContainer = Color(0xFFFFDBE6), onTertiaryContainer = Color(0xFF402031),
    background = Color(0xFFFAF8FF), onBackground = Color(0xFF211B2C),
    surface = Color(0xFFFAF8FF), onSurface = Color(0xFF211B2C),
    surfaceVariant = Color(0xFFE9E2EF), onSurfaceVariant = Color(0xFF4F4759),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF5F0FC),
    surfaceContainer = Color(0xFFF0EAF8), surfaceContainerHigh = Color(0xFFEAE3F3),
    outline = Color(0xFF82778D), outlineVariant = Color(0xFFD8CFE2),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFD6BEFF), onPrimary = Color(0xFF362352),
    primaryContainer = Color(0xFF513879), onPrimaryContainer = Color(0xFFF2E6FF),
    secondary = Color(0xFFACE6D0), secondaryContainer = Color(0xFF204D40), onSecondaryContainer = Color(0xFFBCEED9),
    tertiary = Color(0xFFECB8CA), tertiaryContainer = Color(0xFF603747), onTertiaryContainer = Color(0xFFFFDBE6),
    background = Color(0xFF15111D), surface = Color(0xFF15111D), onSurface = Color(0xFFEDE5F5),
    onBackground = Color(0xFFEDE5F5), surfaceVariant = Color(0xFF483F53), onSurfaceVariant = Color(0xFFD8CDE3),
    surfaceContainerLowest = Color(0xFF100D18), surfaceContainerLow = Color(0xFF201929),
    surfaceContainer = Color(0xFF241D2E), surfaceContainerHigh = Color(0xFF30263F),
    outline = Color(0xFFA194AF), outlineVariant = Color(0xFF4C4256),
)

@Composable
private fun WalletTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WalletApp(model: WalletModel) {
    val context = LocalContext.current
    val snacks = remember { SnackbarHostState() }
    var discardScan by rememberSaveable { mutableStateOf(false) }
    var sharingCardId by rememberSaveable { mutableStateOf<String?>(null) }
    val pickFront = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { model.photo(it, front = true) }
    }
    val pickBack = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { model.photo(it, front = false) }
    }
    val screenshots = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) {
        if (it.isNotEmpty()) model.readScreenshots(it)
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        if (it.isNotEmpty()) model.importFiles(it)
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) {
        it?.let { uri -> model.export(uri, Transfer.BACKUP) }
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
        it?.let { uri -> model.export(uri, Transfer.CSV) }
    }
    val grantInstall = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val ready = model.apk
        if (ready != null && context.packageManager.canRequestPackageInstalls()) {
            runCatching { context.startActivity(model.updates.installIntent(ready)) }
                .onFailure { model.notice = "Системный установщик недоступен." }
        }
    }
    val requestImages = { PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly) }
    val openFiles = { import.launch(arrayOf("*/*")) }
    val onBack: () -> Unit = {
        if (!model.busy) {
            when (model.screen) {
                Screen.HOME -> Unit
                Screen.DETAIL, Screen.TRANSFER -> model.screen = Screen.HOME
                Screen.UPDATES -> model.screen = Screen.TRANSFER
                Screen.EDIT -> model.closeEditor()
                Screen.SCAN -> discardScan = true
            }
        }
    }
    BackHandler(model.screen != Screen.HOME, onBack = onBack)
    LaunchedEffect(model.notice) {
        val message = model.notice ?: return@LaunchedEffect
        snacks.showSnackbar(message, withDismissAction = true)
        if (model.notice == message) model.notice = null
    }
    LaunchedEffect(model.busy, model.requests, model.screen) {
        if (model.screen != Screen.EDIT && model.screen != Screen.SCAN) model.takeRequest()
    }
    LaunchedEffect(model.pendingShare) {
        val intent = model.pendingShare ?: return@LaunchedEffect
        runCatching { context.startActivity(Intent.createChooser(intent, "Поделиться картой")) }
            .onFailure { model.notice = "Меню отправки недоступно." }
        model.finishSharing()
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        if (model.screen == Screen.HOME) {
                            WalletBrand()
                        } else {
                            Text(
                                when (model.screen) {
                                    Screen.HOME -> "Карман"
                                    Screen.DETAIL -> "Карта"
                                    Screen.EDIT -> if (model.current?.id == model.draft?.id && model.draft != null)
                                        "Редактирование" else "Новая карта"
                                    Screen.TRANSFER -> "Данные и настройки"
                                    Screen.UPDATES -> "Обновления"
                                    Screen.SCAN -> "Перенос карт"
                                },
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    },
                    navigationIcon = {
                        if (model.screen != Screen.HOME) {
                            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                        }
                    },
                    actions = {
                        if (model.screen == Screen.HOME) {
                            IconButton(enabled = !model.busy, onClick = { model.screen = Screen.TRANSFER }) {
                                Icon(Icons.Default.Settings, "Данные и настройки")
                            }
                        }
                        if (model.screen == Screen.DETAIL && model.current != null) {
                            IconButton(enabled = !model.busy, onClick = { sharingCardId = model.current?.id }) {
                                Icon(Icons.Default.Share, "Поделиться картой")
                            }
                        }
                    },
                )
                if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        snackbarHost = { SnackbarHost(snacks) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            when (model.screen) {
                Screen.HOME -> HomeScreen(
                    model, openFiles = openFiles,
                    openMigration = { model.screen = Screen.TRANSFER },
                )
                Screen.DETAIL -> model.current?.let { card -> DetailScreen(model, card) }
                Screen.EDIT -> model.draft?.let { card ->
                    EditScreen(model, card, { pickFront.launch(requestImages()) }, { pickBack.launch(requestImages()) })
                }
                Screen.TRANSFER -> TransferScreen(
                    canExport = model.cards.isNotEmpty() && !model.busy,
                    enabled = !model.busy && !model.loadError,
                    screenshots = { screenshots.launch(requestImages()) },
                    import = openFiles,
                    backup = { backup.launch("karman-backup.zip") },
                    csv = { csv.launch("karman-cards.csv") },
                    updates = { model.screen = Screen.UPDATES },
                )
                Screen.UPDATES -> UpdateScreen(model) {
                    val apk = model.apk ?: return@UpdateScreen
                    runCatching {
                        if (context.packageManager.canRequestPackageInstalls()) {
                            context.startActivity(model.updates.installIntent(apk))
                        } else {
                            grantInstall.launch(model.updates.installPermissionIntent())
                        }
                    }.onFailure { model.notice = "Системный установщик недоступен." }
                }
                Screen.SCAN -> ScanScreen(model)
            }
        }
    }
    val cardToShare = model.current?.takeIf { model.screen == Screen.DETAIL && it.id == sharingCardId }
    if (cardToShare != null) {
        CardShareSheet(cardToShare, dismiss = { sharingCardId = null }) { format ->
            sharingCardId = null
            model.share(cardToShare, format)
        }
    }
    if (discardScan) AlertDialog(
        onDismissRequest = { discardScan = false },
        title = { Text("Завершить перенос?") },
        text = { Text("Уже сохранённые карты останутся в кошельке.") },
        confirmButton = { TextButton(onClick = { discardScan = false; model.endScan() }) { Text("Завершить") } },
        dismissButton = { TextButton(onClick = { discardScan = false }) { Text("Продолжить") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CardShareSheet(card: WalletCard, dismiss: () -> Unit, share: (CardShareFormat) -> Unit) {
    ModalBottomSheet(onDismissRequest = dismiss) {
        Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 24.dp)) {
            Text("Поделиться картой", Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold)
            ActionRow("Файл карты ZIP", "Для импорта в «Карман». Включает обе стороны и примечание.") {
                share(CardShareFormat.ARCHIVE)
            }
            if (card.hasBarcode || card.front != null || card.back != null) {
                ActionRow(if (card.hasBarcode) "Код картинкой" else "Фото карты", "Можно открыть в любом приложении для изображений.") {
                    share(CardShareFormat.IMAGE)
                }
            }
        }
    }
}
