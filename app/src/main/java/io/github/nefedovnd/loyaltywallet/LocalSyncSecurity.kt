package io.github.nefedovnd.loyaltywallet

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.UUID
import javax.net.ssl.SSLContext
import javax.net.ssl.X509KeyManager
import javax.net.ssl.X509TrustManager

internal data class SyncInvitation(val service: String, val pin: String, val secret: String, val addresses: List<String>) {
    fun qrText() = listOf("karman-sync", "1", service, pin, secret, addresses.joinToString(",")).joinToString(":")

    companion object {
        fun read(text: String): SyncInvitation {
            val parts = text.take(513).split(':')
            require(text.length <= 512 && parts.size == 6 && parts[0] == "karman-sync" && parts[1] == "1" &&
                Regex("karman-[0-9a-f]{32}").matches(parts[2]) && Regex("[0-9a-f]{64}").matches(parts[3]) &&
                Regex("[A-Za-z0-9_-]{43}").matches(parts[4])) { "Этот QR-код не подходит для привязки «Кармана»." }
            val addresses = parts[5].split(',').filter(String::isNotEmpty)
            require(addresses.size <= 12 && addresses.all(::isLocalSyncAddress)) { "QR-код содержит неверный адрес устройства." }
            return SyncInvitation(parts[2], parts[3], parts[4], addresses)
        }

        fun fresh(pin: String, addresses: List<String>): SyncInvitation = SyncInvitation(
            "karman-${UUID.randomUUID().toString().replace("-", "")}", pin,
            newSyncSecret(), addresses,
        )
    }
}

internal fun newSyncSecret(): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))

internal class SyncIdentity {
    private val alias = "karman-local-sync-tls"
    private val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private val entry: KeyStore.PrivateKeyEntry = (store.getEntry(alias, null) as? KeyStore.PrivateKeyEntry) ?: run {
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        generator.initialize(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            // Conscrypt signs a digest it has already computed during the TLS handshake.
            .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256).build())
        generator.generateKeyPair()
        store.getEntry(alias, null) as KeyStore.PrivateKeyEntry
    }
    private val certificate = entry.certificate as X509Certificate
    val pin = sha256(certificate.encoded)

    fun server(): SSLContext = SSLContext.getInstance("TLS").apply {
        init(arrayOf(object : X509KeyManager {
            override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = null
            override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = null
            override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?) =
                if (keyType == "EC") arrayOf(alias) else null
            override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?) =
                if (keyType == "EC") alias else null
            override fun getCertificateChain(alias: String?) = if (alias == this@SyncIdentity.alias) arrayOf(certificate) else null
            override fun getPrivateKey(alias: String?): PrivateKey? =
                if (alias == this@SyncIdentity.alias) entry.privateKey else null
        }), null, null)
    }
}

internal fun syncClient(pin: String): SSLContext = SSLContext.getInstance("TLS").apply {
    init(null, arrayOf(object : X509TrustManager {
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            throw CertificateException("Unexpected TLS client certificate")
        }
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            if (chain?.firstOrNull()?.let { sha256(it.encoded) } != pin) {
                throw CertificateException("Unexpected Karman device certificate")
            }
        }
    }), null)
}

internal fun syncSecretMatches(expected: String, actual: String): Boolean =
    MessageDigest.isEqual(expected.toByteArray(Charsets.US_ASCII), actual.toByteArray(Charsets.US_ASCII))

internal fun isLocalSyncAddress(value: String): Boolean {
    val parts = value.split('.').map { it.toIntOrNull()?.takeIf { n -> n in 0..255 && it == n.toString() } }
    if (parts.size != 4 || parts.any { it == null }) return false
    val second = parts[1] ?: return false
    return parts[0] == 10 || parts[0] == 172 && second in 16..31 ||
        parts[0] == 192 && parts[1] == 168 || parts[0] == 169 && parts[1] == 254
}
