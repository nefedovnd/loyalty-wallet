package io.github.nefedovnd.loyaltywallet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.security.KeyChain
import androidx.core.content.ContextCompat
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x500.style.BCStyle
import org.bouncycastle.asn1.x500.style.IETFUtils
import org.bouncycastle.cert.jcajce.JcaCertStore
import org.bouncycastle.cms.CMSProcessableByteArray
import org.bouncycastle.cms.CMSSignedDataGenerator
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.ContentSigner
import org.bouncycastle.operator.DefaultSignatureAlgorithmIdentifierFinder
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal class AppleWalletSigning(private val context: Context) {
    private val preferences = context.getSharedPreferences("apple-wallet-signing", Context.MODE_PRIVATE)
    val alias get() = preferences.getString("alias", null)

    fun select(value: String?) {
        if (value != null) identity(value)
        check(preferences.edit().putString("alias", value).commit())
    }

    fun current(): PassIdentity? = alias?.let(::identity)

    private fun identity(value: String): PassIdentity {
        val certificate = KeyChain.getCertificateChain(context, value)?.firstOrNull()
            ?: error("Выберите сертификат Apple Wallet заново.")
        val key = KeyChain.getPrivateKey(context, value) ?: error("Android не предоставил доступ к ключу сертификата.")
        val issuer = context.resources.openRawResource(R.raw.apple_wwdr_g4).use {
            CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
        }
        require(runCatching {
            certificate.checkValidity()
            issuer.checkValidity()
            certificate.issuerX500Principal == issuer.subjectX500Principal && run {
                certificate.verify(issuer.publicKey)
                true
            }
        }.getOrDefault(false)) { "Нужен действующий сертификат Apple Pass Type ID." }
        val subject = X500Name.getInstance(certificate.subjectX500Principal.encoded)
        val type = subject.getRDNs(BCStyle.UID).firstOrNull()?.first?.value?.let(IETFUtils::valueToString)
        val team = subject.getRDNs(BCStyle.OU).firstOrNull()?.first?.value?.let(IETFUtils::valueToString)
        require(type != null && type.matches(Regex("pass\\.[A-Za-z0-9._-]+")) && team != null && team.matches(Regex("[A-Z0-9]{10}"))) {
            "В сертификате отсутствует Pass Type ID или Team ID."
        }
        return PassIdentity(type, team, certificate, issuer, key)
    }
}

internal data class PassIdentity(
    val type: String,
    val team: String,
    val certificate: X509Certificate,
    val issuer: X509Certificate,
    val key: PrivateKey,
) {
    fun sign(manifest: ByteArray): ByteArray = signPassManifest(manifest, certificate, issuer, key)
}

internal fun signPassManifest(
    manifest: ByteArray, certificate: X509Certificate, issuer: X509Certificate, key: PrivateKey,
): ByteArray {
    val algorithm = "SHA256withRSA"
    val provider = BouncyCastleProvider()
    val signer = object : ContentSigner {
        private val signedAttributes = ByteArrayOutputStream()
        override fun getAlgorithmIdentifier() = DefaultSignatureAlgorithmIdentifierFinder().find(algorithm)
        override fun getOutputStream(): OutputStream = signedAttributes
        override fun getSignature(): ByteArray = Signature.getInstance(algorithm).run {
            initSign(key)
            update(signedAttributes.toByteArray())
            sign()
        }
    }
    return CMSSignedDataGenerator().run {
        val digests = JcaDigestCalculatorProviderBuilder().setProvider(provider).build()
        addSignerInfoGenerator(JcaSignerInfoGeneratorBuilder(digests).build(signer, certificate))
        addCertificates(JcaCertStore(listOf(certificate, issuer)))
        generate(CMSProcessableByteArray(manifest), false).encoded
    }
}

