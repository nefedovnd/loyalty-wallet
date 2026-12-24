package io.github.nefedovnd.loyaltywallet

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.YearMonth

internal enum class Screen { HOME, DETAIL, EDIT, TRANSFER, UPDATES, SCAN, APPLE_WALLET, SYNC }
internal enum class Transfer { BACKUP, CSV }
internal enum class ThemeMode(val label: String) {
    LIGHT("Светлая"),
    DARK("Тёмная"),
    SYSTEM("Как в системе");

    fun usesDarkColors(systemIsDark: Boolean) = when (this) {
        LIGHT -> false
        DARK -> true
        SYSTEM -> systemIsDark
    }
}
internal enum class CardSort(val label: String) {
    NEWEST("По дате добавления"),
    NAME("По названию"),
    RECENT("По последнему открытию"),
}
internal data class ImportRequest(val uris: List<Uri>, val screenshots: Boolean)

internal class WalletModel(app: Application) : AndroidViewModel(app) {
    val store = WalletStore(app)
    private val files = CardFiles(app, store)
    val appleWallet = AppleWalletSigning(app)
    private val sharing = CardSharing(app, files, store, appleWallet)
    private val localSync = LocalSync(app, store)
    private val cashbackStore = CashbackStore(app)
    private var cardState by mutableStateOf(CardSyncState())
    private var syncSession: SyncSession? = null
    val updates = Updates(app)
    private val preferences = app.getSharedPreferences(WalletPreferencesFile, Application.MODE_PRIVATE)

    var screen by mutableStateOf(Screen.HOME)
    var cards by mutableStateOf<List<WalletCard>>(emptyList())
        private set
    var selected by mutableStateOf<String?>(null)
        private set
    val current get() = cards.firstOrNull { it.id == selected }
    val categories get() = cards.map(WalletCard::category).filter(String::isNotBlank)
        .distinctBy(String::lowercase).sortedWith(String.CASE_INSENSITIVE_ORDER)
    var sort by mutableStateOf(CardSort.entries.firstOrNull { it.name == preferences.getString("sort", null) } ?: CardSort.NEWEST)
        private set
    var themeMode by mutableStateOf(preferences.readThemeMode())
        private set
    var themePalette by mutableStateOf(preferences.readThemePalette())
        private set
    var cashbackEnabled by mutableStateOf(preferences.getBoolean("cashback_enabled", true))
        private set
    var showCashback by mutableStateOf(false)
        private set
    private var cashbackData by mutableStateOf<CashbackData?>(null)
    val cashbackOffers get() = cashbackData?.offers
    val cashbackCategories get() = cashbackData?.categories.orEmpty()
    val cashbackBanks get() = cashbackData?.banks.orEmpty()
    val cashbackCategoryOrders get() = cashbackData?.categoryOrders.orEmpty()
    val cashbackPromos get() = cashbackData?.promos.orEmpty()
    var cashbackLoadError by mutableStateOf(false)
        private set
    val syncConflicts get() = cardState.conflicts
    var syncPeer by mutableStateOf(localSync.peer())
        private set
    var syncInvitation by mutableStateOf<SyncInvitation?>(null)
        private set
    var syncStatus by mutableStateOf("")
        private set
    var syncRunning by mutableStateOf(false)
        private set
    var lastSync by mutableStateOf(localSync.lastSync)
        private set
    var requestedCard by mutableStateOf<String?>(null)
        private set
    var requestedCode by mutableStateOf<String?>(null)
        private set
    var appleSigningName by mutableStateOf(appleWallet.alias)
        private set
    var draft by mutableStateOf<WalletCard?>(null)
    var returnTo by mutableStateOf(Screen.HOME)
        private set
    var busy by mutableStateOf(false)
        private set
    var loadError by mutableStateOf(false)
        private set
    var notice by mutableStateOf<String?>(null)
    var pendingShare by mutableStateOf<Intent?>(null)
        private set
    var scans by mutableStateOf<List<WalletCard>>(emptyList())
        private set
    var scanFailures by mutableStateOf(0)
        private set
    var requests by mutableStateOf<List<ImportRequest>>(emptyList())
        private set
    var configured by mutableStateOf(updates.configured)
        private set
    var available by mutableStateOf<WalletRelease?>(null)
        private set
    var apk by mutableStateOf<File?>(null)
        private set
    var updateStatus by mutableStateOf("")
        private set
    var updating by mutableStateOf(false)
        private set
    private var lastUpdateCheck: Long? = null
    private var automaticUpdateCheck: Job? = null

