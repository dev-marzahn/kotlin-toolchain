package org.jetbrains.amper.wrapper

import java.io.File
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.io.path.writeText

private val variablesThatChangeTheRun: Set<String> =
    ["KOTLIN_CLI_RUNTIME", "KOTLIN_CLI_JAVA_OPTIONS", wrapperPathVariable, pinningScriptVariable]

internal class ScriptRun(val exitCode: Int, val output: String)

internal fun startKotlinScript(
    script: Path,
    workingDir: Path,
    system: String,
    downloadRoot: String,
    machineDir: Path,
    tools: Map<String, String> = emptyMap(),
    environment: Map<String, String> = emptyMap(),
): Process {
    val toolsDir = createTempDirectory(machineDir, "tools of $system")
    writeUname(toolsDir, system)
    tools.forEach { [name, commands] -> writeScript(toolsDir / name, commands) }

    val processBuilder = ProcessBuilder(script.pathString, "build")
        .directory(workingDir.toFile())
        .redirectErrorStream(true)
    processBuilder.environment() -= variablesThatChangeTheRun
    processBuilder.environment() += environment + mapOf(
        "KOTLIN_CLI_DOWNLOAD_ROOT" to downloadRoot,
        "KOTLIN_CLI_BOOTSTRAP_CACHE_DIR" to (machineDir / "cache").pathString,
        "PATH" to toolsDir.pathString + File.pathSeparator + System.getenv("PATH"),
    )
    return processBuilder.start()
}

internal fun Process.await(): ScriptRun {
    val output = inputStream.bufferedReader().readText().trim()
    return ScriptRun(waitFor(), output)
}

internal fun writeScript(script: Path, commands: String) {
    script.createParentDirectories().writeText("#!/bin/sh\n$commands\n")
    script.toFile().setExecutable(true)
}

internal fun writeUname(folder: Path, system: String) {
    val [kernel, machine] = system.split(" ")
    writeScript(folder / "uname", "case \"$1\" in -m) echo $machine ;; *) echo $kernel ;; esac")
}
