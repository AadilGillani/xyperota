package com.aadil.novaupdater.tools

import android.content.Context

/** The Play edition has no Shizuku tools. */
object ShellBridge {
    const val SUPPORTED = false
    fun isRunning(): Boolean = false
    fun hasPermission(): Boolean = false
    fun requestPermission(onResult: (Boolean) -> Unit) = onResult(false)
    const val ADB_SUPPORTED = false
    fun adbConnected(context: Context): Boolean = false
    suspend fun adbPair(context: Context, port: Int, code: String): Result<Unit> = Result.failure(UnsupportedOperationException())
    suspend fun adbConnect(context: Context, port: Int?): Result<Unit> = Result.failure(UnsupportedOperationException())
    fun adbDisconnect(context: Context) {}
    suspend fun run(context: Context, command: String): Result<String> =
        Result.failure(UnsupportedOperationException("Not available in this edition"))
}
