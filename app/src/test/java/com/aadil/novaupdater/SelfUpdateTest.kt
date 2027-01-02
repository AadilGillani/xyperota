package com.aadil.novaupdater

import com.aadil.novaupdater.core.*
import com.aadil.novaupdater.tools.AppUpdater
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Sanitized public test-72 metadata. All byte streams and phone identities are synthetic. */
class SelfUpdateTest {
    @get:Rule val temp = TemporaryFolder()
    private val pkg = "com.aadil.turboenhancer.full"
    private val old = UpdateReview.Installed(pkg, 18, 1, 2, setOf("B"), listOf("A", "B"),
        InstalledApks.snapshot("/fixture/base.apk", 0, null, null, null, null))
    private val data = ByteArray(65539) { (it % 251).toByte() }
    private val hash = MessageDigest.getInstance("SHA-256").digest(data).toHex()
    private val expected = ReleaseBytes(data.size.toLong(), hash)

    private fun feed() = JSONObject("""
        {
          "tag_name": "test-build",
          "draft": false,
          "prerelease": true,
          "name": "XyperOTA 0.9.1 (test build 72)",
          "assets": [
            {
              "name": "SHA256.txt",
              "state": "uploaded",
              "size": 199,
              "digest": "sha256:df522e388f9a7c09b86be54e172c2ff7bc853c0cbd772eabe7743d1a0917e356",
              "browser_download_url": "https://github.com/AadilGillani/xyperota/releases/download/test-build/SHA256.txt"
            },
            {
              "name": "XyperOTA-0.9.1-play-test-72.apk",
              "state": "uploaded",
              "size": 61607305,
              "digest": "sha256:1afb36d3762457447226714a7c337d75947c6e40ed818afdb3e5fe16329be2e6",
              "browser_download_url": "https://github.com/AadilGillani/xyperota/releases/download/test-build/XyperOTA-0.9.1-play-test-72.apk"
            },
            {
              "name": "XyperOTA-0.9.1-test-72.apk",
              "state": "uploaded",
              "size": 78002677,
              "digest": "sha256:009d734f7f7f7692b71b3124e2331c869f4f074f3a5972d918af727399a2fabf",
              "browser_download_url": "https://github.com/AadilGillani/xyperota/releases/download/test-build/XyperOTA-0.9.1-test-72.apk"
            }
          ]
        }
    """)

    private fun invalid(change: (JSONObject, JSONArray) -> Unit) {
        val json = feed()
        change(json, json.getJSONArray("assets"))
        for (play in listOf(false, true)) {
            assertThrows(IllegalStateException::class.java) { AppUpdater.parse(json, play) }
        }
    }

    private fun release() = AppUpdater.parse(feed(), false).copy(
        version = "1.5.0-test.4", bytes = data.size.toLong(), sha256 = hash,
    )

    private fun candidate(vararg files: File): ApkCheck {
        val parts = files.toList().ifEmpty { listOf(temp.newFile().apply { writeBytes(data) }) }
        return ApkCheck(
            files = parts, packageName = pkg, label = "Fixture", newVersionName = "1.5.0-test.4",
            newVersionCode = 19, installedVersionName = "1.5.0-test.3", installedVersionCode = 18,
            signerRelation = SignerRelation.SAME, publicTestSigner = false, minSdk = 28,
            problems = emptyList(), warnings = emptyList(), review = UpdateReview.capture(pkg, old, parts),
        )
    }

    @Test fun publicPairResolvesRegardlessOfOrder() {
        val json = feed()
        val assets = json.getJSONArray("assets")
        val full = AppUpdater.parse(json, false)
        assertEquals("XyperOTA-0.9.1-test-72.apk", full.name)
        assertEquals(78002677L, full.bytes)
        assertEquals("009d734f7f7f7692b71b3124e2331c869f4f074f3a5972d918af727399a2fabf", full.sha256)
        json.put("assets", JSONArray().put(assets.get(2)).put(assets.get(1)))
        assertEquals(full, AppUpdater.parse(json, false))
        val play = AppUpdater.parse(json, true)
        assertTrue(play.play)
        assertEquals("XyperOTA-0.9.1-play-test-72.apk", play.name)
        assertEquals(61607305L, play.bytes)
    }

