package com.aadil.novaupdater

import com.aadil.novaupdater.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Base64
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class InspectorPhase2Test {
    // Generated public self-signed test fixture; no private key is saved or needed.
    private val pem = """
-----BEGIN CERTIFICATE-----
MIIDVzCCAj+gAwIBAgIUTeP8MwMRUr8IB2yleRdzc1gtBpgwDQYJKoZIhvcNAQEL
BQAwOzEbMBkGA1UEAwwSWHlwZXJPVEEgVW5pdCBUZXN0MRwwGgYDVQQKDBNQdWJs
aWMgVGVzdCBGaXh0dXJlMB4XDTI2MTIzMDIyNTIyOVoXDTI2MTIzMTIyNTIyOVow
OzEbMBkGA1UEAwwSWHlwZXJPVEEgVW5pdCBUZXN0MRwwGgYDVQQKDBNQdWJsaWMg
VGVzdCBGaXh0dXJlMIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA1++1
rrUqQThg3b68aWr6ZwAmq8LxQyVj/dfvgUknUlo0pFwDAn68yL3hBxbGDfH0GaQV
xHGZybLL6KdxFigGu4kUda8ByTJX/fX/S4ArdkRMlSmjTi/N/5eiV2znX4RPEe1y
EXbcPjzC0B9ut7p/O2Hik2AbEAJtQ23l7KOxI0+w5bpqm2nXTaU/LrGLEJ5DEqrI
c/xJ+1cSeWwAffpR/JMeKs+W87JZdY2J1o7xa1JLobckSRPhKvPXeUe3fP8J8ltY
IhMDynoI4zoDLhLwx057THrRDmUwQlHm/AGgBRYVP0ZpFxtlgxzCGHgmMX43pmgg
euKFTpwy9TH8n6SD9QIDAQABo1MwUTAdBgNVHQ4EFgQUViqMvmugswqwsLpwhyVT
TyVxuscwHwYDVR0jBBgwFoAUViqMvmugswqwsLpwhyVTTyVxuscwDwYDVR0TAQH/
BAUwAwEB/zANBgkqhkiG9w0BAQsFAAOCAQEAqH+QPg+KNVDPdeLz3fIUz2fTn1eR
DQy8+P6qI4T77DfLgcJIq+0K6LJVq57OQxlmfXH6q30zs8RlkSRRTOy9giRs0+3p
Vzd3M9mYhrg/G/VNnVIVMAQxGSZh5I7ITpmRphDdI/IIUN75NcMfR2rgBeZd1s+w
GiIXZn31M14m8pleYFiU3HQK+KmiUQHESCHP2LP4027w81dNj+kXbnImA1JPqjFq
ujRI+C4LpUKtuyrgKQl2M6CtlRIK3KJ2MoP5wGoEMX886eICLhUoW+UnBK3UVvFc
DaL+2zRrIuu+dB//WmxlS9HZDMj4uFFlG1O9zYekvMpHWNyzQ6I4bDErnQ==
-----END CERTIFICATE-----
    """.trimIndent()
    private fun der(): ByteArray = Base64.getMimeDecoder().decode(
        pem.lineSequence().filterNot { it.startsWith("-----") }.joinToString(""))

    @Test fun decodesPublicCertificateOnlyWithExactFingerprint() {
        val bytes = der()
        val result = PublicCertificates.decode(bytes, CertificateRole.CURRENT)!!
        assertEquals(CertificateRole.CURRENT, result.role)
        assertTrue(result.subject.contains("XyperOTA Unit Test"))
        assertEquals(result.subject, result.issuer)
        assertEquals("RSA", result.publicKeyAlgorithm)
        assertEquals(2048, result.publicKeyBits)
        assertTrue(result.notAfterMillis > result.notBeforeMillis)
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        assertEquals(sha, result.sha256)
        assertArrayEquals(bytes, Base64.getMimeDecoder().decode(result.pem.lineSequence()
            .filterNot { it.startsWith("-----") }.joinToString("")))
        assertFalse(result.pem.contains("PRIVATE KEY"))
    }

    @Test fun certificateBoundsInvalidAndTrailingBytesRejected() {
        assertNull(PublicCertificates.decode(byteArrayOf(1, 2, 3), CertificateRole.CURRENT))
        assertNull(PublicCertificates.decode(ByteArray(PublicCertificates.MAX_CERT_BYTES + 1), CertificateRole.HISTORICAL))
        assertNull(PublicCertificates.decode(der() + byteArrayOf(0), CertificateRole.CURRENT))
        val current = PublicCertificates.decode(der(), CertificateRole.CURRENT)!!
        assertEquals(current.pem, PublicCertificates.pemBundle(listOf(current, current.copy(role = CertificateRole.HISTORICAL))))
    }

    @Test fun splitRevisionAlignmentAndUnknownState() {
        assertEquals(listOf(ManifestSplitRevision("base.config.en", 3), ManifestSplitRevision("base.config.arm64", 0)),
            ManifestInspector.splitRevisionEvidence(listOf("base.config.en", "base.config.arm64"), listOf(3, 0)))
        assertEquals(listOf(ManifestSplitRevision("en", null), ManifestSplitRevision("arm", null)),
            ManifestInspector.splitRevisionEvidence(listOf("en", "arm"), listOf(99)))
        assertEquals(DeviceFeatureSupport.UNKNOWN, ManifestInspector.supportResult(null))
        assertEquals(DeviceFeatureSupport.NOT_REPORTED, ManifestInspector.supportResult(false))
        assertEquals(DeviceFeatureSupport.REPORTED, ManifestInspector.supportResult(true))
        assertEquals("Unspecified", ManifestInspector.packageSourceLabel(-1))
    }

    @Test fun filterDeclaredPermissionAndSplit() {
        val one = ManifestComponent("app.Open", ManifestComponentKind.ACTIVITY, true, true, null, null)
        val two = ManifestComponent("app.Protected", ManifestComponentKind.PROVIDER, true, true, null, null,
            readPermission = "app.Read", directBootAware = true, splitName = "feature.payments")
        assertEquals(listOf(two), ManifestInspector.filter(listOf(one, two), null, true, "", requiresPermissionOnly = true))
        assertEquals(listOf(two), ManifestInspector.filter(listOf(one, two), null, false, "payments"))
    }

    @Test fun sizeCompositionDoesNotGuessUnknownOrOverflowingTotals() {
        val inventory = ApkArchiveInventory(listOf(
            ApkArchiveEntry("assets/a", 12, 7, false),
            ApkArchiveEntry("assets/b", 8, 4, false),
            ApkArchiveEntry("lib/a.so", Long.MAX_VALUE, null, false),
            ApkArchiveEntry("lib/b.so", 1, 3, false),
            ApkArchiveEntry("res/a.xml", null, 4, false),
            ApkArchiveEntry("assets/", 0, 0, true),
        ), false)
        assertEquals(ApkCategorySize(2, 20, 11), inventory.categorySizes()["Assets"])
        assertEquals(ApkCategorySize(2, null, null), inventory.categorySizes()["Native libraries"])
        assertEquals(ApkCategorySize(1, null, 4), inventory.categorySizes()["Resources"])
    }

    private fun apk(entries: List<Pair<String, ByteArray>>, block: (File) -> Unit) {
        val f = File.createTempFile("entry-evidence", ".apk")
        try {
            ZipOutputStream(f.outputStream()).use { out ->
                entries.forEach { (name, bytes) ->
                    out.putNextEntry(ZipEntry(name)); out.write(bytes); out.closeEntry()
                }
            }
            block(f)
        } finally { f.delete() }
    }

    @Test fun hashesOnlyExactSelectedEntryAndComparesSamePath() {
        apk(listOf("assets/a" to "abc".toByteArray(), "classes.dex" to byteArrayOf(1, 2))) { first ->
            val inventory = ApkArchiveReader.inventory(first)!!
            val index = inventory.entries.single { it.name == "assets/a" }.ordinal
            val h = ApkArchiveReader.hashEntry(first, index)
            assertEquals("assets/a", h.path)
            assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", h.hashes.sha256)
            assertEquals(3L, h.hashes.bytes)
            apk(listOf("classes.dex" to byteArrayOf(9), "assets/a" to "abc".toByteArray())) { equal ->
                assertEquals(h, ApkArchiveReader.hashNamedEntry(equal, "assets/a"))
            }
            apk(listOf("assets/a" to "xyz".toByteArray())) { changed ->
                assertNotEquals(h.hashes, ApkArchiveReader.hashNamedEntry(changed, "assets/a").hashes)
            }
            assertThrows(IllegalArgumentException::class.java) { ApkArchiveReader.hashNamedEntry(first, "absent") }
            assertThrows(IllegalArgumentException::class.java) { ApkArchiveReader.hashEntry(first, index, maxBytes = 2) }
        }
    }

    @Test fun duplicateZipEntryPathCannotBeHashedAmbiguously() {
        apk(listOf("aaa" to byteArrayOf(1), "bbb" to byteArrayOf(2))) { f ->
            // ZIP names are outside the content CRC, so replace both local and central names
            // of the second entry with the first name to create a fixture with duplicate paths.
            val bytes = f.readBytes()
            for (i in 0..bytes.size - 3) {
                if (bytes[i] == 'b'.code.toByte() && bytes[i+1] == 'b'.code.toByte() && bytes[i+2] == 'b'.code.toByte()) {
                    for (j in 0..2) bytes[i+j] = 'a'.code.toByte()
                }
            }
            f.writeBytes(bytes)
            assertThrows(IllegalArgumentException::class.java) { ApkArchiveReader.hashEntry(f, 0) }
            assertThrows(IllegalArgumentException::class.java) { ApkArchiveReader.hashNamedEntry(f, "aaa") }
        }
    }

    private fun report(): InspectorReport {
        val analysis = AppAnalysis(
            packageName = "example.app", versionName = "1", versionCode = 10, targetSdk = 35,
            minSdk = 28, abis = emptySet(), nativeLibs = emptySet(), activities = emptySet(),
            services = emptySet(), receivers = emptySet(), providers = emptySet(), permissions = setOf("example.permission"),
            trackers = emptySet(), frameworks = emptySet(),
        )
        return InspectorReport(analysis = analysis, sourceLabel = "content://private/path", parts = emptyList(),
            totalBytes = 123, permissionRisks = emptyList(), trackerMatches = emptyList(),
            certificates = CertificateReport(emptyList(), emptyList(), false, true), picked = null,
            trackerSummary = "Unknown", publicCertificates = listOf(PublicCertificates.decode(der(), CertificateRole.CURRENT)!!))
    }

    @Test fun reportIsScopedAndContainsOnlyPublicMetadata() {
        val json = InspectorEvidenceExport.toJson(report())
        val parsed = JSONObject(json)
        assertEquals("example.app", parsed.getString("packageName"))
        assertEquals("VISIBLE_INSTALLED_PACKAGE", parsed.getString("source"))
        assertFalse(parsed.getBoolean("trustVerified"))
        assertEquals(1, parsed.getJSONArray("publicCertificates").length())
        assertFalse(json.contains("content://"))
        assertFalse(json.contains("BEGIN CERTIFICATE"))
        assertFalse(json.contains("PRIVATE KEY"))
    }

    @Test fun exportOnlyReturnsAfterSuccessfulClose() = runBlocking {
        val good = ByteArrayOutputStream()
        InspectorEvidenceExport.save({ "{\"ok\":true}" }) { good }
        assertEquals("{\"ok\":true}", good.toString("UTF-8"))
        var failed = false
        try {
            InspectorEvidenceExport.save({ "report" }) {
                object : ByteArrayOutputStream() { override fun close() { throw IOException("Could not close") } }
            }
        } catch (_: IOException) { failed = true }
        assertTrue(failed)
    }

    @Test fun signerSnapshotAndPublicBundleHaveTheSameCurrentCertificate() {
        val snapshot = SigningSnapshot(false, listOf(der()))
        val details = PublicCertificates.fromSnapshot(snapshot)
        assertEquals(CertificateRole.CURRENT, details.single().role)
        assertEquals(details.single().sha256, SignerReference.validated(snapshot.report)!!.currentSigners.single())
        assertEquals(snapshot.report.currentSigners, snapshot.report.rotationHistory)
        assertTrue(PublicCertificates.read(null).isEmpty())
    }

    // Simulate decoded fields only. No keys or signing operations.
    private fun display(multiple: Boolean, hashes: List<String>): List<PublicCertificateEvidence> {
        val template = PublicCertificates.decode(der(), CertificateRole.CURRENT)!!
        val evidence = InspectorLogic.signingEvidence(multiple, hashes)
        return PublicCertificates.decodeReport(evidence) { i, role ->
            template.copy(sha256 = hashes[i], role = role)
        }
    }

    @Test fun rotatedCertificateDetailsShowOneCurrentThenHistoryInOrder() {
        val old = "ab".repeat(32)
        val middle = "cd".repeat(32)
        val active = "ef".repeat(32)
        val result = display(false, listOf(old, middle, active))
        assertEquals(listOf(active, old, middle), result.map { it.sha256 })
        assertEquals(listOf(CertificateRole.CURRENT, CertificateRole.HISTORICAL,
            CertificateRole.HISTORICAL), result.map { it.role })
    }

    @Test fun simultaneousSignersAreAllCurrentAndNoneAreHistory() {
        val hashes = listOf("01".repeat(32), "02".repeat(32), "03".repeat(32))
        for (order in listOf(hashes, hashes.reversed())) {
            val result = display(true, order)
            assertEquals(order, result.map { it.sha256 })
            assertTrue(result.all { it.role == CertificateRole.CURRENT })
        }
    }

    @Test fun undecodableMemberOrDuplicateCannotLeaveAPartialBundle() {
        val malformed = byteArrayOf(1, 2, 3)
        for (multiple in listOf(true, false)) {
            for (bytes in listOf(listOf(malformed, der()), listOf(der(), malformed), listOf(der(), der()))) {
                val details = PublicCertificates.fromSnapshot(SigningSnapshot(multiple, bytes))
                assertTrue(details.isEmpty())
                assertEquals("", PublicCertificates.pemBundle(details))
            }
        }
    }

    @Test fun bundleLimitDoesNotSilentlyDropTheTailOrASigner() {
        val hashes = (0..PublicCertificates.MAX_CERTIFICATES).map { "%02x".format(it).repeat(32) }
        for (multiple in listOf(true, false)) {
            assertEquals(PublicCertificates.MAX_CERTIFICATES, display(multiple, hashes.dropLast(1)).size)
            assertTrue(display(multiple, hashes).isEmpty())
        }
    }

    @Test fun mismatchedDigestOrRoleCannotBeExportedAsCurrent() {
        val expected = PublicCertificates.decode(der(), CertificateRole.CURRENT)!!
        val report = InspectorLogic.signingEvidence(false, listOf(expected.sha256))
        assertTrue(PublicCertificates.decodeReport(report) { _, _ ->
            expected.copy(role = CertificateRole.HISTORICAL)
        }.isEmpty())
        assertTrue(PublicCertificates.decodeReport(report) { _, _ ->
            expected.copy(sha256 = "aa".repeat(32))
        }.isEmpty())
    }
}
