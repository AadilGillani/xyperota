package com.aadil.novaupdater.tools

import android.content.Context

/** The Play edition has no Shizuku tools. */
object ShellBridge {
    const val SUPPORTED = false
    fun isRunning(): Boolean = false
    fun hasPermission(): Boolean = false
    fun requestPermission(onResult: (Boolean) -> Unit) = onResult(false)
    suspend fun run(context: Context, command: String): Result<String> =
        Result.failure(UnsupportedOperationException("Not available in this edition"))
}
