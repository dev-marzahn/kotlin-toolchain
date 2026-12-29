package org.jetbrains.amper.cli.runtime

import org.jetbrains.amper.cli.lazyload.distributionRoot
import kotlin.io.path.div
import kotlin.io.path.pathString

private val isNativeExecutable: Boolean = System.getProperty("org.graalvm.nativeimage.imagecode") == "runtime"

internal class JvmRuntimeRequiredException(reason: String) : RuntimeException("The JVM runtime is required: $reason")

internal fun requireJvmRuntime(reason: String) {
    if (isNativeExecutable) throw JvmRuntimeRequiredException(reason)
}

internal fun rerunOnJvmRuntime(args: List<String>): Int {
    val launcher = distributionRoot / "bin" / "launcher.sh"
    val process = ProcessBuilder(listOf("sh", launcher.pathString) + args)
        .inheritIO()
        .apply { environment()["KOTLIN_CLI_RUNTIME"] = "jvm" }
        .start()
    return process.waitFor()
}
