package com.bithead.shelter.services

/** Main-thread owner. Detach before stop so a late callback cannot finalize twice. */
internal class RecorderSession<T : Any>(
    private val stop: (T) -> Unit,
    private val release: (T) -> Unit
) {
    private var current: T? = null

    fun start(recorder: T, configure: T.() -> Unit) {
        check(current == null)
        current = recorder
        try {
            recorder.configure()
        } catch (error: Exception) {
            finish(abort = true)
            throw error
        }
    }

    fun owns(recorder: T) = current === recorder

    fun finish(abort: Boolean = false): Boolean {
        val recorder = current ?: return false
        current = null
        return try {
            !abort && runCatching { stop(recorder) }.isSuccess
        } finally {
            runCatching { release(recorder) }
        }
    }
}
