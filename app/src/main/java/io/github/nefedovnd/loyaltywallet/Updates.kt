package io.github.nefedovnd.loyaltywallet

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.DigestInputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.EmptyCoroutineContext

internal data class WalletRelease(
    val version: String,
    val versionCode: Long,
    val notes: String,
    val assetId: Long,
    val publicDownload: String?,
    val size: Long,
    val digest: String,
)

internal class Updates(private val context: Context) {
    private val secret = UpdateToken(context)
    private val updateDir = File(context.cacheDir, "updates")
    private val releases = "https://api.github.com/repos/${BuildConfig.RELEASE_REPO}/releases"
    val configured get() = secret.exists

    fun configure(token: String): WalletRelease? {
        require(token.matches(Regex("[A-Za-z0-9_]{20,300}"))) { "Вставьте токен доступа GitHub." }
        val release = latest(token)
        secret.save(token)
        return release
    }

    fun disconnect() = secret.clear()

    suspend fun latest(): WalletRelease? = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { continuation ->
            val request = ReleaseRequest()
            continuation.invokeOnCancellation { request.cancel() }
            if (!continuation.isActive) return@suspendCancellableCoroutine
            continuation.resumeWith(runCatching {
                try {
                    latest(token = null, request = request)
                } catch (error: ReleaseAccessException) {
                    val token = secret.read() ?: throw error
                    latest(token, request)
                }
            })
        }
    }

    private fun latest(token: String?, request: ReleaseRequest? = null): WalletRelease? {
        val release = get("$releases/latest", token, false, request) {
            JSONObject(readLimited(it, 2 * MIB).toString(Charsets.UTF_8))
        }
        val assets = release.getJSONArray("assets")
        val pattern = Regex("loyalty-wallet-(\\d+)\\.apk")
        val (asset, code) = (0 until assets.length()).asSequence().map(assets::getJSONObject).mapNotNull { asset ->
            val version = pattern.matchEntire(asset.optString("name"))?.groupValues?.get(1)?.toLongOrNull()
            if (version == null) null else asset to version
        }.maxByOrNull { it.second } ?: error("В последнем релизе отсутствует APK приложения.")
        if (code <= BuildConfig.VERSION_CODE) return null
        val tag = release.getString("tag_name")
        val digest = asset.optString("digest")
        require(digest.matches(Regex("sha256:[a-f0-9]{64}"))) { "У APK в релизе отсутствует контрольная сумма SHA-256." }
        val publicDownload = if (token == null) {
            "https://github.com/${BuildConfig.RELEASE_REPO}/releases/download/${Uri.encode(tag)}/${asset.getString("name")}"
        } else null
        return WalletRelease(
            tag.removePrefix("v"), code, release.optString("body").take(1500),
            asset.getLong("id"), publicDownload, asset.getLong("size"), digest.removePrefix("sha256:"),
        )
    }

    fun download(release: WalletRelease): File {
        val token = if (release.publicDownload == null) {
            secret.read() ?: error("Подключите доступ к закрытому репозиторию GitHub.")
        } else null
        val url = release.publicDownload ?: "$releases/assets/${release.assetId}"
        require(release.size in 1..(128L * MIB)) { "Некорректный размер APK." }
        updateDir.mkdirs()
        val pending = File.createTempFile("download-", ".apk", context.cacheDir)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val size = get(url, token, true) {
                pending.outputStream().use { output -> copyLimited(DigestInputStream(it, digest), output, release.size) }
            }
            require(size == release.size && digest.digest().hex() == release.digest) { "Не совпала контрольная сумма APK." }
            verifyApk(pending, release)
            val apk = File(updateDir, "loyalty-wallet-${release.versionCode}.apk")
            check(pending.renameTo(apk)) { "Не удалось сохранить обновление." }
            updateDir.listFiles()?.filter { it != apk }?.forEach { it.delete() }
            return apk
        } finally {
            pending.delete()
        }
    }

    fun installIntent(apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun installPermissionIntent() = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null),
    )

    @Suppress("DEPRECATION")
    private fun verifyApk(file: File, release: WalletRelease) {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val installed = pm.getPackageInfo(context.packageName, flags)
        val archive = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: error("Скачанный файл не является APK.")
        require(archive.packageName == installed.packageName &&
            archive.longVersionCode == release.versionCode &&
            archive.longVersionCode > installed.longVersionCode
        ) { "Пакет или версия APK не совпадает с релизом." }
        val existing = installed.signingInfo?.apkContentsSigners?.map { sha256(it.toByteArray()) }?.toSet()
        val incoming = archive.signingInfo?.apkContentsSigners?.map { sha256(it.toByteArray()) }?.toSet()
        require(!existing.isNullOrEmpty() && existing == incoming) { "Подпись APK отличается от установленного приложения." }
    }

    private fun <T> get(
        url: String, token: String?, asset: Boolean, request: ReleaseRequest? = null, read: (InputStream) -> T,
    ): T {
        var uri = URI(url)
        repeat(5) {
            val host = uri.host
            require(uri.scheme == "https" && uri.userInfo == null && uri.port in listOf(-1, 443) &&
                (host == "api.github.com" || asset && host in setOf("github.com", "release-assets.githubusercontent.com",
                    "objects.githubusercontent.com", "github-releases.githubusercontent.com"))
            ) { "GitHub перенаправил на неподдерживаемый адрес." }
            val connection = uri.toURL().openConnection() as HttpURLConnection
            try {
                request?.attach(connection)
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 12_000
                connection.readTimeout = 30_000
                connection.setRequestProperty("User-Agent", "LoyaltyWallet-Android")
                if (host == "api.github.com") {
                    if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
                    connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                }
                connection.setRequestProperty("Accept", if (asset) "application/octet-stream" else "application/vnd.github+json")
                when (val status = connection.responseCode) {
                    200 -> return connection.inputStream.use(read)
                    301, 302, 303, 307, 308 -> uri = uri.resolve(
                        connection.getHeaderField("Location") ?: error("GitHub вернул пустой адрес загрузки."),
                    )
                    401 -> error("GitHub отклонил токен. Проверьте срок его действия.")
                    403, 404, 429 -> {
                        if (status == 429 || connection.getHeaderField("X-RateLimit-Remaining") == "0") {
                            throw ReleaseAccessException("GitHub ограничил число запросов. Повторите проверку позже.")
                        }
                        throw ReleaseAccessException(if (token == null) {
                            "Релиз недоступен. Для закрытого репозитория подключите токен GitHub."
                        } else "GitHub не дал доступ к релизу. Проверьте разрешение Contents: Read-only.")
                    }
                    else -> error("GitHub вернул HTTP $status. Повторите проверку позже.")
                }
            } finally {
                request?.detach(connection)
                connection.disconnect()
            }
        }
        error("GitHub вернул слишком много перенаправлений.")
    }
}

