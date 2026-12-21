package com.vldrzh.musicore.sorting

import java.io.IOException
import kotlinx.coroutines.delay

/** Runs [block], trying again, with longer waits, when it fails with trouble that may pass by itself. */
suspend fun <T> retrying(delayMs: Long, attempts: Int = 3, block: suspend () -> T): T {
    var attempt = 1
    while (true) {
        try {
            return block()
        } catch (e: IOException) {
            val mayPass = (e as? ModelException)?.retry ?: true
            if (!mayPass || attempt == attempts) throw e
            delay(delayMs * attempt)
            attempt++
        }
    }
}