    @Test fun channelAndReleaseFlagsMustMatch() {
        invalid { o, _ -> o.put("draft", true) }
        invalid { o, _ -> o.put("prerelease", false) }
        invalid { o, _ -> o.put("draft", "false") }
        invalid { o, _ -> o.put("tag_name", "stable") }
        invalid { o, _ -> o.put("name", "XyperOTA 0.9.1 (test build 73)") }
    }

    @Test fun mixedMissingDuplicateOrForeignApksBlockBothEditions() {
        invalid { _, a -> a.remove(1) }
        invalid { _, a -> a.put(a.get(2)) }
        invalid { _, a -> a.put(JSONObject().put("name", "Extra.APK")) }
        invalid { _, a -> a.getJSONObject(1).put("name", "XyperOTA-0.9.1-play-test-71.apk") }
        invalid { _, a -> a.getJSONObject(2).put("name", a.getJSONObject(1).getString("name")) }
    }

    @Test fun alternateHostQueryOrAssetSwapIsRejected() {
        invalid { _, a -> a.getJSONObject(2).put("browser_download_url", a.getJSONObject(1).getString("browser_download_url")) }
        for (change in listOf<(String) -> String>({ it.replace("github.com/", "github.com.invalid/") }, { "$it?other" })) {
            invalid { _, a ->
                val asset = a.getJSONObject(1)
                asset.put("browser_download_url", change(asset.getString("browser_download_url")))
            }
        }
    }

    @Test fun incompleteUploadAndBadSizeAreRejected() {
        invalid { _, a -> a.getJSONObject(2).put("state", "starter") }
        for (size in listOf(0, -3, 1023, "2048", 2048.5, InspectorLogic.MAX_APK_BYTES + 1)) {
            invalid { _, a -> a.getJSONObject(1).put("size", size as Any) }
        }
    }

    @Test fun absentMalformedOrSharedDigestIsRejected() {
        invalid { _, a -> a.getJSONObject(2).remove("digest") }
        invalid { _, a -> a.getJSONObject(1).put("digest", "sha256:abc") }
        invalid { _, a -> a.getJSONObject(2).put("digest", "sha256:" + "q".repeat(64)) }
        invalid { _, a -> a.getJSONObject(1).put("digest", a.getJSONObject(2).getString("digest")) }
    }

    @Test fun numberedTestsAreOrderedWithoutPromotingMalformedOrEarlierVersions() {
        assertTrue(AppUpdater.newer("1.5.0-test.10", "1.5.0-test.9-play"))
        assertTrue(AppUpdater.newer("1.5.0", "1.5.0-test.10"))
        assertTrue(AppUpdater.newer("1.5.1-test.1", "1.5.0"))
        assertFalse(AppUpdater.newer("1.5.0-test.4", "1.5.0"))
        assertFalse(AppUpdater.newer("1.5.0-test.4", "1.5.0-test.4"))
        assertFalse(AppUpdater.newer("0.9.1", "1.5.0-test.3-play"))
        assertFalse(AppUpdater.newer("1.5.0-test.12", "1.5.0-preview"))
        assertFalse(AppUpdater.newer("2147483648.0.0", "1.5.0"))
    }

    @Test fun numberedTestPairIsRecognized() {
        val future = JSONObject(feed().toString().replace("0.9.1", "1.5.0-test.4"))
        assertEquals("1.5.0-test.4", AppUpdater.parse(future, true).version)
        assertEquals("XyperOTA-1.5.0-test.4-test-72.apk", AppUpdater.parse(future, false).name)
    }

    @Test fun playAndDisabledInstallsCannotEnterTheFullPath() {
        val full = release()
        full.requireFull(pkg, true)
        assertThrows(IllegalStateException::class.java) { full.requireFull(pkg, false) }
        assertThrows(IllegalStateException::class.java) { full.requireFull(pkg.removeSuffix(".full"), true) }
        assertThrows(IllegalStateException::class.java) { full.copy(play = true).verifyCandidate(candidate(), pkg) }
    }

    @Test fun exactStreamPassesEvenWithoutContentLength() {
        expected.checkLength(-1)
        expected.checkLength(data.size.toLong())
        val out = ByteArrayOutputStream()
        var progress = 0f
        Downloader.copy(data.inputStream(), out, -1, expected) { progress = it }
        assertArrayEquals(data, out.toByteArray())
        assertEquals(1f, progress, 0f)
    }

