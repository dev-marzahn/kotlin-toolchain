/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.cli.profiling

import one.profiler.AsyncProfiler
import org.jetbrains.amper.cli.runtime.requireJvmRuntime
import org.slf4j.LoggerFactory
import java.nio.file.Path
import kotlin.io.path.absolute
import kotlin.io.path.pathString

internal object Profiler {

    fun start(snapshotFile: Path) {
        requireJvmRuntime("the profiler can only profile a JVM")
        val snapshotFile = snapshotFile.absolute()
        val startCommand = "start,file=${snapshotFile.pathString},event=wall,interval=10ms,jfr,jfrsync=profile"
        logger.info("Starting async profiler with command: $startCommand")
        AsyncProfiler.getInstance().execute(startCommand)
        logger.info("Async profiler started, snapshot file: $snapshotFile")
    }

    private val logger = LoggerFactory.getLogger(javaClass)
}
