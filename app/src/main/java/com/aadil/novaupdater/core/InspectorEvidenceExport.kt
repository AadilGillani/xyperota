package com.aadil.novaupdater.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.OutputStream

/** User-selected local export. No URI/path, private key, raw manifest, archive content or device identifier. */
object InspectorEvidenceExport {
    private fun value(v: Any?): Any = v ?: JSONObject.NULL
    private fun component(c: ManifestComponent): JSONObject = JSONObject()
        .put("name", c.name).put("kind", c.kind.name).put("exported", c.exported).put("enabledFlag", c.enabled)
        .put("process", value(c.processName)).put("permission", value(c.permission)).put("authority", value(c.authority))
        .put("readPermission", value(c.readPermission)).put("writePermission", value(c.writePermission))
        .put("uriGrantFlag", value(c.grantsUris)).put("directBootAware", value(c.directBootAware)).put("splitName", value(c.splitName))

    fun toJson(report: InspectorReport): String {
        val a = report.analysis
        val out = JSONObject()
            .put("schemaVersion", 1)
            .put("source", if (report.picked == null) "VISIBLE_INSTALLED_PACKAGE" else "USER_SELECTED_APK")
            .put("packageName", a.packageName).put("versionName", a.versionName).put("versionCode", a.versionCode)
            .put("targetSdk", value(a.targetSdk)).put("minSdk", value(a.minSdk)).put("totalBytes", report.totalBytes)
            .put("fileSha256", value(report.picked?.fileSha256))
            .put("currentSignerSha256", JSONArray(report.certificates.currentSigners))
            .put("rotationHistorySha256", JSONArray(report.certificates.rotationHistory))
            .put("signerEvidenceUnknown", report.certificates.unknown)
            .put("trustVerified", false)
            .put("requestedPermissions", JSONArray(a.permissions.sorted()))
            .put("frameworkHints", JSONArray(a.frameworks.sorted()))
            .put("nativeLibraryNames", JSONArray(a.nativeLibs.sorted()))
            .put("publicCertificates", JSONArray(report.publicCertificates.map {
                JSONObject().put("role", it.role.name).put("sha256", it.sha256)
                    .put("subject", it.subject).put("issuer", it.issuer).put("serialHex", it.serialHex)
                    .put("notBeforeMillis", it.notBeforeMillis).put("notAfterMillis", it.notAfterMillis)
                    .put("keyAlgorithm", it.publicKeyAlgorithm).put("keyBits", value(it.publicKeyBits))
                    .put("certificateSignatureAlgorithm", it.signatureAlgorithm)
            }))
        report.manifestDetails?.let { m ->
            val d = JSONObject()
                .put("baseRevision", value(m.baseRevisionCode))
                .put("splitRevisions", JSONArray(m.splitRevisions.map { JSONObject().put("name", it.name).put("revision", value(it.revision)) }))
                .put("componentTotal", m.componentTotal)
                .put("components", JSONArray(m.components.map(::component)))
                .put("applicationFlags", JSONObject(m.applicationFlags.toMap()))
                .put("features", JSONArray(m.features.map {
                    JSONObject().put("name", it.name).put("required", it.required)
                        .put("requiredVersion", value(it.requiredVersion)).put("deviceSupport", it.deviceSupport.name)
                }))
                .put("declaredPermissions", JSONArray(m.declaredPermissions.map {
                    JSONObject().put("name", it.name).put("protection", it.protection)
                }))
                .put("metadataKeysOnly", JSONArray(m.metadataKeys))
                .put("resolvedSharedLibraryNames", JSONArray(m.resolvedSharedLibraryNames))
            // Export installed source package hints only, not URI, timestamps, device or account identifiers.
            m.sourceEvidence?.let { source ->
                d.put("installSource", JSONObject()
                    .put("installer", value(source.installer)).put("initiator", value(source.initiator))
                    .put("originatingPackage", value(source.originating)).put("reportedSource", value(source.source))
                    .put("updateOwner", value(source.updateOwner)))
            }
            out.put("manifest", d)
        }
        report.archiveInventory?.let { inventory ->
            out.put("archiveIndexedEntries", inventory.entries.size)
                .put("archivePartial", inventory.truncated)
                .put("archiveCategorySizes", JSONArray(inventory.categorySizes().entries.sortedBy { it.key }.map { (name, size) ->
                    JSONObject().put("category", name).put("count", size.count)
                        .put("uncompressedBytes", value(size.uncompressedBytes)).put("compressedBytes", value(size.compressedBytes))
                }))
        }
        return out.toString(2)
    }

    /** Only report success after the selected output stream closes without failure. */
    suspend fun save(text: () -> String, open: () -> OutputStream?): Unit = withContext(Dispatchers.IO) {
        val job = currentCoroutineContext()
        val built = text()
        job.ensureActive()
        val stream = open() ?: throw IOException("No document output stream")
        stream.bufferedWriter(Charsets.UTF_8).use { out ->
            var offset = 0
            while (offset < built.length) {
                job.ensureActive()
                val next = minOf(built.length, offset + 32 * 1024)
                out.write(built, offset, next - offset)
                offset = next
            }
        }
        job.ensureActive()
    }
}