    init {
        load()
    }

    fun load() = task(onError = { loadError = true }) {
        showState(io { store.loadState().also(store::prunePhotos) })
        loadError = false
    }

    fun select(card: WalletCard) = task {
        showCard(card)
        val now = System.currentTimeMillis()
        persist(cards.map { if (it.id == card.id) it.copy(lastOpenedAt = now) else it })
    }

    private fun showCard(card: WalletCard) {
        showCashback = false
        selected = card.id
        screen = Screen.DETAIL
    }

    fun sortCards(value: CardSort) {
        sort = value
        preferences.edit().putString("sort", value.name).apply()
    }

    fun setTheme(mode: ThemeMode) {
        themeMode = mode
        preferences.edit().putString("theme_mode", mode.name).apply()
    }

    fun setPalette(palette: ThemePalette) {
        themePalette = palette
        preferences.edit().putString("theme_palette", palette.name).apply()
    }

    fun enableCashback(enabled: Boolean) {
        cashbackEnabled = enabled
        if (!enabled) showCashback = false
        preferences.edit().putBoolean("cashback_enabled", enabled).apply()
    }

    fun selectCashback(selected: Boolean) {
        showCashback = selected && cashbackEnabled
    }

    fun loadCashback() = task(onError = { cashbackLoadError = true }) {
        cashbackData = io(cashbackStore::load)
        cashbackLoadError = false
    }

    fun saveCashback(offer: CashbackOffer, onSaved: () -> Unit) = task {
        val next = checkNotNull(cashbackData).withOffer(offer)
        io { cashbackStore.save(next) }
        cashbackData = next
        onSaved()
    }

    fun deleteCashback(id: String, onSaved: () -> Unit) = task {
        val current = checkNotNull(cashbackData)
        val next = current.copy(offers = current.offers.filterNot { it.id == id })
        io { cashbackStore.save(next) }
        cashbackData = next
        onSaved()
    }

    fun saveCashbackPromo(promo: CashbackPromo, onSaved: () -> Unit) = task {
        val next = checkNotNull(cashbackData).withPromo(promo)
        io { cashbackStore.save(next) }
        cashbackData = next
        onSaved()
    }

    fun deleteCashbackPromo(id: String, onSaved: () -> Unit) = task {
        val current = checkNotNull(cashbackData)
        val next = current.copy(promos = current.promos.filterNot { it.id == id })
        io { cashbackStore.save(next) }
        cashbackData = next
        onSaved()
    }

    fun importCashback(batch: CashbackImport, selected: Set<String>, onSaved: () -> Unit) = task {
        val current = checkNotNull(cashbackData)
        val offers = batch.offers.filter { it.id in selected }
        val promos = batch.promos.filter { it.id in selected }
        val imported = io {
            var next = current
            for (offer in offers) next = next.withOffer(offer, skipDuplicate = true)
            for (promo in promos) next = next.withPromo(promo, skipDuplicate = true)
            if (next != current) cashbackStore.save(next)
            next
        }
        cashbackData = imported
        val addedOffers = imported.offers.size - current.offers.size
        val addedPromos = imported.promos.size - current.promos.size
        val duplicates = offers.size + promos.size - addedOffers - addedPromos
        notice = "Добавлено: кешбэк — $addedOffers, промокоды и скидки — $addedPromos." +
            if (duplicates > 0) " Повторы: $duplicates." else ""
        onSaved()
    }

    fun saveCashbackCategoryOrder(month: YearMonth, order: List<String>?, onSaved: () -> Unit) = task {
        val next = checkNotNull(cashbackData).withCategoryOrder(month, order)
        io { cashbackStore.save(next) }
        cashbackData = next
        onSaved()
    }

    fun showSyncQr() = runSync("Подготовка QR-кода…") { session, state ->
        check(syncPeer == null)
        val invite = localSync.invite()
        require(invite.addresses.isNotEmpty()) { "Подключитесь к Wi-Fi или включите точку доступа." }
        localSync.host(session, invite, pairing = true, state, ready = {
            viewModelScope.launch {
                if (syncSession == session && !session.closed) {
                    syncInvitation = invite
                    syncStatus = "Отсканируйте этот QR-код на втором телефоне."
                }
            }
        }, save = ::writeState)
        "Телефон привязан. Теперь можно синхронизировать карты."
    }

