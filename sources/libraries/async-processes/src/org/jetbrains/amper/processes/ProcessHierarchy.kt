/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.processes

import org.slf4j.LoggerFactory
import java.io.IOException
import java.util.concurrent.CompletableFuture
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private val logger = LoggerFactory.getLogger("ProcessHierarchy")

private val osName = System.getProperty("os.name")
private val isWindows = osName.startsWith("Windows")
private val isLinux = osName == "Linux"

private val MaxTimeToSuspend = 1.seconds
private val PollingInterval = 5.milliseconds
private const val PollsPerZombieCheck = 20

private enum class ProcessState { Running, Suspended, Ended }

internal fun Process.destroyHierarchy(timeSource: TimeSource): Set<ProcessHandle> {
    val root = toHandle()
    return [root].endHierarchies(timeSource) { hierarchy ->
        (hierarchy - root).forEach { it.destroy() }
        destroy()
    }
}

internal fun Set<ProcessHandle>.destroyHierarchiesForcibly(timeSource: TimeSource) {
    endHierarchies(timeSource) { hierarchy -> hierarchy.forEach { it.destroyForcibly() } }
}

internal fun Set<ProcessHandle>.awaitTermination(timeout: Duration, timeSource: TimeSource): Boolean =
    pollUntil(timeout, timeSource) { poll ->
        none { it.isAlive } || (poll % PollsPerZombieCheck == 0 && all { it.state() == ProcessState.Ended })
    }

private fun Collection<ProcessHandle>.endHierarchies(
    timeSource: TimeSource,
    end: (Set<ProcessHandle>) -> Unit,
): Set<ProcessHandle> {
    if (none { it.isAlive }) return []
    return uninterruptibly {
        if (isWindows) {
            flatMapTo(mutableSetOf()) { [it] + it.descendants().toList() }.also(end)
        } else {
            endWhileSuspended(timeSource, end)
        }
    }
}

private fun Collection<ProcessHandle>.endWhileSuspended(
    timeSource: TimeSource,
    end: (Set<ProcessHandle>) -> Unit,
): Set<ProcessHandle> {
    val hierarchy = mutableSetOf<ProcessHandle>()
    try {
        suspendSoNoChildCanStart(hierarchy, timeSource)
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
    timeSource: TimeSource,
) {
    val parents = filter { it !in hierarchy && it.state() != ProcessState.Ended }
    if (parents.isEmpty()) return
    hierarchy += parents
    parents.trySendSignal("STOP")
    if (!pollUntil(MaxTimeToSuspend, timeSource) { parents.none { it.state() == ProcessState.Running } }) {
        logger.warn("Cannot suspend all of the processes ${parents.pids()}, a child they start now may keep running")
    }
    parents.flatMap { it.children().toList() }.suspendSoNoChildCanStart(hierarchy, timeSource)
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
    Path("/proc/${pid()}/task").listDirectoryEntries().map { thread ->
        (thread / "stat").readText().substringAfterLast(") ")
    }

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
