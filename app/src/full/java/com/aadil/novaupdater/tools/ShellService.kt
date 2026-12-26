package com.aadil.novaupdater.tools

import androidx.annotation.Keep
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's process with shell (ADB-level) permissions. It only runs the
 * package and role commands that Turbo Enhancer's tools build; see ShellBridge.ALLOWED.
 */
class ShellService : IShellService.Stub {

    @Keep
    constructor() : super()

    override fun destroy() {
        exitProcess(0)
    }

    override fun run(command: String): String {
        if (ShellBridge.ALLOWED.none { command.startsWith(it) }) return "ERROR: command not allowed"
        val p = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().use { it.readText() }
        val code = p.waitFor()
        return if (code == 0) out.ifBlank { "OK" } else "ERROR($code): $out"
    }
}