    fun pairSync(code: String) = pairSync { code }

    fun pairSyncImage(uri: Uri) = pairSync {
        store.recognize(uri)?.takeIf { it.type == CodeType.QR }?.value
            ?: error("QR-код не распознан. Выберите более чёткое изображение.")
    }

    private fun pairSync(readCode: () -> String) = runSync("Подключение к первому телефону…") { session, state ->
        check(syncPeer == null)
        localSync.connect(session, SyncInvitation.read(readCode()), pairing = true, state, save = ::writeState)
        "Телефон привязан. Теперь можно синхронизировать карты."
    }

    fun synchronizeCards() = runSync("Подключение к привязанному телефону…") { session, state ->
        val peer = checkNotNull(localSync.peer())
        if (peer.host) {
            localSync.host(session, peer.invitation, pairing = false, state, ready = {
                viewModelScope.launch {
                    if (syncSession == session && !session.closed) {
                        syncStatus = "Ожидаем второй телефон. Нажмите на нём «Синхронизировать»."
                    }
                }
            }, save = ::writeState)
        } else {
            localSync.connect(session, peer.invitation, pairing = false, state, save = ::writeState)
        }
        localSync.complete()
        "Синхронизация завершена."
    }

    fun stopSync() {
        syncSession?.close()
    }

    fun forgetSyncPeer() = task {
        io(localSync::forget)
        syncPeer = null
        syncStatus = "Привязка удалена с этого телефона."
        lastSync = 0L
    }

    fun resolveSyncConflict(id: String, choice: CardRevision) = task {
        val next = cardState.resolve(id, choice, store.syncActor)
        io { writeState(next) }
        showState(next)
        syncStatus = "Версия сохранена. Синхронизируйте телефоны, чтобы передать выбор."
    }

