package com.aadil.novaupdater.tools

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku
import kotlin.coroutines.resume

/** Shizuku bridge (GitHub edition). Every command still needs your tap in the app first. */
object ShellBridge {

    const val SUPPORTED = true

    /** Only these command prefixes may run. */
    val ALLOWED = listOf(
        "pm disable-user --user 0 ",
        "pm enable --user 0 ",
        "cmd package install-existing --user 0 ",
        "cmd role add-role-holder --user 0 android.app.role.DIALER ",
        "cmd power set-mode ",
    )

    /** Exact command shapes added in build 7 (notification fixer, system app rollback, auto-start). */
    private val PKG = "[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+"
    val ALLOWED_EXACT = listOf(
        Regex("cmd deviceidle whitelist [+-]$PKG"),
        Regex("cmd appops (set $PKG RUN_ANY_IN_BACKGROUND (allow|default|ignore)|get $PKG RUN_ANY_IN_BACKGROUND)"),
        Regex("am (set-standby-bucket $PKG (active|working_set|frequent|rare|restricted)|get-standby-bucket $PKG)"),
        Regex("cmd package uninstall-system-updates $PKG"),
        Regex("pm grant com\\.aadil\\.turboenhancer\\.full android\\.permission\\.WRITE_SECURE_SETTINGS"),
        // Read-only battery health (0.9.1): the battery's own health and capacity figures.
        Regex("cat /sys/class/power_supply/(battery|bms)/(soh|charge_full|charge_full_design|cycle_count)"),
        Regex("dumpsys battery"),
    )

    fun allowed(command: String) = ALLOWED.any { command.startsWith(it) } || ALLOWED_EXACT.any { it.matches(command) }

    private const val REQUEST_CODE = 4711
    private var service: IShellService? = null

    /** Shizuku is installed and running. */
    fun isRunning(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasPermission(): Boolean =
        isRunning() && runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)

    fun requestPermission(onResult: (Boolean) -> Unit) {
        if (!isRunning()) { onResult(false); return }
        if (hasPermission()) { onResult(true); return }
        val listener = object : Shizuku.OnRequestPermissionResultListener {
            override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                if (requestCode != REQUEST_CODE) return
                Shizuku.removeRequestPermissionResultListener(this)
                onResult(grantResult == PackageManager.PERMISSION_GRANTED)
            }
        }
        Shizuku.addRequestPermissionResultListener(listener)
        Shizuku.requestPermission(REQUEST_CODE)
    }

    private suspend fun bind(context: Context): IShellService {
        service?.let { if (it.asBinder().pingBinder()) return it }
        val args = Shizuku.UserServiceArgs(ComponentName(context.packageName, ShellService::class.java.name))
            .daemon(false)
            .processNameSuffix("shell")
            .debuggable(false)
            .version(1)
        return withTimeout(10_000) {
            suspendCancellableCoroutine { cont ->
                val conn = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        val s = IShellService.Stub.asInterface(binder)
                        service = s
                        if (cont.isActive) cont.resume(s)
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        service = null
                    }
                }
                Shizuku.bindUserService(args, conn)
            }
        }
    }

    /** Runs an allow-listed command through Shizuku if you allowed it, otherwise through the ADB mode. */
    suspend fun run(context: Context, command: String): Result<String> = runCatching {
        require(allowed(command)) { "Command not allowed" }
        val out = when {
            hasPermission() -> bind(context).run(command)
            adbConnected(context) -> adbRun(context, command)
            else -> error("Turn on Shizuku or connect the ADB mode first")
        }
        check(!out.startsWith("ERROR") && !out.contains("Exception", ignoreCase = false)) { out.take(300) }
        out
    }

    // ---------- Wireless ADB mode ----------

    const val ADB_SUPPORTED = true

    fun adbConnected(context: Context): Boolean =
        runCatching { AdbBridge.get(context).isConnected }.getOrDefault(false)

    /** Pairs with Wireless debugging using the 6-digit code and the pairing port it shows. */
    suspend fun adbPair(context: Context, port: Int, code: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            check(AdbBridge.get(context).pair("127.0.0.1", port, code.trim())) { "Pairing failed. Check the code and port." }
        }
    }

    /** Connects to Wireless debugging. With no port it finds the port by itself (Android 11+). */
    suspend fun adbConnect(context: Context, port: Int?): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val m = AdbBridge.get(context)
            val ok = if (port != null) m.connect("127.0.0.1", port) else m.autoConnect(context, 10_000)
            check(ok) { "Couldn't connect. Make sure Wireless debugging is on and you paired first." }
        }
    }

    fun adbDisconnect(context: Context) {
        runCatching { AdbBridge.get(context).disconnect() }
    }

    private fun adbRun(context: Context, command: String): String {
        val stream = AdbBridge.get(context).openStream("shell:$command")
        val text = stream.openInputStream().bufferedReader().use { it.readText() }
        runCatching { stream.close() }
        return text
    }
}
