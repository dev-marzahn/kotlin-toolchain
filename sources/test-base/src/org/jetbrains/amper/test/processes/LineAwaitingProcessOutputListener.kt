/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.test.processes

import kotlinx.coroutines.CompletableDeferred
import org.jetbrains.amper.processes.ExitCode
import org.jetbrains.amper.processes.output.ProcessOutputListener
import java.util.concurrent.CopyOnWriteArrayList

class LineAwaitingProcessOutputListener(
    private val outputLineToWaitFor: (String) -> Boolean
) : ProcessOutputListener {
    private val waitedLine = CompletableDeferred<String>()
    private val printedLines = CopyOnWriteArrayList<String>()

    val outputLines: List<String>
        get() = printedLines.toList()

    override fun onStdoutLine(line: String, pid: Long) {
        printedLines += line
        if (!waitedLine.isCompleted && outputLineToWaitFor(line)) {
            waitedLine.complete(line)
        }
    }

    override fun onStderrLine(line: String, pid: Long) {
        printedLines += line
    }

    override fun onStreamsFlushed(exitCode: ExitCode, pid: Long) {
        waitedLine.completeExceptionally(
            IllegalStateException(
                "Process $pid ended with exit code $exitCode before it printed the awaited line. Its output:\n" +
                        printedLines.joinToString("\n")
            )
        )
    }

    suspend fun awaitLine() = waitedLine.await()
}