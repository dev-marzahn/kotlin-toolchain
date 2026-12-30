/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.processes

import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private val logger = LoggerFactory.getLogger("ProcessHierarchy")

private val osName = System.getProperty("os.name")
private val isWindows = osName.startsWith("Windows")
private val isLinux = osName == "Linux"

private val MaxTimeToSuspend = 1.seconds
private val MaxTimeToFinishChildStarts = 100.milliseconds
private val PollingInterval = 5.milliseconds
private const val PollsPerZombieCheck = 20

private const val TermSignalNumber = 15
private const val TermSignal = 1uL shl (TermSignalNumber - 1)

private val BusyStatesInPs = setOf('R', 'U')

private enum class ProcessState { Running, Suspended, Ended }

internal fun Process.destroyHierarchy(timeSource: TimeSource): Set<ProcessHandle> =
    [toHandle()].endHierarchies(suspendParents = { it.suspendOutsideTermBlocks(timeSource) }) { hierarchy ->
        hierarchy.forEach { it.destroy() }
    }

internal fun Set<ProcessHandle>.destroyHierarchiesForcibly(timeSource: TimeSource) {
    endHierarchies(suspendParents = { it.suspendAll(timeSource) }) { hierarchy ->
        hierarchy.forEach { it.destroyForcibly() }
    }
}

internal fun Set<ProcessHandle>.awaitTermination(timeout: Duration, timeSource: TimeSource): Boolean =
    pollUntil(timeout, timeSource) { poll ->
        none { it.isAlive } || (poll % PollsPerZombieCheck == 0 && all { it.state() == ProcessState.Ended })
    }

private fun Collection<ProcessHandle>.endHierarchies(
    suspendParents: (Collection<ProcessHandle>) -> Unit,
    end: (Set<ProcessHandle>) -> Unit,
): Set<ProcessHandle> {
    if (none { it.isAlive }) return []
    return uninterruptibly {
        if (isWindows) {
            flatMapTo(mutableSetOf()) { [it] + it.descendants().toList() }.also(end)
        } else {
            endWhileSuspended(suspendParents, end)
        }
    }
}

private fun Collection<ProcessHandle>.endWhileSuspended(
    suspendParents: (Collection<ProcessHandle>) -> Unit,
    end: (Set<ProcessHandle>) -> Unit,
): Set<ProcessHandle> {
    val hierarchy = mutableSetOf<ProcessHandle>()
    try {
        suspendSoNoChildCanStart(hierarchy, suspendParents)
    } finally {
        try {
            end(hierarchy)
        } finally {
            hierarchy.trySendSignal("CONT")
        }
    }
    return hierarchy
}

private fun Collection<ProcessHandle>.suspendSoNoChildCanStart(
    hierarchy: MutableSet<ProcessHandle>,
    suspendParents: (Collection<ProcessHandle>) -> Unit,
) {
    val parents = filter { it !in hierarchy && it.state() != ProcessState.Ended }
    if (parents.isEmpty()) return
    hierarchy += parents
    suspendParents(parents)
    parents.flatMap { it.children().toList() }.suspendSoNoChildCanStart(hierarchy, suspendParents)
}

private fun Collection<ProcessHandle>.suspendOutsideTermBlocks(timeSource: TimeSource) {
    if (isLinux) {
        suspendUntilNoneBlocksTerm(timeSource, deadline = timeSource.markNow() + MaxTimeToSuspend)
    } else {
        suspendAfterFinishingChildStarts(timeSource)
    }
}

private tailrec fun Collection<ProcessHandle>.suspendUntilNoneBlocksTerm(timeSource: TimeSource, deadline: TimeMark) {
    suspendAll(timeSource)
    val blockingTerm = filter { it.state() != ProcessState.Ended && it.blocksTerm() }
    if (blockingTerm.isEmpty() || deadline.hasPassedNow()) return
    blockingTerm.trySendSignal("CONT")
    blockingTerm.suspendUntilNoneBlocksTerm(timeSource, deadline)
}

private fun Collection<ProcessHandle>.suspendAfterFinishingChildStarts(timeSource: TimeSource) {
    suspendAll(timeSource)
    trySendSignal("CONT")
    val _ = pollUntil(MaxTimeToFinishChildStarts, timeSource) { none { it.isBusyInPs() } }
    suspendAll(timeSource)
}

private fun Collection<ProcessHandle>.suspendAll(timeSource: TimeSource) {
    trySendSignal("STOP")
    if (!pollUntil(MaxTimeToSuspend, timeSource) { none { it.state() == ProcessState.Running } }) {
        logger.warn("Cannot suspend all of the processes ${pids()}, a child they start now may keep running")
    }
}

private fun Collection<ProcessHandle>.trySendSignal(signal: String) {
    if (isEmpty()) return
    try {
        ProcessBuilder(["/bin/sh", "-c", "kill -$signal \"$@\"", "kill"] + pids())
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
            .waitFor()
    } catch (e: IOException) {
        logger.warn("Cannot send $signal to the processes ${pids()}", e)
    }
}

private fun Collection<ProcessHandle>.pids(): List<String> = map { "${it.pid()}" }

private fun ProcessHandle.state(): ProcessState {
    if (!isAlive) return ProcessState.Ended
    if (isWindows) return ProcessState.Running
    val states = try {
        if (isLinux) threadStatesFromProc() else [stateFromPs()]
    } catch (_: IOException) {
        return ProcessState.Running
    }
    return when {
        states.all { it.isZombie() } -> ProcessState.Ended
        states.all { it.isZombie() || it.startsWith("T") } -> ProcessState.Suspended
        else -> ProcessState.Running
    }
}

private fun String.isZombie(): Boolean = startsWith("Z")

private fun ProcessHandle.threadStatesFromProc(): List<String> =
    threadsInProc().map { thread -> (thread / "stat").readText().substringAfterLast(") ") }

private fun ProcessHandle.blocksTerm(): Boolean =
    try {
        threadsInProc().any { thread -> (thread / "status").blockedSignals() and TermSignal != 0uL }
    } catch (_: IOException) {
        false
    }

private fun ProcessHandle.isBusyInPs(): Boolean =
    try {
        stateFromPs().firstOrNull() in BusyStatesInPs
    } catch (_: IOException) {
        false
    }

private fun Path.blockedSignals(): ULong =
    readLines().first { it.startsWith("SigBlk:") }.substringAfter(':').trim().toULong(radix = 16)

private fun ProcessHandle.threadsInProc(): List<Path> = Path("/proc/${pid()}/task").listDirectoryEntries()

private fun ProcessHandle.stateFromPs(): String =
    ProcessBuilder("ps", "-o", "stat=", "-p", "${pid()}")
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start()
        .inputReader()
        .use { it.readText() }

private fun pollUntil(timeout: Duration, timeSource: TimeSource, condition: (poll: Int) -> Boolean): Boolean {
    val deadline = timeSource.markNow() + timeout
    var poll = 0
    while (!condition(poll++)) {
        if (deadline.hasPassedNow()) return false
        Thread.sleep(PollingInterval.inWholeMilliseconds)
    }
    return true
}

private fun <T> uninterruptibly(block: () -> T): T =
    CompletableFuture.supplyAsync(block) { task -> Thread(task, "Process hierarchy destroyer").start() }.join()
