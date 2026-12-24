package io.github.nefedovnd.loyaltywallet

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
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
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class PurpleDarkWalletActivity : WalletScreenActivity()
class BlueLightWalletActivity : WalletScreenActivity()
class BlueDarkWalletActivity : WalletScreenActivity()

internal class WalletTaskHandoff(val state: Bundle, val models: ViewModelStore) {
    val token = UUID.randomUUID().toString()
}

private const val ThemeHandoffToken = "theme_handoff_token"

private class WalletSession(app: Application, val models: ViewModelStore) : ViewModel() {
    val model = ViewModelProvider(models, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[WalletModel::class.java]
    var leavingForTheme = false

    override fun onCleared() {
        if (!leavingForTheme) models.clear()
    }
}

open class WalletScreenActivity : ComponentActivity() {
    private var inheritedModels: ViewModelStore? = null
    private val session by viewModels<WalletSession> {
        viewModelFactory { initializer { WalletSession(application, inheritedModels ?: ViewModelStore()) } }
    }
    private val model get() = session.model

    override fun onCreate(savedInstanceState: Bundle?) {
        val handoff = (application as WalletApplication).takeTaskHandoff(intent.getStringExtra(ThemeHandoffToken))
        inheritedModels = handoff?.models
        super.onCreate(savedInstanceState ?: handoff?.state)
        enableEdgeToEdge()
        if (savedInstanceState == null && handoff == null) receive(intent)
        setContent {
            val dark = model.themeMode.usesDarkColors(isSystemInDarkTheme())
            val lifecycleState by lifecycle.currentStateFlow.collectAsState()
            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(0, 0) { dark },
                    navigationBarStyle = SystemBarStyle.auto(0xE6FFFFFF.toInt(), 0x801B1B1B.toInt()) { dark },
                )
            }
            val icon = LauncherIcon.forTheme(model.themePalette, dark)
            LaunchedEffect(icon) {
                updateTaskIcon(icon)
                updateLauncherIcon(icon)
            }
            LaunchedEffect(icon, lifecycleState) {
                if (lifecycleState == Lifecycle.State.RESUMED && this@WalletScreenActivity.javaClass != icon.activity) {
                    moveToThemedTask(icon)
                }
            }
            WalletTheme(model.themePalette, dark) { WalletApp(model) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
    }

    override fun onStart() {
        super.onStart()
        model.checkUpdates(automatic = true)
    }

    override fun onStop() {
        if (!session.leavingForTheme) {
            model.stopSync()
            model.stopAutomaticUpdateCheck()
        }
        super.onStop()
    }

    private fun moveToThemedTask(icon: LauncherIcon) {
        if (isFinishing || session.leavingForTheme) return
        // Carry the current screen state and model to the replacement task.
        val state = Bundle()
        super.onSaveInstanceState(state)
        val handoff = WalletTaskHandoff(state, session.models)
        val app = application as WalletApplication
        app.taskHandoff = handoff
        session.leavingForTheme = true
        // Recents can use the root activity's manifest icon even when it ignores TaskDescription.
        startActivity(Intent(Intent.ACTION_MAIN).setClass(this, icon.activity)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            .putExtra(ThemeHandoffToken, handoff.token))
        finishAndRemoveTask()
    }

