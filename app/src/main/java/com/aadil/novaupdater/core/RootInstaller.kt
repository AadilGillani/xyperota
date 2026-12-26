package com.aadil.novaupdater.core

import java.io.File

/**
 * Optional installer for rooted phones. It only appears when a working `su` is found,
 * and it is used only when the user picks it. It runs Android's own `pm install`,
 * so signature and downgrade rules still apply. Nothing here disables any protection.
 */
object RootInstaller {

    private val SU_PATHS = listOf(
        "/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su",
        "/debug_ramdisk/su", "/data/adb/ksu/bin/su", "/data/adb/ap/bin/su",
    )

    /** Quick check that doesn't prompt: is there an su binary at all? */
    fun suPresent(): Boolean = SU_PATHS.any { File(it).exists() }

    /** Asks for root (the root manager may show a prompt) and returns true if granted. */
    fun hasRoot(): Boolean = runCatching { run("id").let { it.first == 0 && it.second.contains("uid=0") } }
        .getOrDefault(false)

    /** Installs one or more APK parts with `pm install-create/write/commit`. */
    fun install(check: ApkCheck): Result<String> = runCatching {
        val total = check.files.sumOf { it.length() }
        val (c1, out1) = run("pm install-create -r -S $total")
        require(c1 == 0) { "Couldn't start install: $out1" }
        val session = Regex("""\[(\d+)]""").find(out1)?.groupValues?.get(1)
            ?: throw IllegalStateException("No install session: $out1")
        check.files.forEachIndexed { i, f ->
            val (c, o) = run("cat '${f.absolutePath}' | pm install-write -S ${f.length()} $session part$i.apk -")
            if (c != 0) {
                run("pm install-abandon $session")
                throw IllegalStateException("Write failed: $o")
            }
        }
        val (c3, out3) = run("pm install-commit $session")
        require(c3 == 0 && out3.contains("Success")) { out3.ifBlank { "Install failed" } }
        out3.trim()
    }

    private fun run(cmd: String): Pair<Int, String> {
        val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().use { it.readText() }
        return p.waitFor() to out
    }
}
