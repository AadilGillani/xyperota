package com.aadil.novaupdater

import com.aadil.novaupdater.core.*
import com.aadil.novaupdater.core.TestApkIndex.Evidence
import com.aadil.novaupdater.core.TestApkIndex.Result
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Public file identifiers and synthetic inspector data. No Android device or APK needed. */
class TestApkIndexTest {
    private val play = "com.aadil.turboenhancer"
    private val full = "$play.full"
    private val preview = "6131c76d2ae00d9f609c50b966b76fc3ed604c605680b9f4925a34e063ae652a"
    private val unknown = InspectorLogic.signingEvidence(false, null)

    private fun fixture(
        hash: String = preview, bytes: Long = 79776745, pkg: String = full,
        code: Long = 18, version: String = "1.5.0-test.3",
    ): InspectorReport {
        val analysis = AppAnalysis(
            packageName = pkg, versionName = version, versionCode = code, targetSdk = 35, minSdk = 28,
            abis = emptySet(), nativeLibs = emptySet(), activities = emptySet(), services = emptySet(),
            receivers = emptySet(), providers = emptySet(), permissions = emptySet(), trackers = emptySet(),
            frameworks = emptySet(),
        )
        return InspectorReport(analysis, "renamed.apk", listOf(ApkFilePart("renamed.apk", bytes)), bytes,
            emptyList(), emptyList(), unknown, PickedApkEvidence(hash, null), "")
    }

    private fun archive(): JSONObject {
        val file = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { it.resolve("scripts/archived_apks.json") }.first { it.isFile }
        return JSONObject(file.readText()).getJSONObject("files")
    }

    @Test fun everyReferenceAgreesWithTheOfflineCommandLineList() {
        val archived = archive()
        val catalog = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { it.resolve("scripts/v15_downloads.json") }.first { it.isFile }
        val records = JSONObject(catalog.readText())
        var count = 0
        for (hash in records.keys()) {
            val row = records.getJSONObject(hash)
            val production = when (row.getString("edition")) {
                "Full" -> full
                "Play" -> play
                "ZIP" -> {
                    assertEquals(Result(Evidence.UNLISTED), TestApkIndex.identify(fixture(hash)))
                    continue
                }
                else -> error("Unexpected edition")
            }
            val sandbox = row.has("sandbox_package")
            val pkg = if (sandbox) "$production.debug" else production
            if (sandbox) assertEquals(pkg, row.getString("sandbox_package"))
            val expected = when (row.getString("evidence")) {
                "APK manifest" -> if (sandbox) Evidence.SANDBOX else Evidence.MANIFEST
                "upload log" -> Evidence.UPLOAD_ONLY
                else -> error("Unexpected evidence")
            }
            val sources = row.getJSONArray("sources")
            val runs = (0 until sources.length()).joinToString(", ") {
                sources.getJSONObject(it).getLong("run").toString()
            }
            val report = fixture(hash, row.getLong("bytes"), pkg, row.getLong("code"), row.getString("version"))
            val copies = archived.optJSONObject(hash)?.getJSONArray("assets")?.length() ?: 0
            assertEquals(Result(expected, runs, copies), TestApkIndex.identify(report))
            count++
        }
        assertEquals(16, count)
        assertEquals(109, recordedApks.size)
    }

    @Test fun sandboxIdentityNeverBecomesAnOriginalEditionUpgrade() {
        val key = InspectorLogic.signingEvidence(false, listOf(SignerReference.TEST_CERT))
        val report = fixture("049ca211697c7f10821ef6c78aba02b46aa0ad423a68603530f88506bdf4bb9f", 82839856, "$full.debug",
            30, "2.0.0-alpha.11-debug").copy(certificates = key)
        assertEquals(Result(Evidence.SANDBOX, "52861962868", 1), TestApkIndex.identify(report))
        assertEquals(SignerReference.Result.TEST, SignerReference.compare(report.analysis.packageName, key))
        assertNull(report.xyperUpgrade)
        assertFalse(XyperUpgrade.isEdition("$full.debug"))
        assertFalse(XyperUpgrade.isEdition("$play.debug"))
        for (pkg in listOf(full, play, "$play.debug")) {
            val swapped = report.copy(analysis = report.analysis.copy(packageName = pkg))
            assertEquals(Result(Evidence.CONFLICT), TestApkIndex.identify(swapped))
        }
    }

