/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.test

import org.jetbrains.amper.system.info.OsFamily
import org.junit.jupiter.api.extension.AfterAllCallback
import org.junit.jupiter.api.extension.AfterEachCallback
import org.junit.jupiter.api.extension.BeforeAllCallback
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.Extension
import org.junit.jupiter.api.extension.ExtensionContext
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.DosFileAttributeView
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.isRegularFile
import kotlin.io.path.walk

class TempDirExtension : Extension, BeforeEachCallback, AfterEachCallback {
    private val pathRef = AtomicReference<Path>(null)

    val path: Path
        get() = pathRef.get()!!

    override fun beforeEach(context: ExtensionContext) {
        pathRef.set(createTempDirectory(Dirs.tempDir, "test-dir"))
    }

    override fun afterEach(context: ExtensionContext) {
        val current = pathRef.getAndSet(null)!!
        current.deleteWithDiagnostics()
    }
}

class TempDirTestClassExtension : Extension, BeforeAllCallback, AfterAllCallback {
    private val pathRef = AtomicReference<Path>(null)

    val path
        get() = pathRef.get()!!

    override fun beforeAll(context: ExtensionContext) {
        pathRef.set(createTempDirectory(Dirs.tempDir, "test-dir"))
    }

    override fun afterAll(context: ExtensionContext) {
        val current = pathRef.getAndSet(null)!!
        current.deleteWithDiagnostics()
    }
}

/**
 * Delete recursively with retries, and write a proper report if something goes wrong.
 */
fun Path.deleteWithDiagnostics() {
    try {
        // On Windows, directory locks might not be released instantly, so we allow some extra time
        deleteRecursivelyWithRetries()
    } catch (e: IOException) {
        if (OsFamily.current.isWindows) {
            // Some tools (e.g., Git) create read-only files (like .git/objects/*) that cannot be deleted
            // without first clearing the read-only attribute. Retrying won't help for these files.
            makeAllFilesWritable(this)
            deleteRecursivelyWithRetries()
            return
        }
        throw e
    }
}

/**
 * Attempts to delete this directory, and retries multiple times in case of [IOException].
 * This is useful on Windows because files may stay inaccessible for a little bit after releasing a lock.
 *
 * If the error persists, it is rethrown. Partial deletion may have happened in this case.
 * All deletion errors can be found as suppressed exceptions of the thrown [IOException].
 */
private fun Path.deleteRecursivelyWithRetries() {
    var lastException: IOException? = null
    repeat(100) {
        try {
            deleteRecursively()
            return
        } catch (e: IOException) {
            lastException = e
        }
        Thread.sleep(100)
    }
    throw lastException ?: error("The retry loop has ended but we have no exception")
}

/**
 * Clears the read-only attribute on all regular files under [path].
 * Some tools (e.g., Git) create read-only files that cannot be deleted without this step.
 */
private fun makeAllFilesWritable(path: Path) {
    path.walk().filter { it.isRegularFile() }.forEach { file ->
        val dosView = Files.getFileAttributeView(file, DosFileAttributeView::class.java)
        dosView?.setReadOnly(false)
    }
}