private class ReleaseRequest {
    @Volatile private var cancelled = false
    private val active = AtomicReference<HttpURLConnection?>()

    fun attach(connection: HttpURLConnection) {
        active.set(connection)
        if (cancelled) throw CancellationException()
    }

    fun detach(connection: HttpURLConnection) {
        active.compareAndSet(connection, null)
    }

    fun cancel() {
        cancelled = true
        val connection = active.getAndSet(null) ?: return
        // Disconnect on an IO thread because cancellation can start on the UI thread.
        Dispatchers.IO.dispatch(EmptyCoroutineContext, Runnable { runCatching { connection.disconnect() } })
    }
}

private class ReleaseAccessException(message: String) : IllegalStateException(message)

private class UpdateToken(context: Context) {
    private val preferences = context.getSharedPreferences("private-update-settings", Context.MODE_PRIVATE)
    private val alias = "github-release-token"
    val exists get() = preferences.contains("ciphertext")

    fun save(token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        check(preferences.edit().putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit())
    }

    fun read(): String? {
        val encrypted = preferences.getString("ciphertext", null) ?: return null
        return runCatching {
            val iv = Base64.decode(preferences.getString("iv", ""), Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, iv))
            cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP)).toString(Charsets.UTF_8)
        }.getOrElse { error("Не удалось прочитать токен. Подключите GitHub заново.") }
    }

    fun clear() {
        check(preferences.edit().clear().commit())
    }

    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
            generateKey()
        }
    }
}