    @Test fun sandboxRequiresExactFileAndVersion() {
        val hash = "cfd534d00f5413e839c9023b702dff735129d517d1cb16a6d37b210c735c834e"
        val report = fixture(hash, 66411691, "$play.debug", 30, "2.0.0-alpha.11-play-debug")
        assertEquals(Result(Evidence.SANDBOX, "52861962868", 1), TestApkIndex.identify(report))
        assertEquals(Result(Evidence.UNLISTED), TestApkIndex.identify(report.copy(
            picked = PickedApkEvidence("0".repeat(64), null))))
        assertNull(TestApkIndex.identify(report.copy(picked = null)))
        assertNull(TestApkIndex.identify(report.copy(analysis = report.analysis.copy(packageName = "$play.debug.extra"))))
        for (bad in listOf(report.copy(totalBytes = 66411690),
            report.copy(analysis = report.analysis.copy(versionCode = 29)),
            report.copy(analysis = report.analysis.copy(versionName = "2.0.0-alpha.11-debug")),
            fixture(pkg = "$play.debug"))) {
            assertEquals(Result(Evidence.CONFLICT), TestApkIndex.identify(bad))
        }
    }

    @Test fun renamedFileAndUppercaseDigestStillMatch() {
        val report = fixture(preview.uppercase()).copy(sourceLabel = "app-full-debug (1).apk")
        assertEquals(Result(Evidence.MANIFEST, "52622123236", 1), TestApkIndex.identify(report))
    }

    @Test fun wrongHashIsNeverGuessedFromSizeOrLabel() {
        for (hash in listOf("0".repeat(64), "", preview.drop(1), preview + "0", " $preview", "f" + preview.drop(1))) {
            assertEquals(Result(Evidence.UNLISTED), TestApkIndex.identify(fixture(hash)))
        }
    }

    @Test fun playAndFullCannotBeInterchanged() {
        assertEquals(Result(Evidence.CONFLICT), TestApkIndex.identify(fixture(pkg = play)))
        val hash = "77b895bbee549d70890ec69329733458555c66caba094bfedd37f8e72069f851"
        val good = fixture(hash, 63364997, play, 18, "1.5.0-test.3-play")
        assertEquals(Result(Evidence.MANIFEST, "52622123236", 1), TestApkIndex.identify(good))
        assertEquals(Result(Evidence.CONFLICT), TestApkIndex.identify(good.copy(analysis = good.analysis.copy(packageName = full))))
    }

    @Test fun byteCountAndVersionMustAlsoMatch() {
        val report = fixture()
        for (bad in listOf(fixture(bytes = 79776744), fixture(version = "1.5.0-test.2"),
            fixture(code = 17), fixture(code = (1L shl 32) + 18), report.copy(totalBytes = 0),
            report.copy(parts = listOf(ApkFilePart("fake.apk", 9))))) {
            assertEquals(Result(Evidence.CONFLICT), TestApkIndex.identify(bad))
        }
    }

    @Test fun installedOnlyNonXyperAndMultiplePartsStayOutOfScope() {
        val report = fixture()
        for (other in listOf(report.copy(picked = null), fixture(pkg = "$full.extra"), fixture(pkg = "other"),
            report.copy(parts = emptyList()), report.copy(parts = report.parts + ApkFilePart("split.apk", 1)))) {
            assertNull(TestApkIndex.identify(other))
        }
    }

    @Test fun threeSimilarSizesPreserveDifferentRunsAndEvidence() {
        val first = fixture("fac75177819ea2a3aeda55e5cdaa8662da6c56ff10be97f86bfe77b71ffdb658",
            78068209, full, 15, "0.9.1")
        val second = fixture("b09d13fc564d5f2bb311e69bf972473eab57c48be495228661344c2369afc5d1",
            78068210, full, 17, "1.5.0-test.2")
        val third = fixture("d1e46c91ba3d677b51a8180e0cb88f1c70ce50c5fd65b5ceb6da956e8a6df1af",
            78068206, full, 17, "1.5.0-test.2")
        assertEquals(Result(Evidence.MANIFEST, "52100326699", 1), TestApkIndex.identify(first))
        assertEquals(Result(Evidence.UPLOAD_ONLY, "52101149610"), TestApkIndex.identify(second))
        assertEquals(Result(Evidence.MANIFEST, "52172252615, 52172236710", 2), TestApkIndex.identify(third))
    }

    @Test fun aKnownFileDoesNotSupplyMissingCertificateEvidence() {
        val report = fixture().copy(picked = PickedApkEvidence(preview, InstalledApkBaseline("old", 17, unknown)))
        assertEquals(Evidence.MANIFEST, TestApkIndex.identify(report)?.evidence)
        assertEquals(XyperUpgrade.UNKNOWN_SIGNER, report.xyperUpgrade)
        assertEquals(SignerReference.Result.MISSING, SignerReference.compare(full, report.certificates))
    }

