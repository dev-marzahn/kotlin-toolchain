package org.jetbrains.amper.cli.runtime

import org.jetbrains.amper.cli.lazyload.distributionRoot
import org.jetbrains.amper.system.info.OsFamily
import java.net.URI
import java.nio.file.FileSystemAlreadyExistsException
import java.nio.file.FileSystems
import java.nio.file.Path
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.pathString

private val isNativeExecutable: Boolean = System.getProperty("org.graalvm.nativeimage.imagecode") == "runtime"

internal class JvmRuntimeRequiredException(reason: String) : RuntimeException("The JVM runtime is required: $reason")

internal fun requireJvmRuntime(reason: String) {
    if (isNativeExecutable) throw JvmRuntimeRequiredException(reason)
}

internal fun openEmbeddedResourcesAsFiles() {
    if (!isNativeExecutable) return
    try {
        val _ = FileSystems.newFileSystem(URI("resource:/"), emptyMap<String, Any>())
    } catch (_: FileSystemAlreadyExistsException) {
        return
    }
}

internal fun rerunOnJvmRuntime(args: List<String>, logsDirOfThisRun: Path?): Int {
    logsDirOfThisRun?.deleteRecursively()
    val launcher = distributionRoot / "bin" / "launcher.sh"
    val command = listOf("/bin/sh", launcher.pathString) + args
    val environment = mapOf("KOTLIN_CLI_RUNTIME" to "jvm")
    if (!OsFamily.current.isWindows) replaceCurrentProcess(command, environment)
    return runChildProcess(command, environment)
}

private fun runChildProcess(command: List<String>, environment: Map<String, String>): Int {
    val process = ProcessBuilder(command)
        .inheritIO()
        .apply { environment().putAll(environment) }
        .start()
    return process.waitFor()
}
