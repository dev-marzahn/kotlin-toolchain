package org.jetbrains.amper.cli.runtime

import org.jetbrains.amper.cli.lazyload.distributionRoot
import org.jetbrains.amper.cli.telemetry.TelemetryEnvironment
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.system.info.OsFamily
import org.jetbrains.amper.wrapper.executablesFolder
import org.jetbrains.amper.wrapper.launcherScript
import java.nio.file.Path
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.pathString

internal const val CODE_LOADED_AT_RUN_TIME = "code is loaded at run time"

private const val runtimeVariable = "KOTLIN_CLI_RUNTIME"

private val isNativeExecutable: Boolean = System.getProperty("org.graalvm.nativeimage.imagecode") == "runtime"

internal class JvmRuntimeRequiredException(reason: String) : RuntimeException("The JVM runtime is required: $reason")

internal fun requireJvmRuntime(reason: String) {
    if (!isNativeExecutable) return
    failIfJvmIsForbidden(reason)
    System.err.println("Going on with the JVM, which is needed: $reason")
    throw JvmRuntimeRequiredException(reason)
}

internal fun fallBackToJvmCompiler(reason: String): Nothing? {
    failIfJvmIsForbidden(reason)
    return null
}

internal fun failIfJvmIsForbidden(reason: String) {
    if (System.getenv(runtimeVariable) == "native") {
        userReadableError("$runtimeVariable=native forbids the JVM, which is needed: $reason")
    }
}

internal fun rerunOnJvmRuntime(args: List<String>, logsDirOfThisRun: Path?): Int {
    logsDirOfThisRun?.deleteRecursively()
    val launcher = distributionRoot / executablesFolder / launcherScript
    val command = listOf("/bin/sh", launcher.pathString) + args
    val environment = mapOf(runtimeVariable to "jvm")
    if (!OsFamily.current.isWindows) {
        TelemetryEnvironment.deleteTraces()
        replaceCurrentProcess(command, environment)
    }
    return runChildProcess(command, environment)
}

private fun runChildProcess(command: List<String>, environment: Map<String, String>): Int {
    val process = ProcessBuilder(command)
        .inheritIO()
        .apply { environment().putAll(environment) }
        .start()
    return process.waitFor()
}