    @Test fun aRecordedFileCannotOverrideRotationOrVersionOrder() {
        val a = "ab".repeat(32)
        val b = "cd".repeat(32)
        val old = InspectorLogic.signingEvidence(false, listOf(a))
        val current = InspectorLogic.signingEvidence(false, listOf(a, b))
        val report = fixture().copy(certificates = old,
            picked = PickedApkEvidence(preview, InstalledApkBaseline("old", 17, current)))
        assertEquals(Evidence.MANIFEST, TestApkIndex.identify(report)?.evidence)
        assertEquals(XyperUpgrade.CHANGED_SIGNER, report.xyperUpgrade)
        val sameCode = report.copy(picked = PickedApkEvidence(preview, InstalledApkBaseline("same", 18, old)))
        assertEquals(XyperUpgrade.NOT_NEWER, sameCode.xyperUpgrade)
    }

    @Test fun publicTestCertificateRemainsATestCertificate() {
        val cert = InspectorLogic.signingEvidence(false, listOf(SignerReference.TEST_CERT))
        val report = fixture().copy(certificates = cert)
        assertEquals(Evidence.MANIFEST, TestApkIndex.identify(report)?.evidence)
        assertEquals(SignerReference.Result.TEST, SignerReference.compare(full, report.certificates))
        assertEquals(XyperUpgrade.NO_BASELINE, report.xyperUpgrade)
    }

    @Test fun everyReleaseListingKeepsItsEvidenceAndCount() {
        val data = archive()
        var assets = 0
        var only = 0
        for (hash in data.keys()) {
            val row = data.getJSONObject(hash)
            val copies = row.getJSONArray("assets").length()
            val record = recordedApks.getValue(hash)
            assertEquals(row.getLong("bytes"), record.bytes)
            assertEquals(copies, record.listings)
            assets += copies
            if (record.pkg != null) continue
            only++
            val expected = when (row.getString("kind")) {
                "test" -> Evidence.ARCHIVED_TEST
                "unsigned" -> Evidence.ARCHIVED_UNSIGNED
                "sandbox" -> Evidence.ARCHIVED_SANDBOX
                else -> error("Unexpected listing type")
            }
            val pkg = if (expected == Evidence.ARCHIVED_SANDBOX) "$full.debug" else full
            val selected = fixture(hash.uppercase(), row.getLong("bytes"), pkg)
            assertEquals(Result(expected, "", copies), TestApkIndex.identify(selected))
            assertNull(record.code)
            assertNull(record.version)
            assertEquals(Result(Evidence.CONFLICT), TestApkIndex.identify(selected.copy(totalBytes = 1)))
        }
        assertEquals(93, only)
        assertEquals(175, assets)
    }

    @Test fun identicalReleaseFilesDoNotImplyOneDownloadSource() {
        val entries = recordedApks.filterValues { it.listings == 28 }
        assertEquals(2, entries.size)
        assertEquals(setOf(play, full), entries.values.map { it.pkg }.toSet())
        for ((hash, row) in entries) {
            val selected = fixture(hash, row.bytes, requireNotNull(row.pkg),
                requireNotNull(row.code), requireNotNull(row.version))
            assertEquals(28, TestApkIndex.identify(selected)?.listings)
            assertEquals(XyperUpgrade.NO_BASELINE, selected.xyperUpgrade)
        }
    }

    @Test fun anArchiveLabelNeverChangesAnUnknownSignerIntoAMatch() {
        val old = InstalledApkBaseline("old", 17L, unknown)
        val (hash, row) = recordedApks.entries.first { it.value.evidence == Evidence.ARCHIVED_UNSIGNED }
        val selected = fixture(hash, row.bytes).copy(picked = PickedApkEvidence(hash, old))
        assertEquals(Evidence.ARCHIVED_UNSIGNED, TestApkIndex.identify(selected)?.evidence)
        assertEquals(XyperUpgrade.UNKNOWN_SIGNER, selected.xyperUpgrade)
        assertEquals(SignerReference.Result.MISSING, SignerReference.compare(full, selected.certificates))
    }

    @Test fun releaseOnlySandboxAndOriginalLabelsCannotBeSwapped() {
        for ((hash, row) in recordedApks) {
            val wrong = when (row.evidence) {
                Evidence.ARCHIVED_TEST -> "$play.debug"
                Evidence.ARCHIVED_SANDBOX -> full
                else -> continue
            }
            assertEquals(Result(Evidence.CONFLICT), TestApkIndex.identify(fixture(hash, row.bytes, wrong)))
        }
    }
}
