package com.example.util

import android.util.Log
import com.example.BuildConfig

/** Debug-only diagnostics: never emit supplied messages, exception text, payloads or stack traces. */
object SafeDiagnostics {
    private val safeTag = Regex("[A-Za-z0-9_]{1,32}")
    private val safeClass = Regex("[A-Za-z0-9_.$]{1,80}")

    fun d(tag: String, message: String, throwable: Throwable? = null): Int = emit(tag, throwable, Log::d)
    fun i(tag: String, message: String, throwable: Throwable? = null): Int = emit(tag, throwable, Log::i)
    fun v(tag: String, message: String, throwable: Throwable? = null): Int = emit(tag, throwable, Log::v)
    fun w(tag: String, message: String, throwable: Throwable? = null): Int = emit(tag, throwable, Log::w)
    fun e(tag: String, message: String, throwable: Throwable? = null): Int = emit(tag, throwable, Log::e)

    fun safeMessage(throwable: Throwable?, fallback: String): String = fallback

    fun diagnosticText(tag: String, throwable: Throwable? = null): String {
        val safe = if (safeTag.matches(tag)) tag else "LifeFresh"
        val type = throwable?.javaClass?.simpleName?.takeIf { safeClass.matches(it) }
        return if (type == null) "$safe: diagnostic event" else "$safe: $type"
    }

    private fun emit(tag: String, throwable: Throwable?, output: (String, String) -> Int): Int =
        if (!BuildConfig.DEBUG) 0 else output(if (safeTag.matches(tag)) tag else "LifeFresh", diagnosticText(tag, throwable))
}
