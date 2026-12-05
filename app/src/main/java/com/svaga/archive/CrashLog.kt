package com.svaga.archive

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

object CrashLog {
    private const val FILE = "crash.txt"

    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                File(context.filesDir, FILE).writeText(sw.toString())
            } catch (_: Throwable) {
                // never fail while reporting a failure
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? {
        val f = File(context.filesDir, FILE)
        return if (f.exists()) f.readText().take(3000) else null
    }

    /** The closed crash stays as "last_crash.txt" so a bug report can carry it. */
    fun clear(context: Context) {
        val f = File(context.filesDir, FILE)
        if (f.exists()) f.renameTo(File(context.filesDir, "last_crash.txt"))
    }

    fun last(context: Context): String? {
        val f = File(context.filesDir, "last_crash.txt")
        return if (f.exists()) f.readText().take(3000) else null
    }
}
