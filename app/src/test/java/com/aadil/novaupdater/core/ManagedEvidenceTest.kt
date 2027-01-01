package com.aadil.novaupdater.core

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ManagedEvidenceTest {
    private val day = 86_400_000L
    private val end = day * 100
    private val hash = "ab".repeat(32)
    private val bytes = "APK fixture".toByteArray()
    private val digest = streamDigest(bytes.inputStream(), null, 100) {}

    private fun app(pkg: String = "com.example", index: Int = 0, split: Boolean = false): JSONObject {
        val parts = JSONArray().put(JSONObject().put("entry", ManagedAppLogic.entryName(index, 0))
            .put("bytes", digest.bytes).put("sha256", digest.sha256).put("split", JSONObject.NULL).put("revision",0))
        if (split) parts.put(JSONObject().put("entry", ManagedAppLogic.entryName(index, 1)).put("bytes", digest.bytes)
            .put("sha256", digest.sha256).put("split", "config.en").put("revision",0))
        return JSONObject().put("package",pkg).put("versionCode",5).put("splitCount",if(split) 1 else 0)
            .put("signers",JSONArray().put(hash)).put("parts",parts)
    }

    private fun root(vararg app: JSONObject) = JSONObject().put("format","xyperota-apk-backup-v1")
        .put("deviceSdk",35).put("apps",JSONArray().also { a -> app.forEach { a.put(it) } })

    @Test fun rollingWindowsHaveExplicitBoundaries() {
        assertEquals(UsageWindow(end-day,end,1),UsageEvidenceLogic.window(end,1))
        assertEquals(UsageWindow(end-day*7,end,7),UsageEvidenceLogic.window(end,7))
        assertEquals(UsageWindow(end-day*30,end,30),UsageEvidenceLogic.window(end,30))
        assertThrows(IllegalArgumentException::class.java) { UsageEvidenceLogic.window(end,2) }
    }
    @Test fun unknownAndReportedZeroAreDifferent() {
        val window = UsageEvidenceLogic.window(end,1)
        assertEquals(UsageEvidenceState.NO_RECORD,UsageEvidenceLogic.foreground(window,null,null,null,null).state)
        val zero = UsageEvidenceLogic.foreground(window,0,end-day,end,end-day)
        assertEquals(0L,zero.millis)
        assertEquals(UsageEvidenceState.AVAILABLE,zero.state)
        assertEquals(false,zero.mayExtendWindow)
    }
    @Test fun expandedUsageBucketIsExposedNotSilentlyClipped() {
        val window = UsageEvidenceLogic.window(end,1)
        val r = UsageEvidenceLogic.foreground(window,day,end-day*2,end+day,end)
        assertEquals(true,r.mayExtendWindow)
        assertEquals(day, r.millis)
        assertEquals(end-day*2,r.firstBucket)
        assertEquals(end+day,r.lastBucket)
    }
    @Test fun invalidBucketAndUsageClaimsAreUnknown() {
        val window = UsageEvidenceLogic.window(end,1)
        assertEquals(UsageEvidenceState.UNAVAILABLE,UsageEvidenceLogic.foreground(window,-1,end-day,end,null).state)
        assertEquals(UsageEvidenceState.UNAVAILABLE,UsageEvidenceLogic.foreground(window,day*2,end-day,end,null).state)
        assertEquals(UsageEvidenceState.UNAVAILABLE,UsageEvidenceLogic.foreground(window,0,end-day*3,end-day*2,null).state)
        assertEquals(UsageEvidenceState.UNAVAILABLE,UsageEvidenceLogic.foreground(window,0,null,end,null).state)
        assertNull(UsageEvidenceLogic.foreground(window,1000,end-day,end+day,end+1).lastUsed)
    }
    @Test fun storageBytesStaySeparateAndUnknownWhenNegative() {
        assertEquals(StorageEvidence(UsageEvidenceState.AVAILABLE,100,70,10),UsageEvidenceLogic.storage(100,70,10))
        assertEquals(UsageEvidenceState.UNAVAILABLE,UsageEvidenceLogic.storage(100,-1,10).state)
    }
    @Test fun webQueryAcceptsOnlyRealHttpHostsWithoutUserInfo() {
        assertEquals("https://example.com/a?q=x",LinkEvidenceLogic.validWebUrl(" https://example.com/a?q=x "))
        listOf("file:///tmp/test","javascript:alert(1)","https://foo:bad@example.com","http:/example.com","https://example.com:99999",
            "https://example.com/ x", "https://", "content://example.com").forEach {
            assertNull("Should reject $it", LinkEvidenceLogic.validWebUrl(it))
        }
    }
    @Test fun unknownDomainStateAndTruncationAreExplicit() {
        assertEquals(LinkHostStatus.UNKNOWN,LinkEvidenceLogic.hostState(999))
        val states = (0..102).associate { "host-$it.example" to 999 }
        val r = LinkEvidenceLogic.domain(false,states)
        assertEquals(103,r.reportedHosts); assertEquals(100,r.hosts.size)
        assertEquals(false,r.handlingAllowed); assertTrue(r.hosts.all { it.state == LinkHostStatus.UNKNOWN })
    }
    @Test fun parserAcceptsValidBaseAndSplitAndAndroidFrameworkName() {
        val r = BackupReadinessLogic.parseManifest(root(app("android",split=true)).toString())
        assertEquals(35,r.sourceSdk)
        assertEquals(digest.bytes*2,r.totalBytes)
        assertEquals("android",r.apps.single().pkg)
        assertEquals("config.en",r.apps.single().parts.last().split)
        assertEquals(setOf(hash),r.apps.single().signers)
    }
    @Test fun rejectsMissingDuplicateAndOversizeManifestClaims() {
        assertThrows(IllegalArgumentException::class.java) { BackupReadinessLogic.parseManifest(root().toString()) }
        assertThrows(IllegalArgumentException::class.java) {
            BackupReadinessLogic.parseManifest(root(app(),app(index=1)).toString())
        }
        val bad = app(); bad.getJSONArray("parts").getJSONObject(0).put("bytes",ManagedAppLogic.MAX_BACKUP_BYTES+1)
        assertThrows(IllegalArgumentException::class.java) { BackupReadinessLogic.parseManifest(root(bad).toString()) }
    }
    @Test fun rejectsRewrittenPathsAndWrongSplitCountAndNumericCoercion() {
        val path = app(); path.getJSONArray("parts").getJSONObject(0).put("entry","../base.apk")
        assertThrows(IllegalArgumentException::class.java) { BackupReadinessLogic.parseManifest(root(path).toString()) }
        assertThrows(IllegalArgumentException::class.java) { BackupReadinessLogic.parseManifest(root(app().put("splitCount",2)).toString()) }
        assertThrows(IllegalArgumentException::class.java) { BackupReadinessLogic.parseManifest(root(app().put("versionCode","5")).toString()) }
    }
    @Test fun digestNormalizationIsStrictAndManifestSignersCannotBeDuplicated() {
        assertEquals(hash,BackupReadinessLogic.normalizedDigest("AB:".repeat(31)+"AB"))
        assertNull(BackupReadinessLogic.normalizedDigest("zz".repeat(32)))
        assertNull(BackupReadinessLogic.normalizedDigest("AB:"+"AB".repeat(31)))
        val duplicate = app().put("signers",JSONArray().put(hash).put(hash.uppercase()))
        assertThrows(IllegalArgumentException::class.java) { BackupReadinessLogic.parseManifest(root(duplicate).toString()) }
    }
    @Test fun rejectsDuplicateSplitLabelsAndMissingBaseSplitField() {
        val missing = app()
        missing.getJSONArray("parts").getJSONObject(0).remove("split")
        assertThrows(IllegalArgumentException::class.java) { BackupReadinessLogic.parseManifest(root(missing).toString()) }
        val duplicated = app(split=true).put("splitCount",2)
        duplicated.getJSONArray("parts").put(JSONObject(duplicated.getJSONArray("parts").getJSONObject(1).toString())
            .put("entry",ManagedAppLogic.entryName(0,2)))
        assertThrows(IllegalArgumentException::class.java) { BackupReadinessLogic.parseManifest(root(duplicated).toString()) }
    }
    @Test fun matchingClaimsCompareActualObservedMetadataNotTrustArchiveName() {
        val claim = BackupReadinessLogic.parseManifest(root(app()).toString()).apps.single()
        assertEquals(BackupMatch.MATCH,BackupReadinessLogic.matches(claim,claim.pkg,5L,listOf(hash)))
        assertEquals(BackupMatch.MISMATCH,BackupReadinessLogic.matches(claim,"other.app",5L,listOf(hash)))
        assertEquals(BackupMatch.MISMATCH,BackupReadinessLogic.matches(claim,claim.pkg,4L,listOf(hash)))
        assertEquals(BackupMatch.MISMATCH,BackupReadinessLogic.matches(claim,claim.pkg,5L,listOf("cd".repeat(32))))
        assertEquals(BackupMatch.UNKNOWN,BackupReadinessLogic.matches(claim,claim.pkg,5L,null))
        assertEquals(BackupMatch.UNKNOWN,BackupReadinessLogic.matches(claim,null,null,null))
    }
    @Test fun versionComparisonsDoNotTreatMissingInstalledAsNewInstallation() {
        assertEquals(BackupVersion.UNKNOWN,BackupReadinessLogic.version(5,null))
        assertEquals(BackupVersion.OLDER,BackupReadinessLogic.version(4,5))
        assertEquals(BackupVersion.SAME,BackupReadinessLogic.version(5,5))
        assertEquals(BackupVersion.NEWER,BackupReadinessLogic.version(6,5))
    }
    @Test fun zipAcceptsExactInternalManifestAndHashes() {
        val file = File.createTempFile("xy-evidence-test",".zip")
        try {
            ZipOutputStream(file.outputStream()).use { z ->
                z.putNextEntry(ZipEntry("manifest.json")); z.write(root(app()).toString().toByteArray()); z.closeEntry()
                z.putNextEntry(ZipEntry(ManagedAppLogic.entryName(0,0))); z.write(bytes); z.closeEntry()
            }
            assertEquals(digest.bytes,BackupReadinessLogic.verifyZip(file).totalBytes)
        } finally { file.delete() }
    }
    @Test fun zipRejectsExtraPathTraversalAndTamperedBytes() {
        val file = File.createTempFile("xy-evidence-test",".zip")
        try {
            fun create(extra: Boolean, changed: Boolean) = ZipOutputStream(file.outputStream()).use { z ->
                z.putNextEntry(ZipEntry("manifest.json")); z.write(root(app()).toString().toByteArray()); z.closeEntry()
                z.putNextEntry(ZipEntry(ManagedAppLogic.entryName(0,0)))
                z.write(if (changed) bytes.clone().also { it[0] = 0 } else bytes); z.closeEntry()
                if (extra) { z.putNextEntry(ZipEntry("../hidden")); z.write(1); z.closeEntry() }
            }
            create(true,false)
            assertThrows(IllegalArgumentException::class.java){ BackupReadinessLogic.verifyZip(file) }
            create(false,true)
            assertThrows(IllegalArgumentException::class.java){ BackupReadinessLogic.verifyZip(file) }
        } finally { file.delete() }
    }
    @Test fun zipCannotClaimAFileThatIsAbsent() {
        val file = File.createTempFile("xy-evidence-test",".zip")
        try {
            ZipOutputStream(file.outputStream()).use { z ->
                z.putNextEntry(ZipEntry("manifest.json")); z.write(root(app()).toString().toByteArray()); z.closeEntry()
            }
            assertThrows(IllegalArgumentException::class.java) { BackupReadinessLogic.verifyZip(file) }
        } finally { file.delete() }
    }

    @Test fun zipTrailerPreflightRejectsExcessiveOrSplitArchiveCountBeforeIndex() {
        val file = File.createTempFile("xy-evidence-test",".zip")
        try {
            fun archive() = ZipOutputStream(file.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json")); zip.write(root(app()).toString().toByteArray()); zip.closeEntry()
                zip.putNextEntry(ZipEntry(ManagedAppLogic.entryName(0,0))); zip.write(bytes); zip.closeEntry()
            }
            archive()
            assertEquals(2,BackupReadinessLogic.trailerEntries(file))
            java.io.RandomAccessFile(file,"rw").use { f ->
                f.seek(f.length()-22+8)
                f.write(byteArrayOf(-1,-1,-1,-1))
            }
            assertThrows(IllegalArgumentException::class.java) { BackupReadinessLogic.trailerEntries(file) }
            archive()
            java.io.RandomAccessFile(file,"rw").use { f ->
                f.seek(f.length()-22+4)
                f.write(byteArrayOf(1,0))
            }
            assertThrows(IllegalArgumentException::class.java) { BackupReadinessLogic.trailerEntries(file) }
        } finally { file.delete() }
    }
    @Test fun zipTrailerPreflightRejectsWrongCentralDirectoryBounds() {
        val file = File.createTempFile("xy-evidence-test",".zip")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json")); zip.write(root(app()).toString().toByteArray()); zip.closeEntry()
                zip.putNextEntry(ZipEntry(ManagedAppLogic.entryName(0,0))); zip.write(bytes); zip.closeEntry()
            }
            java.io.RandomAccessFile(file,"rw").use { f ->
                f.seek(f.length()-22+16)
                f.write(byteArrayOf(1,0,0,0))
            }
            assertThrows(IllegalArgumentException::class.java) { BackupReadinessLogic.trailerEntries(file) }
        } finally { file.delete() }
    }

    @Test fun manifestDepthPreflightRejectsPathologicalNestingAndHandlesQuotedBraces() {
        val normal = root(app().put("label","Brackets [ ] { } and escaped \" quote / apostrophe '"))
        assertEquals("com.example", BackupReadinessLogic.parseManifest(normal.toString()).apps.single().pkg)
        assertThrows(IllegalArgumentException::class.java) {
            BackupReadinessLogic.requireBoundedJson("[".repeat(33)+"0"+"]".repeat(33))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupReadinessLogic.requireBoundedJson("{\"a\":['bad']}")
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupReadinessLogic.requireBoundedJson("{\"bad\":[1}")
        }
    }

    private fun parseClaim(item: JSONObject): BackupClaim =
        BackupReadinessLogic.parseManifest(root(item).toString()).apps.single()

    @Test fun missingHistoryInOlderBackupStillComparesCurrentSigners() {
        val claim = parseClaim(app())
        assertNull(claim.signingHistory)
        assertEquals(BackupMatch.MATCH, BackupReadinessLogic.matches(claim, claim.pkg, 5L,
            listOf(hash), listOf("ef".repeat(32), hash)))
    }

    @Test fun declaredRotationComparesEveryStepInOrder() {
        val a = "aa".repeat(32)
        val b = "bb".repeat(32)
        val claim = parseClaim(app().put("signingHistory",
            JSONArray().put(a.uppercase()).put(b).put(hash.chunked(2).joinToString(":"))))
        assertEquals(listOf(a, b, hash), claim.signingHistory)
        fun compare(history: List<String>?) =
            BackupReadinessLogic.matches(claim, claim.pkg, 5L, listOf(hash), history)
        assertEquals(BackupMatch.MATCH, compare(listOf(a, b.uppercase(), hash)))
        assertEquals(BackupMatch.MISMATCH, compare(listOf(b, a, hash)))
        assertEquals(BackupMatch.MISMATCH, compare(listOf(hash)))
        assertEquals(BackupMatch.UNKNOWN, compare(null))
        assertEquals(BackupMatch.UNKNOWN, compare(listOf(a, b)))
        assertEquals(BackupMatch.UNKNOWN, compare(listOf(a, a, hash)))
    }

    @Test fun invalidHistoryNeverBecomesALegacyClaim() {
        val other = "ef".repeat(32)
        for (bad in listOf(JSONObject.NULL, hash, JSONArray(), JSONArray().put(other),
                JSONArray().put(42).put(hash), JSONArray().put("bad").put(hash),
                JSONArray().put(hash.uppercase()).put(hash))) {
            assertThrows(IllegalArgumentException::class.java) {
                parseClaim(app().put("signingHistory", bad))
            }
        }
    }

    @Test fun currentOnlySingleSignerStillRequiresThatCertificate() {
        val claim = parseClaim(app().put("signingHistory", JSONArray().put(hash)))
        assertEquals(BackupMatch.MATCH, BackupReadinessLogic.matches(claim, claim.pkg, 5L, listOf(hash), listOf(hash)))
        val other = "ef".repeat(32)
        assertEquals(BackupMatch.MISMATCH, BackupReadinessLogic.matches(claim, claim.pkg, 5L,
            listOf(other), listOf(hash, other)))
    }

    @Test fun multipleSignersRequireAnEmptyHistoryAndCompleteCurrentSet() {
        val other = "cd".repeat(32)
        val item = app().put("signers", JSONArray().put(hash).put(other)).put("signingHistory", JSONArray())
        val claim = parseClaim(item)
        assertEquals(BackupMatch.MATCH, BackupReadinessLogic.matches(claim, claim.pkg, 5L,
            listOf(other, hash), emptyList()))
        assertEquals(BackupMatch.MISMATCH, BackupReadinessLogic.matches(claim, claim.pkg, 5L,
            listOf(hash), listOf(hash)))
        assertEquals(BackupMatch.UNKNOWN, BackupReadinessLogic.matches(claim, claim.pkg, 5L,
            listOf(hash, other), listOf(hash)))
        assertThrows(IllegalArgumentException::class.java) {
            parseClaim(item.put("signingHistory", JSONArray().put(hash)))
        }
    }

    @Test fun archiveRoundTripKeepsRotationHistorySeparateFromCurrentSigner() {
        val previous = "cd".repeat(32)
        val item = app().put("signingHistory", JSONArray().put(previous).put(hash))
        val file = File.createTempFile("history", ".zip")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(root(item).toString().toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry(ManagedAppLogic.entryName(0, 0)))
                zip.write(bytes)
                zip.closeEntry()
            }
            val claim = BackupReadinessLogic.verifyZip(file).apps.single()
            assertEquals(listOf(previous, hash), claim.signingHistory)
            assertEquals(setOf(hash), claim.signers)
        } finally { file.delete() }
    }
}