internal class AppleWalletPass(private val context: Context, private val store: WalletStore) {
    fun write(card: WalletCard, output: OutputStream, identity: PassIdentity?) {
        val assets = linkedMapOf("pass.json" to passJson(card, identity?.type, identity?.team).toString().toByteArray(),
            "icon.png" to icon(29), "icon@2x.png" to icon(58), "icon@3x.png" to icon(87))
        card.front?.let { front ->
            val bitmap = store.bitmap(front, 1500) ?: error("Не удалось открыть изображение карты.")
            try {
                assets["strip.png"] = strip(bitmap, card.frontFrame, 1)
                assets["strip@2x.png"] = strip(bitmap, card.frontFrame, 2)
                assets["strip@3x.png"] = strip(bitmap, card.frontFrame, 3)
            } finally {
                bitmap.recycle()
            }
        }
        val digest = MessageDigest.getInstance("SHA-1")
        val manifest = JSONObject(assets.mapValues { (_, data) -> digest.digest(data).hex() }).toString().toByteArray()
        val signature = identity?.sign(manifest)
        ZipOutputStream(output.buffered()).use { zip ->
            assets.forEach { (name, data) -> zip.passEntry(name, data) }
            zip.passEntry("manifest.json", manifest)
            signature?.let { zip.passEntry("signature", it) }
        }
    }

    private fun ZipOutputStream.passEntry(name: String, data: ByteArray) {
        putNextEntry(ZipEntry(name))
        write(data)
        closeEntry()
    }

    private fun icon(size: Int): ByteArray = png(size, size) { canvas ->
        ContextCompat.getDrawable(context, R.drawable.ic_wallet)?.apply { setBounds(0, 0, size, size); draw(canvas) }
    }

    private fun strip(source: Bitmap, frame: PhotoFrame, scale: Int): ByteArray = png(375 * scale, 123 * scale) { canvas ->
        val placement = PhotoGeometry(source.width, source.height, canvas.width.toFloat(), canvas.height.toFloat()).place(frame)
        canvas.drawColor(Color.rgb(59, 41, 90))
        canvas.drawBitmap(source, null, RectF(placement.left, placement.top,
            placement.left + placement.width, placement.top + placement.height), Paint(Paint.FILTER_BITMAP_FLAG))
    }

    private fun png(width: Int, height: Int, draw: (Canvas) -> Unit): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            draw(Canvas(bitmap))
            return ByteArrayOutputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                it.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }
}

internal fun passJson(card: WalletCard, type: String? = null, team: String? = null): JSONObject {
    fun field(key: String, label: String, value: String) = JSONObject()
        .put("key", key).put("label", label).put("value", value)

    val details = JSONArray()
    if (card.category.isNotBlank()) details.put(field("category", "Категория", card.category))
    if (card.note.isNotBlank()) details.put(field("note", "Примечание", card.note))
    val storeCard = JSONObject().put("backFields", details)
    val data = JSONObject()
        .put("formatVersion", 1)
        .put("passTypeIdentifier", type ?: "pass.io.github.nefedovnd.loyaltywallet")
        .put("teamIdentifier", team ?: "0000000000")
        .put("serialNumber", card.id)
        .put("organizationName", card.name)
        .put("description", card.name)
        .put("logoText", card.name)
        .put("foregroundColor", "rgb(255,255,255)")
        .put("backgroundColor", "rgb(59,41,90)")
        .put("labelColor", "rgb(233,219,251)")
        .put("storeCard", storeCard)
        .put("userInfo", JSONObject().put("karman", JSONObject().put("schema", 1)
            .put("category", card.category).put("note", card.note).put("value", card.value)
            .put("type", card.type.name).put("charset", card.charset).put("caption", card.caption)))
    val format = when (card.type) {
        CodeType.QR -> "QR"
        CodeType.CODE_128 -> "Code128"
        CodeType.PDF_417 -> "PDF417"
        CodeType.AZTEC -> "Aztec"
        CodeType.EAN_13 -> "EAN13"
        CodeType.CODE_39 -> "Code39"
        CodeType.CODABAR -> "Codabar"
        CodeType.ITF -> "I2of5"
        else -> null
    }
    if (format != null && card.value.isNotEmpty()) {
        val barcode = JSONObject().put("format", "PKBarcodeFormat$format").put("message", card.value)
            .put("messageEncoding", card.charset)
        if (card.caption.isNotBlank()) barcode.put("altText", card.caption)
        data.put("barcodes", JSONArray().put(barcode))
    } else if (card.value.isNotEmpty()) {
        storeCard.put("secondaryFields", JSONArray().put(field("number", "Номер карты", card.value)))
    }
    return data
}
