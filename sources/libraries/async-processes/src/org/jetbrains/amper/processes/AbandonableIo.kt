package org.jetbrains.amper.processes

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream

internal suspend fun abandoningBlockedIoOnCancellation(io: suspend () -> Unit) {
    val abandonable = CoroutineScope(currentCoroutineContext().minusKey(Job)).async { io() }
    try {
        abandonable.await()
    } catch (e: CancellationException) {
        abandonable.cancel()
        throw e
    }
}

internal suspend fun InputStream.consumeLinesAbandoningBlockedReadOnCancellation(onEachLine: (String) -> Unit) {
    val lineInProgress = Mutex()
    try {
        abandoningBlockedIoOnCancellation {
            consumeLinesBlockingCancellable { line ->
                lineInProgress.withLock {
                    currentCoroutineContext().ensureActive()
                    onEachLine(line)
                }
            }
        }
    } catch (e: CancellationException) {
        withContext(NonCancellable) { lineInProgress.withLock {} }
        throw e
    }
}
