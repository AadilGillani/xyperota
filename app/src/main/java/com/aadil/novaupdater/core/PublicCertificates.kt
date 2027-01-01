package com.aadil.novaupdater.core

import android.content.pm.PackageInfo
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.DSAPublicKey
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.util.Base64

enum class CertificateRole { CURRENT, HISTORICAL }
data class PublicCertificateEvidence(
    val role: CertificateRole,
    val sha256: String,
    val subject: String,
    val issuer: String,
    val serialHex: String,
    val notBeforeMillis: Long,
    val notAfterMillis: Long,
    val publicKeyAlgorithm: String,
    val publicKeyBits: Int?,
    val signatureAlgorithm: String,
    val pem: String,
)

/** Public signing-certificate evidence only. No private keys or trust-chain verification. */
object PublicCertificates {
    const val MAX_CERTIFICATES = 16
    const val MAX_CERT_BYTES = 64 * 1024

    fun decode(der: ByteArray, role: CertificateRole): PublicCertificateEvidence? {
        if (der.isEmpty() || der.size > MAX_CERT_BYTES) return null
        return runCatching {
            val input = ByteArrayInputStream(der)
            val cert = CertificateFactory.getInstance("X.509").generateCertificate(input) as X509Certificate
            // Accept one complete DER certificate, not arbitrary trailing data or a certificate bundle.
            if (input.available() != 0 || !cert.encoded.contentEquals(der)) return null
            val key = cert.publicKey
            val bits = when (key) {
                is RSAPublicKey -> key.modulus.bitLength()
                is ECPublicKey -> key.params?.curve?.field?.fieldSize
                is DSAPublicKey -> key.params?.p?.bitLength()
                else -> null
            }
            val b64 = Base64.getMimeEncoder(64, byteArrayOf(10)).encodeToString(der)
            val pem = "-----BEGIN CERTIFICATE-----\n$b64\n-----END CERTIFICATE-----\n"
            PublicCertificateEvidence(
                role = role,
                sha256 = MessageDigest.getInstance("SHA-256").digest(der).joinToString("") { "%02x".format(it) },
                subject = cert.subjectX500Principal.name.take(2000),
                issuer = cert.issuerX500Principal.name.take(2000),
                serialHex = cert.serialNumber.toString(16),
                notBeforeMillis = cert.notBefore.time,
                notAfterMillis = cert.notAfter.time,
                publicKeyAlgorithm = key.algorithm,
                publicKeyBits = bits,
                signatureAlgorithm = cert.sigAlgName,
                pem = pem,
            )
        }.getOrNull()
    }

    fun read(pi: PackageInfo?): List<PublicCertificateEvidence> = fromSnapshot(signingSnapshot(pi))

    internal fun fromSnapshot(snapshot: SigningSnapshot): List<PublicCertificateEvidence> =
        decodeReport(snapshot.report) { index, role -> decode(snapshot.encoded[index], role) }

    /** Keep the current signer first. Never offer a partial or inconsistent certificate bundle. */
    internal fun decodeReport(
        report: CertificateReport,
        decodeAt: (Int, CertificateRole) -> PublicCertificateEvidence?,
    ): List<PublicCertificateEvidence> {
        val valid = SignerReference.validated(report) ?: return emptyList()
        val hashes = if (valid.multipleSigners) valid.currentSigners else valid.rotationHistory
        if (hashes.size > MAX_CERTIFICATES) return emptyList()
        val order = if (valid.multipleSigners) hashes.indices.toList()
                    else listOf(hashes.lastIndex) + (0 until hashes.lastIndex)
        val result = ArrayList<PublicCertificateEvidence>(hashes.size)
        for (index in order) {
            val current = valid.multipleSigners || index == hashes.lastIndex
            val role = if (current) CertificateRole.CURRENT else CertificateRole.HISTORICAL
            val entry = decodeAt(index, role) ?: return emptyList()
            if (entry.sha256 != hashes[index] || entry.role != role) return emptyList()
            result.add(entry)
        }
        return result
    }

    /** Export only public X.509 certificates selected by the user; validity is metadata, not trust. */
    fun pemBundle(certs: List<PublicCertificateEvidence>): String =
        certs.distinctBy { it.sha256 }.take(MAX_CERTIFICATES).joinToString("") { it.pem }
}