    @Test fun truncatedGrowingAndReplacedStreamFailBeforeReview() {
        assertThrows(IOException::class.java) { expected.checkLength(65538) }
        for (bad in listOf(data.dropLast(1).toByteArray(), data + 1.toByte(), data.clone().also { it[123] = 0 })) {
            val out = ByteArrayOutputStream()
            assertThrows(IOException::class.java) { Downloader.copy(bad.inputStream(), out, -1, expected) {} }
            assertTrue(out.size() <= data.size)
        }
    }

    @Test fun otherDownloadsStillAcceptUnknownLengthWithoutAReleaseContract() {
        val out = ByteArrayOutputStream()
        Downloader.copy(data.inputStream(), out, -1, null) {}
        assertArrayEquals(data, out.toByteArray())
    }

    @Test fun reviewedHigherCodeAndEqualCurrentSignersPassWithTestKeyCaution() {
        val c = candidate()
        release().verifyCandidate(c, pkg)
        val testKey = c.copy(publicTestSigner = true)
        release().verifyCandidate(testKey, pkg)
        assertEquals(ApkCheck.Prompt.CHECK_SIGNERS, testKey.prompt)
    }

    @Test fun formerRotatedPartialUnrelatedAndUnknownSignersAreNotAnExactMatch() {
        val c = candidate()
        for (relation in SignerRelation.values().filter { it != SignerRelation.SAME }) {
            assertThrows(IllegalStateException::class.java) {
                release().verifyCandidate(c.copy(signerRelation = relation), pkg)
            }
        }
    }

    @Test fun packageVersionBaselineAndReviewMustAgree() {
        val c = candidate()
        for (bad in listOf(c.copy(packageName = "other"), c.copy(newVersionName = "1.5.0-test.3"),
            c.copy(installedVersionCode = null), c.copy(newVersionCode = 18), c.copy(newVersionCode = 17),
            c.copy(review = null), c.copy(problems = listOf("Blocked")))) {
            assertThrows(IllegalStateException::class.java) { release().verifyCandidate(bad, pkg) }
        }
    }

    @Test fun inspectedSnapshotMustContainExactlyTheSelectedFile() {
        val changed = temp.newFile().apply { writeBytes(data.clone().also { it[1] = 0 }) }
        val good = temp.newFile().apply { writeBytes(data) }
        assertThrows(IllegalStateException::class.java) { release().verifyCandidate(candidate(changed), pkg) }
        assertThrows(IllegalStateException::class.java) { release().verifyCandidate(candidate(good, changed), pkg) }
        assertThrows(IllegalStateException::class.java) { release().copy(bytes = 1024).verifyCandidate(candidate(good), pkg) }
    }

    @Test fun selectedBytesCannotChangeAfterReviewEvenAtTheSameLength() {
        val check = candidate()
        release().verifyCandidate(check, pkg)
        val file = check.files.single()
        val reviewed = check.requireReview()
        val changed = data.clone().apply { this[lastIndex] = (last().toInt() xor 1).toByte() }
        file.writeBytes(changed)
        var discarded = false
        var committed = false
        assertThrows(IllegalStateException::class.java) {
            finishPending({ discarded = true }) {
                reviewed.stage({ old }, { _, _ -> ByteArrayOutputStream() })
                committed = true
            }
        }
        assertTrue(discarded)
        assertFalse(committed)
    }

    @Test fun rotatingTheInstalledSignerDuringStagingDiscardsThePendingUpdate() {
        val check = candidate()
        release().verifyCandidate(check, pkg)
        val next = old.copy(current = setOf("C"), history = listOf("A", "B", "C"))
        var reads = 0
        var discarded = false
        var committed = false
        val out = ByteArrayOutputStream()
        assertThrows(IllegalStateException::class.java) {
            finishPending({ discarded = true }) {
                check.requireReview().stage({ if (++reads == 1) old else next }, { _, _ -> out })
                committed = true
            }
        }
        assertEquals(2, reads)
        assertArrayEquals(data, out.toByteArray())
        assertTrue(discarded)
        assertFalse(committed)
    }

    @Test fun matchingPairCanStageTheReviewedBytesWhenThePhoneIsUnchanged() {
        val check = candidate()
        release().verifyCandidate(check, pkg)
        val out = ByteArrayOutputStream()
        check.requireReview().stage({ old }, { _, _ -> out })
        assertArrayEquals(data, out.toByteArray())
    }
}
