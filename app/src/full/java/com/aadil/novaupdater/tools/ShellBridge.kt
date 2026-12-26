package com.aadil.novaupdater.tools

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import kotlinx.coroutines.suspendCancellableCoroutine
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
    )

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

    suspend fun run(context: Context, command: String): Result<String> = runCatching {
        require(ALLOWED.any { command.startsWith(it) }) { "Command not allowed" }
        require(hasPermission()) { "Shizuku permission not granted" }
        val out = bind(context).run(command)
        check(!out.startsWith("ERROR")) { out }
        out
    }
}
