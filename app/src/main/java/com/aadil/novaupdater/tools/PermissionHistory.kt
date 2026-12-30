package com.aadil.novaupdater.tools

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import com.aadil.novaupdater.core.AppScanner
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption

/** One observation of the audit permissions. The timestamp is the scan time. */
internal data class PermissionSample(
    val observed: Long,
    val firstInstall: Long,
    val versionCode: Long,
    val grants: Map<String, Boolean>,
) {
    fun comparableWith(previous: PermissionSample?): Boolean =
        firstInstall > 0 && firstInstall == previous?.firstInstall

    fun changesFrom(previous: PermissionSample?): List<String> {
        if (previous == null || !comparableWith(previous)) return emptyList()
        return (previous.grants.keys + grants.keys).filter { previous.grants[it] != grants[it] }.sorted()
    }
}

/** Missing flags on a declared permission must never look like a lost grant. */
internal fun auditGrants(names: Array<out String>?, flags: IntArray?): Map<String, Boolean> {
    if (names == null && flags == null) return emptyMap()
    require(names != null && flags != null && names.size == flags.size)
    val result = sortedMapOf<String, Boolean>()
    names.forEachIndexed { i, name ->
        if (name in PermissionAudit.trackedPermissions) {
            require(name !in result)
            result[name] = flags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0
        }
    }
    return result
}

@Suppress("DEPRECATION")
internal fun observePermissions(pm: PackageManager, pkg: String): PermissionSample {
    val info = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
    require(info.packageName == pkg)
    return PermissionSample(System.currentTimeMillis(), info.firstInstallTime, AppScanner.longVersionCode(info),
        auditGrants(info.requestedPermissions, info.requestedPermissionsFlags))
}

/** Private, user-triggered observations. Separate from version snapshots and exports. */
internal object PermissionHistory {
    private const val LIMIT = 5
    private const val FORMAT = 1

    private fun path(root: File, pkg: String): File {
        require(pkg.length in 1..240 && pkg.matches(Regex("[a-zA-Z0-9_]+(?:\\.[a-zA-Z0-9_]+)*")))
        return File(File(root, "permission-history"), "$pkg.bin")
    }

    @Synchronized fun read(root: File, pkg: String): List<PermissionSample> {
        val file = path(root, pkg)
        val stream = try {
            Files.newInputStream(file.toPath())
        } catch (_: NoSuchFileException) {
            return emptyList()
        }
        return DataInputStream(stream.buffered()).use { input ->
            require(input.readInt() == FORMAT && input.readUTF() == pkg)
            val count = input.readInt()
            require(count in 1..LIMIT)
            val samples = List(count) {
                val time = input.readLong()
                val install = input.readLong()
                val version = input.readLong()
                val size = input.readInt()
                require(size in 0..PermissionAudit.trackedPermissions.size)
                val grants = sortedMapOf<String, Boolean>()
                repeat(size) {
                    val name = input.readUTF()
                    val state = input.readUnsignedByte()
                    require(name in PermissionAudit.trackedPermissions && name !in grants && state in 0..1)
                    grants[name] = state == 1
                }
                PermissionSample(time, install, version, grants)
            }
            require(input.read() == -1)
            samples
        }
    }

    @Synchronized fun capture(root: File, pkg: String, observe: () -> PermissionSample): List<PermissionSample> {
        val previous = read(root, pkg)
        val sample = observe()
        require(sample.grants.keys.all { it in PermissionAudit.trackedPermissions })
        val samples = (listOf(sample) + previous).take(LIMIT)
        val file = path(root, pkg).toPath()
        Files.createDirectories(file.parent)
        val temp = Files.createTempFile(file.parent, "scan-", ".tmp")
        try {
            DataOutputStream(Files.newOutputStream(temp).buffered()).use { out ->
                out.writeInt(FORMAT)
                out.writeUTF(pkg)
                out.writeInt(samples.size)
                for (row in samples) {
                    out.writeLong(row.observed)
                    out.writeLong(row.firstInstall)
                    out.writeLong(row.versionCode)
                    out.writeInt(row.grants.size)
                    for ((name, granted) in row.grants) {
                        out.writeUTF(name)
                        out.writeBoolean(granted)
                    }
                }
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
        return samples
    }

    @Synchronized fun clear(root: File, pkg: String) {
        Files.deleteIfExists(path(root, pkg).toPath())
    }
}
