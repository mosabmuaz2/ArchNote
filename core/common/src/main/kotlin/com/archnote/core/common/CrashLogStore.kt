package com.archnote.core.common

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Lightweight local crash log recorder (`filesDir/last_crash.txt`) with zero cloud/network
 * dependencies. Chains cleanly to the platform's default uncaught exception handler.
 */
object CrashLogStore {
    const val LAST_CRASH_FILE_NAME: String = "last_crash.txt"
    private const val MAX_LOG_CHARS: Int = 32_768

    @Volatile
    private var installed: Boolean = false

    fun crashFile(filesDir: File): File = File(filesDir, LAST_CRASH_FILE_NAME)

    fun install(
        filesDir: File,
        appVersion: String,
        deviceInfo: String,
    ) {
        if (installed) return
        synchronized(this) {
            if (installed) return
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    recordThrowable(
                        filesDir = filesDir,
                        threadName = thread.name,
                        throwable = throwable,
                        appVersion = appVersion,
                        deviceInfo = deviceInfo,
                    )
                }
                previous?.uncaughtException(thread, throwable)
            }
            installed = true
        }
    }

    fun recordThrowable(
        filesDir: File,
        threadName: String,
        throwable: Throwable,
        appVersion: String,
        deviceInfo: String,
        epochMillis: Long = System.currentTimeMillis(),
    ): File? = runCatching {
        if (!filesDir.exists()) filesDir.mkdirs()
        val target = crashFile(filesDir)
        val ts = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z", Locale.ROOT)
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(epochMillis))
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val report = buildString {
            appendLine("ArchNote Crash Report")
            appendLine("Version: $appVersion")
            appendLine("Timestamp: $ts")
            appendLine("Device: $deviceInfo")
            appendLine("Thread: $threadName")
            appendLine("---")
            append(sw.toString())
        }.take(MAX_LOG_CHARS)
        target.writeText(report, Charsets.UTF_8)
        target
    }.getOrNull()

    fun readLastCrash(filesDir: File): String? = runCatching {
        val file = crashFile(filesDir)
        if (!file.exists() || !file.isFile) return@runCatching null
        file.readText(Charsets.UTF_8).takeIf { it.isNotBlank() }
    }.getOrNull()

    fun clearLastCrash(filesDir: File): Boolean = runCatching {
        val file = crashFile(filesDir)
        !file.exists() || file.delete()
    }.getOrDefault(false)
}
