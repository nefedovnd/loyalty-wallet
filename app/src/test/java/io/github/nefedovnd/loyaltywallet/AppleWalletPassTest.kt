package io.github.nefedovnd.loyaltywallet

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.cms.CMSProcessableByteArray
import org.bouncycastle.cms.CMSSignedData
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.junit.Assert.*
import org.junit.Test
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.util.Date

class AppleWalletPassTest {
    @Test
    fun pkpassStoresAnExactQrPayloadAndLocalFields() {
        val card = WalletCard(name = "Аптека", value = "000123", type = CodeType.QR, note = "Заметка", category = "Аптеки")
        val json = passJson(card)
        assertEquals("PKBarcodeFormatQR", json.getJSONArray("barcodes").getJSONObject(0).getString("format"))
        val restored = passCard(json)
        assertEquals("000123", restored.value)
        assertEquals("Заметка", restored.note)
        assertEquals("Аптеки", restored.category)
    }

    @Test
    fun formatsOutsideAppleWalletAreRetainedForKarman() {
        val card = WalletCard(name = "Проба", value = "000123", type = CodeType.CODE_93)
        val json = passJson(card)
        assertFalse(json.has("barcodes"))
        assertEquals(CodeType.CODE_93, passCard(json).type)
        assertEquals("000123", passCard(json).value)
    }

    @Test
    fun manifestSignatureIsDetachedAndVerifiable() {
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
        val root = keys.generateKeyPair()
        val leaf = keys.generateKeyPair()
        val issuer = X500Name("CN=Test CA")
        val subject = X500Name("CN=Test Pass,OU=ABCDEFGHIJ,UID=pass.test.sample")
        val notBefore = Date(0L)
        val notAfter = Date(2_000_000_000_000L)
        val rootSigner = JcaContentSignerBuilder("SHA256withRSA").build(root.private)
        val converter = JcaX509CertificateConverter()
        val ca = converter.getCertificate(JcaX509v3CertificateBuilder(
            issuer, BigInteger.ONE, notBefore, notAfter, issuer, root.public,
        ).build(rootSigner))
        val cert = converter.getCertificate(JcaX509v3CertificateBuilder(
            issuer, BigInteger.TWO, notBefore, notAfter, subject, leaf.public,
        ).build(JcaContentSignerBuilder("SHA256withRSA").build(root.private)))
        val data = """{"pass.json":"test"}""".toByteArray()
        val signature = signPassManifest(data, cert, ca, leaf.private)
        assertNull(CMSSignedData(signature).signedContent)
        val signed = CMSSignedData(CMSProcessableByteArray(data), signature)
        assertEquals(2, signed.certificates.getMatches(null).size)
        assertTrue(signed.signerInfos.signers.single().verify(JcaSimpleSignerInfoVerifierBuilder().build(cert)))
    }
}
