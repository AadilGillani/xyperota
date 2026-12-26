package com.aadil.novaupdater.tools

import android.content.Context
import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Security
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date

/**
 * Wireless ADB mode (GitHub edition): Turbo Enhancer pairs with the phone's own Wireless debugging,
 * like a computer would, and runs the same allow-listed commands as the Shizuku mode.
 * Uses libadb-android (Apache-2.0 option of its dual licence).
 */
class AdbBridge private constructor(dir: File) : AbsAdbConnectionManager() {

    private val key: PrivateKey
    private val cert: Certificate

    init {
        setApi(Build.VERSION.SDK_INT)
        val keyFile = File(dir, "adb_key.pk8")
        val certFile = File(dir, "adb_cert.der")
        if (keyFile.exists() && certFile.exists()) {
            key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
            cert = CertificateFactory.getInstance("X.509").generateCertificate(certFile.inputStream())
        } else {
            val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val name = X500Name("CN=Turbo Enhancer")
            val now = System.currentTimeMillis()
            val builder = JcaX509v3CertificateBuilder(
                name, BigInteger.valueOf(now), Date(now - 86_400_000L), Date(now + 20L * 365 * 86_400_000L), name, kp.public,
            )
            val signer = JcaContentSignerBuilder("SHA256withRSA").build(kp.private)
            val x509 = JcaX509CertificateConverter().getCertificate(builder.build(signer))
            dir.mkdirs()
            keyFile.writeBytes(kp.private.encoded)
            certFile.writeBytes(x509.encoded)
            key = kp.private
            cert = x509
        }
    }

    override fun getPrivateKey(): PrivateKey = key
    override fun getCertificate(): Certificate = cert
    override fun getDeviceName(): String = "TurboEnhancer"

    companion object {
        @Volatile private var instance: AdbBridge? = null
        private var conscryptAdded = false

        fun get(context: Context): AdbBridge {
            if (!conscryptAdded) {
                runCatching { Security.insertProviderAt(org.conscrypt.Conscrypt.newProvider(), 1) }
                conscryptAdded = true
            }
            return instance ?: synchronized(this) {
                instance ?: AdbBridge(File(context.filesDir, "adb")).also { instance = it }
            }
        }
    }
}