    private fun runSync(status: String, action: (SyncSession, CardSyncState) -> String) {
        if (busy || loadError) return
        val session = SyncSession()
        val snapshot = cardState
        syncSession = session
        syncRunning = true
        syncStatus = status
        task {
            try {
                syncStatus = io { action(session, snapshot) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                syncStatus = when {
                    session.closed -> "Синхронизация остановлена."
                    error is java.io.IOException -> "Связь прервалась. Проверьте сеть и повторите синхронизацию на обоих телефонах."
                    else -> error.message?.take(200).orEmpty().ifBlank { "Не удалось завершить синхронизацию." }
                }
            } finally {
                session.close()
                syncSession = null
                syncInvitation = null
                syncRunning = false
                syncPeer = localSync.peer()
                lastSync = localSync.lastSync
                showState(io(store::loadState))
            }
        }
    }

    fun requestCard(id: String) {
        requestedCard = id
    }

    fun openRequestedCard() {
        if (busy) return
        val id = requestedCard ?: return
        requestedCard = null
        val card = cards.firstOrNull { it.id == id }
        if (card == null) {
            notice = "Эта карта отсутствует в кошельке."
            return
        }
        requestedCode = id
        select(card)
    }

    fun consumeCodeRequest() {
        requestedCode = null
    }

    fun edit(card: WalletCard?, from: Screen = screen) {
        draft = card ?: WalletCard()
        returnTo = from
        screen = Screen.EDIT
    }

    fun closeEditor() {
        draft = null
        screen = returnTo
    }

    fun changeDraft(change: (WalletCard) -> WalletCard) {
        draft = draft?.let(change)
    }

    fun saveDraft() = task {
        val pending = draft ?: return@task
        require(pending.name.isNotBlank()) { "Введите название карты." }
        if (pending.value.isNotEmpty() && pending.type.format != null) {
            require(io { runCatching { pending.type.encode(pending.value, pending.charset) }.isSuccess }) {
                "Код не подходит для формата «${pending.type.label}». Проверьте номер или измените формат."
            }
        }
        val existing = cards.any { it.id == pending.id }
        val card = pending.copy(
            name = pending.name.trim(),
            category = categories.firstOrNull { it.equals(pending.category.trim(), ignoreCase = true) }
                ?: pending.category.trim(),
            createdAt = if (existing) pending.createdAt else System.currentTimeMillis(),
        )
        persist(if (existing) cards.map { if (it.id == card.id) card else it } else listOf(card) + cards)
        draft = null
        if (returnTo == Screen.SCAN) {
            scans = scans.filterNot { it.id == card.id }
            if (scans.isNotEmpty()) {
                screen = Screen.SCAN
                notice = "Карта сохранена"
                return@task
            }
        }
        showCard(card)
    }

    fun delete(card: WalletCard) = task {
        persist(cards.filterNot { it.id == card.id })
        selected = null
        screen = Screen.HOME
        notice = "Карта удалена"
    }

    fun favorite(card: WalletCard) = task {
        persist(cards.map { if (it.id == card.id) it.copy(favorite = !it.favorite) else it })
    }

    fun pin(card: WalletCard) = task {
        persist(cards.map { if (it.id == card.id) it.copy(pinned = !it.pinned) else it })
        notice = if (card.pinned) "Карта откреплена" else "Карта закреплена"
    }

    fun setScannedCode(code: ScannedCode, cardId: String?) {
        if (draft?.id != cardId || draft == null) return
        changeDraft { it.copy(value = code.value, type = code.type, caption = "", charset = "UTF-8") }
        notice = "Код добавлен"
    }

    fun scanImage(uri: Uri, cardId: String?) = task {
        val code = io { store.recognize(uri) } ?: error("Код не распознан. Выберите более чёткое изображение.")
        setScannedCode(code, cardId)
    }

    fun photo(uri: Uri, front: Boolean, recognize: Boolean = !front, temporaryCapture: File? = null) = task {
        val id = draft?.id ?: return@task
        val (file, code) = io {
            try { store.photo(uri, recognize) } finally { temporaryCapture?.delete() }
        }
        if (draft?.id != id) return@task
        changeDraft { card ->
            if (front) card.copy(front = file, frontFrame = if (file == card.front) card.frontFrame else PhotoFrame())
            else {
                val updated = card.copy(back = file, backFrame = if (file == card.back) card.backFrame else PhotoFrame())
                if (code != null && card.value.isBlank()) updated.copy(value = code.value, type = code.type) else updated
            }
        }
        if (!front && code != null) notice = "Код распознан на изображении"
    }

    fun receive(request: ImportRequest) {
        if (request.uris.isNotEmpty()) requests = requests + request
    }

    fun takeRequest() {
        if (busy || loadError) return
        val request = requests.firstOrNull() ?: return
        requests = requests.drop(1)
        if (request.screenshots) readScreenshots(request.uris)
        else importFiles(request.uris)
    }

    fun importFiles(uris: List<Uri>) = task {
        val imported = io { uris.map(files::read) }
        val ids = cards.mapTo(mutableSetOf(), WalletCard::id)
        val existing = cards.mapNotNullTo(mutableSetOf(), ::dedupKey)
        val added = imported.flatMap { batch ->
            batch.cards.filter { card ->
                if (!ids.add(card.id)) false
                else {
                    val key = dedupKey(card)
                    if (key == null) true else existing.add(key) || batch.backup
                }
            }
        }
        if (added.isNotEmpty()) {
            val now = System.currentTimeMillis()
            persist(added.map { if (it.createdAt == 0L) it.copy(createdAt = now) else it } + cards)
        }
        showCashback = false
        screen = Screen.HOME
        val skipped = imported.sumOf { it.cards.size } - added.size
        notice = if (skipped > 0) "Добавлено: ${added.size}. Повторы: $skipped." else "Добавлено карт: ${added.size}"
    }

    fun readScreenshots(uris: List<Uri>) = task {
        require(uris.size <= 50) { "Выберите до 50 изображений за один раз." }
        val imported = io {
            uris.mapNotNull { uri ->
                runCatching {
                    val (photo, code) = store.photo(uri, true)
                    WalletCard(back = photo, value = code?.value.orEmpty(), type = code?.type ?: CodeType.CODE_128)
                }.getOrNull()
            }
        }
        require(imported.isNotEmpty()) { "Не удалось открыть выбранные изображения." }
        scans = imported
        scanFailures = uris.size - imported.size
        screen = Screen.SCAN
    }

    fun endScan() {
        scans = emptyList()
        screen = Screen.TRANSFER
    }

    fun export(uri: Uri, type: Transfer) = task {
        val snapshot = cards
        io {
            when (type) {
                Transfer.BACKUP -> files.backup(uri, snapshot)
                Transfer.CSV -> files.csv(uri, snapshot)
            }
        }
        notice = "Файл сохранён"
    }

    fun share(card: WalletCard, format: CardShareFormat) = task {
        pendingShare = io { sharing.prepare(card, format) }
    }

    fun finishSharing() {
        pendingShare = null
    }

    fun setAppleSigning(alias: String?) = task {
        io { appleWallet.select(alias) }
        appleSigningName = appleWallet.alias
        notice = if (alias == null) "Сертификат отключён" else "Подпись Apple Wallet подключена"
    }

    fun configureUpdates(token: String, onConnected: () -> Unit) = updateTask {
        val found = io { updates.configure(token.trim()) }
        configured = true
        lastUpdateCheck = null
        setRelease(found)
        updateStatus = "Доступ к закрытому репозиторию подключён"
        onConnected()
    }

    fun disconnectUpdates() = updateTask {
        io { updates.disconnect() }
        configured = false
        lastUpdateCheck = null
        if (available?.publicDownload == null) setRelease(null)
        refreshRelease(automatic = false)
    }

    fun checkUpdates(automatic: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (automatic && lastUpdateCheck?.let { now - it < 5 * 60_000L } == true) return
        updateTask(quiet = automatic) { refreshRelease(automatic) }
    }

    fun stopAutomaticUpdateCheck() {
        automaticUpdateCheck?.cancel()
        automaticUpdateCheck = null
    }

    private suspend fun refreshRelease(automatic: Boolean) {
        lastUpdateCheck = SystemClock.elapsedRealtime()
        setRelease(updates.latest())
        updateStatus = when {
            apk != null -> "Обновление готово к установке"
            available == null && !automatic -> "Установлена последняя версия"
            else -> ""
        }
    }

    private fun setRelease(found: WalletRelease?) {
        if (available?.versionCode != found?.versionCode || available?.digest != found?.digest) apk = null
        available = found
    }

    fun downloadUpdate(release: WalletRelease) = updateTask {
        apk = io { updates.download(release) }
        updateStatus = "Обновление готово к установке"
    }

    private fun updateTask(quiet: Boolean = false, block: suspend () -> Unit) {
        if (updating) return
        updating = true
        if (!quiet) updateStatus = ""
        val job = viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (!quiet) {
                    updateStatus = when (error) {
                        is java.io.IOException -> "Не удалось связаться с GitHub или сохранить APK. Повторите попытку."
                        is org.json.JSONException -> "GitHub вернул некорректные данные о релизе."
                        else -> error.message?.take(220) ?: "Не удалось выполнить обновление."
                    }
                }
            } finally {
                updating = false
            }
        }
        if (quiet) automaticUpdateCheck = job
    }

    private fun dedupKey(card: WalletCard): Triple<String, String, CodeType>? =
        card.value.takeIf(String::isNotBlank)?.let { Triple(card.name.trim().lowercase(), it, card.type) }

    private suspend fun persist(next: List<WalletCard>) {
        check(!loadError) { "Повторите чтение карт перед сохранением." }
        val updated = cardState.edit(next, store.syncActor)
        io { writeState(updated) }
        showState(updated)
    }

    private fun writeState(state: CardSyncState) {
        store.save(state)
        runCatching { CardWidget.updateAll(getApplication(), state.cards) }
    }

    private fun showState(state: CardSyncState) {
        cardState = state
        cards = state.cards
    }

    private fun task(onError: () -> Unit = {}, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                onError()
                notice = when (error) {
                    is java.net.UnknownHostException, is java.net.SocketTimeoutException ->
                        "Не удалось связаться с GitHub. Проверьте подключение."
                    is SecurityException -> "Доступ к файлу запрещён. Выберите его заново."
                    is android.graphics.ImageDecoder.DecodeException -> "Не удалось прочитать изображение."
                    is java.io.IOException -> "Не удалось завершить чтение или запись."
                    is org.json.JSONException -> "Файл содержит некорректный JSON."
                    else -> error.message?.take(220) ?: "Не удалось завершить операцию."
                }
            } finally {
                busy = false
            }
        }
    }

    private suspend fun <T> io(action: () -> T): T = withContext(Dispatchers.IO) { action() }
}