    private fun receive(intent: Intent) {
        if (intent.action == CardWidget.OPEN_CODE) {
            intent.getStringExtra(CardWidget.CARD_ID)?.let(model::requestCard)
            return
        }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WalletApp(model: WalletModel) {
    val context = LocalContext.current
    val snacks = remember { SnackbarHostState() }
    val homeState = rememberSaveableStateHolder()
    val homePager = rememberPagerState(initialPage = if (model.showCashback) 1 else 0) { 2 }
    val homePage = if (model.cashbackEnabled) homePager.currentPage else 0
    val headerScrollThreshold = with(LocalDensity.current) { 24.dp.toPx() }
    val headerScroll = remember(model.screen, homePage, headerScrollThreshold) { WalletHeaderScroll(headerScrollThreshold) }
    val headerVisible = homePage != 0 || headerScroll.expanded
    val scope = rememberCoroutineScope()
    var discardScan by rememberSaveable { mutableStateOf(false) }
    var sharingCardId by rememberSaveable { mutableStateOf<String?>(null) }
    var photoSide by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var captureSide by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var captureFile by rememberSaveable { mutableStateOf<String?>(null) }
    var captureCardId by rememberSaveable { mutableStateOf<String?>(null) }
    var scanCardId by rememberSaveable { mutableStateOf<String?>(null) }
    var updatesFromHome by rememberSaveable { mutableStateOf(false) }
    val photoDirectory = remember(context) { File(context.cacheDir, "card-camera") }
    val pickFront = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { model.photo(it, front = true) }
    }
    val pickBack = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { model.photo(it, front = false) }
    }
    val pickCode = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { model.scanImage(it, scanCardId) }
        scanCardId = null
    }
    val scanCode = rememberLauncherForActivityResult(ScanContract()) { scan ->
        val code = scan.contents
        val type = scan.formatName?.let(CodeType::named)
        if (code != null && type != null && code.isNotEmpty() && code.length <= 4096) {
            model.setScannedCode(ScannedCode(code, type), scanCardId)
        } else if (code != null) {
            model.notice = "Формат или длина кода не поддерживаются."
        }
        scanCardId = null
    }
    val scanSync = rememberLauncherForActivityResult(ScanContract()) { scan ->
        scan.contents?.takeIf { model.screen == Screen.SYNC }?.let(model::pairSync)
    }
    val pickSync = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.takeIf { model.screen == Screen.SYNC }?.let(model::pairSyncImage)
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val name = captureFile
        val side = captureSide
        val cardId = captureCardId
        captureFile = null
        captureSide = null
        captureCardId = null
        if (name != null) {
            val file = File(photoDirectory, name)
            if (success && side != null && model.draft?.id == cardId) {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.camera-files", file)
                model.photo(uri, front = side, temporaryCapture = file)
            } else {
                file.delete()
            }
        }
    }
    val launchCamera = {
        runCatching {
            check(photoDirectory.isDirectory || photoDirectory.mkdirs())
            photoDirectory.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }
                ?.forEach { it.delete() }
            val file = File.createTempFile("photo-", ".jpg", photoDirectory)
            captureFile = file.name
            takePhoto.launch(FileProvider.getUriForFile(context, "${context.packageName}.camera-files", file))
        }.onFailure {
            captureFile?.let { File(photoDirectory, it).delete() }
            captureFile = null
            captureSide = null
            captureCardId = null
            model.notice = "Камера недоступна."
        }
        Unit
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed && captureCardId == model.draft?.id && captureSide != null) {
            launchCamera()
        } else {
            captureSide = null
            captureCardId = null
            if (!allowed) model.notice = "Разрешите «Карману» доступ к камере в настройках Android."
        }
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
    val startScan: () -> Unit = {
        scanCardId = model.draft?.id
        runCatching {
            scanCode.launch(ScanOptions().setCaptureActivity(CardScannerActivity::class.java)
                .setOrientationLocked(true).setPrompt("Наведите камеру на QR-код или штрихкод")
                .setBeepEnabled(false))
        }.onFailure { model.notice = "Сканер камеры недоступен." }
    }
    val openFiles = { import.launch(arrayOf("*/*")) }
    val onBack: () -> Unit = {
        if (!model.busy) {
            when (model.screen) {
                Screen.HOME -> scope.launch { homePager.animateScrollToPage(0) }
                Screen.DETAIL, Screen.TRANSFER -> model.screen = Screen.HOME
                Screen.UPDATES -> model.screen = if (updatesFromHome) Screen.HOME else Screen.TRANSFER
                Screen.APPLE_WALLET, Screen.SYNC -> model.screen = Screen.TRANSFER
                Screen.EDIT -> model.closeEditor()
                Screen.SCAN -> discardScan = true
            }
        }
    }
    BackHandler(model.screen != Screen.HOME || (model.cashbackEnabled && homePager.targetPage == 1), onBack = onBack)
    LaunchedEffect(homePager) {
        snapshotFlow { homePager.settledPage }.drop(1).collect { model.selectCashback(it == 1) }
    }
    LaunchedEffect(model.cashbackEnabled, model.showCashback) {
        val page = if (model.cashbackEnabled && model.showCashback) 1 else 0
        if (homePager.settledPage != page) homePager.scrollToPage(page)
    }
    LaunchedEffect(model.notice) {
        val message = model.notice ?: return@LaunchedEffect
        snacks.showSnackbar(message, withDismissAction = true)
        if (model.notice == message) model.notice = null
    }
    LaunchedEffect(model.busy, model.requests, model.screen) {
        if (model.screen != Screen.EDIT && model.screen != Screen.SCAN) model.takeRequest()
    }
    LaunchedEffect(model.busy, model.requestedCard) {
        if (!model.busy) model.openRequestedCard()
    }
    LaunchedEffect(model.pendingShare) {
        val intent = model.pendingShare ?: return@LaunchedEffect
        runCatching { context.startActivity(Intent.createChooser(intent, "Поделиться картой")) }
            .onFailure { model.notice = "Меню отправки недоступно." }
        model.finishSharing()
    }

    Scaffold(
        topBar = {
            Column(Modifier.windowInsetsPadding(TopAppBarDefaults.windowInsets.only(WindowInsetsSides.Top))) {
                WalletHeaderVisibility(headerVisible) {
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
                                        Screen.APPLE_WALLET -> "Подпись Apple Wallet"
                                        Screen.SYNC -> "Синхронизация"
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
                                val pinned = model.current?.pinned == true
                                IconButton(enabled = !model.busy, onClick = { model.current?.let(model::pin) }) {
                                    Icon(Icons.Default.Star, if (pinned) "Открепить карту" else "Закрепить карту",
                                        tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(enabled = !model.busy, onClick = { sharingCardId = model.current?.id }) {
                                    Icon(Icons.Default.Share, "Поделиться картой")
                                }
                            }
                        },
                    )
                }
                if (model.screen == Screen.HOME) {
                    model.available?.let { release ->
                        UpdateBanner(release, enabled = !model.busy) {
                            updatesFromHome = true
                            model.screen = Screen.UPDATES
                        }
                    }
                }
                if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        snackbarHost = { SnackbarHost(snacks) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            when (model.screen) {
                Screen.HOME -> {
                    val cards: @Composable () -> Unit = {
                        homeState.SaveableStateProvider("cards") {
                            HomeScreen(
                                model, headerScroll, showHeading = !model.cashbackEnabled, openFiles = openFiles,
                                openMigration = { model.screen = Screen.TRANSFER },
                                scan = { model.edit(null); startScan() },
                            )
                        }
                    }
                    if (model.cashbackEnabled) {
                        WalletHomePager(homePager, headerVisible, cards) {
                            homeState.SaveableStateProvider("cashback") { CashbackScreen(model) }
                        }
                    } else cards()
                }
                Screen.DETAIL -> model.current?.let { card -> DetailScreen(model, card) }
                Screen.EDIT -> model.draft?.let { card ->
                    EditScreen(model, card, { photoSide = true }, { photoSide = false }, startScan) {
                        scanCardId = card.id
                        pickCode.launch(requestImages())
                    }
                }
                Screen.TRANSFER -> TransferScreen(
                    canExport = model.cards.isNotEmpty() && !model.busy,
                    enabled = !model.busy && !model.loadError,
                    themeMode = model.themeMode,
                    selectTheme = model::setTheme,
                    themePalette = model.themePalette,
                    selectPalette = model::setPalette,
                    cashbackEnabled = model.cashbackEnabled,
                    enableCashback = model::enableCashback,
                    sync = { model.screen = Screen.SYNC },
                    screenshots = { screenshots.launch(requestImages()) },
                    import = openFiles,
                    backup = { backup.launch("karman-backup.zip") },
                    csv = { csv.launch("karman-cards.csv") },
                    updates = {
                        updatesFromHome = false
                        model.screen = Screen.UPDATES
                    },
                    appleWallet = { model.screen = Screen.APPLE_WALLET },
                    addWidget = {
                        if (!runCatching { CardWidget.requestPin(context) }.getOrDefault(false)) {
                            model.notice = "Добавьте «Карман» через меню виджетов главного экрана."
                        }
                    },
                )
                Screen.APPLE_WALLET -> AppleWalletScreen(model)
                Screen.SYNC -> SyncScreen(model, scan = {
                    runCatching {
                        scanSync.launch(ScanOptions().setCaptureActivity(CardScannerActivity::class.java)
                            .setDesiredBarcodeFormats(ScanOptions.QR_CODE).setOrientationLocked(true)
                            .setPrompt("Отсканируйте QR-код на другом телефоне").setBeepEnabled(false))
                    }.onFailure { model.notice = "Сканер камеры недоступен." }
                }, pick = { pickSync.launch(requestImages()) })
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
        CardShareSheet(cardToShare, model.appleSigningName != null, dismiss = { sharingCardId = null }) { format ->
            sharingCardId = null
            model.share(cardToShare, format)
        }
    }
    val choosingSide = photoSide
    if (choosingSide != null && model.screen == Screen.EDIT) {
        ModalBottomSheet(onDismissRequest = { photoSide = null }) {
            Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 22.dp)) {
                Text(if (choosingSide) "Лицевая сторона" else "Оборотная сторона", style = MaterialTheme.typography.headlineSmall)
                ActionRow("Выбрать из галереи", "Добавить готовое изображение") {
                    photoSide = null
                    if (choosingSide) pickFront.launch(requestImages()) else pickBack.launch(requestImages())
                }
                ActionRow("Сфотографировать", "Открыть камеру телефона") {
                    photoSide = null
                    captureSide = choosingSide
                    captureCardId = model.draft?.id
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                        launchCamera()
                    } else {
                        cameraPermission.launch(Manifest.permission.CAMERA)
                    }
                }
            }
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
private fun CardShareSheet(card: WalletCard, signed: Boolean, dismiss: () -> Unit, share: (CardShareFormat) -> Unit) {
    ModalBottomSheet(onDismissRequest = dismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 22.dp, end = 22.dp, bottom = 24.dp)) {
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
            ActionRow("Файл .pkpass", if (signed) "С подписью для Apple Wallet" else "Без подписи · для «Кармана» и совместимых приложений") {
                share(CardShareFormat.PKPASS)
            }
            ActionRow("Файл .pkgpass", "Та же структура пропуска с альтернативным расширением") {
                share(CardShareFormat.PKGPASS)
            }
        }
    }
}
