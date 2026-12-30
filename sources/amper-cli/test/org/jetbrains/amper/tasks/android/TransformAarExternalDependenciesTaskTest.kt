/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.DefaultTaskGraphExecutionUtils
import org.jetbrains.amper.engine.DependencyResultProvider
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.events.sink.NoopEventSink
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.maven.publish.PublicationCoordinatesOverrides
import org.jetbrains.amper.problems.reporting.NoopProblemReporter
import org.jetbrains.amper.tasks.ResolveExternalDependenciesTask
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.io.TempDir
import java.lang.reflect.Proxy
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.outputStream
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class TransformAarExternalDependenciesTaskTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `aar replaced at the same path is extracted again`() = runTestWithMdc {
        val aar = tempDir / "m2/com/example/lib/0.1.0/lib-0.1.0.aar"
        val resolved = ResolveExternalDependenciesTask.Result(
            compileClasspath = listOf(aar),
            runtimeClasspath = listOf(aar),
            coordinateOverridesForPublishing = PublicationCoordinatesOverrides(),
        )
        val externalDependencies = object : TaskDependency<ResolveExternalDependenciesTask.Result> {}
        val context = TaskGraphExecutionContext(
            NoopProblemReporter,
            NoopEventSink,
            DefaultTaskGraphExecutionUtils(),
            dependencyResultProvider = object : DependencyResultProvider {
                override fun <R : TaskResult> resultOf(dependency: TaskDependency<R>): R {
                    check(dependency === externalDependencies)
                    @Suppress("UNCHECKED_CAST")
                    return resolved as R
                }
            },
        )
        val task = TransformAarExternalDependenciesTask(
            taskName = TransformAarExternalDependenciesTask.Name(Compilation(testModule(), Platform.ANDROID)),
            incrementalCache = IncrementalCache(tempDir / "incremental-cache", codeVersion = "1"),
            externalDependencies = externalDependencies,
        )

        aar.createZipWithClassesJar("old classes")
        val _ = context(context) { task.run() }

        aar.createZipWithClassesJar("new classes, different size")
        val result = context(context) { task.run() }

        assertEquals(
            "new classes, different size",
            result.compileClasspath.distinct().single().readText(),
            "classes.jar extracted from the replaced AAR is still the old one",
        )
    }

    @Test
    fun `unchanged aar is not verified again`() = runTestWithMdc {
        val aar = tempDir / "lib-0.1.0.aar"
        aar.createZipWithClassesJar("classes")
        extractAars(listOf(aar))
        val extractionFlag = tempDir / "lib-0.1.0.aar.flag"
        extractionFlag.deleteExisting()

        val libraries = extractAars(listOf(aar))

        assertFalse(extractionFlag.exists(), "the archive was hashed although it did not change")
        assertEquals("classes", libraries.single().classesJars.single().readText())
    }

    @Test
    fun `deleted extraction directory is restored`() = runTestWithMdc {
        val aar = tempDir / "lib-0.1.0.aar"
        aar.createZipWithClassesJar("classes")
        extractAars(listOf(aar)).single().directory.deleteRecursively()

        assertEquals("classes", extractAars(listOf(aar)).single().classesJars.single().readText())
    }

    private fun Path.createZipWithClassesJar(content: String) {
        createParentDirectories()
        ZipOutputStream(outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("classes.jar"))
            zip.write(content.toByteArray())
            zip.closeEntry()
        }
    }

    private fun testModule(): AmperModule =
        Proxy.newProxyInstance(AmperModule::class.java.classLoader, arrayOf(AmperModule::class.java)) { _, method, _ ->
            if (method.name == "getUserReadableName") "sample" else error("Unexpected call: ${method.name}")
        } as AmperModule
}
