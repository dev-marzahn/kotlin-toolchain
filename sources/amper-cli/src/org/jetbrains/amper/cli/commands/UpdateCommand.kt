/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.cli.commands

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.terminal
import com.github.ajalt.clikt.parameters.groups.default
import com.github.ajalt.clikt.parameters.groups.mutuallyExclusiveOptions
import com.github.ajalt.clikt.parameters.groups.single
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.defaultLazy
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.github.ajalt.mordant.terminal.success
import org.jetbrains.amper.cli.context.GlobalCliContext
import org.jetbrains.amper.cli.context.ProjectCliContext
import org.jetbrains.amper.cli.terminal.promptBoolean
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.processes.ProcessInput
import org.jetbrains.amper.processes.ProcessLeak
import org.jetbrains.amper.processes.ProcessResult
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import org.jetbrains.amper.processes.startLongLivedProcess
import org.jetbrains.amper.stdlib.runtime.runOnJvmShutdown
import org.jetbrains.amper.system.info.OsFamily
import org.jetbrains.amper.telemetry.spanBuilder
import org.jetbrains.amper.telemetry.use
import org.jetbrains.amper.util.ShellQuoting
import org.jetbrains.amper.wrapper.wrapperPathVariable
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission.GROUP_EXECUTE
import java.nio.file.attribute.PosixFilePermission.GROUP_READ
import java.nio.file.attribute.PosixFilePermission.OTHERS_EXECUTE
import java.nio.file.attribute.PosixFilePermission.OTHERS_READ
import java.nio.file.attribute.PosixFilePermission.OWNER_EXECUTE
import java.nio.file.attribute.PosixFilePermission.OWNER_READ
import java.nio.file.attribute.PosixFilePermission.OWNER_WRITE
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.absolutePathString
import kotlin.io.path.copyTo
import kotlin.io.path.createTempFile
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.fileAttributesViewOrNull
import kotlin.io.path.isDirectory
import kotlin.io.path.isSameFileAs
import kotlin.io.path.moveTo
import kotlin.io.path.name
import kotlin.io.path.notExists
import kotlin.io.path.pathString
import kotlin.io.path.readText
import kotlin.system.exitProcess

private sealed class UpdateTarget {
    data object Self : UpdateTarget()
    data class InTargetDir(val targetDirPath: Path) : UpdateTarget()
}

private data class Wrappers(val sh: Path?, val bat: Path?)

internal class UpdateCommand : AmperSubcommand(name = "update") {

    private val updateTarget by mutuallyExclusiveOptions(
        option("--self")
            .help("Update the wrapper that is running this update command, even when running inside a project. " +
                    "This is default behavior when running the command outside any project.")
            .flag()
            .convert { UpdateTarget.Self },
        option("--target-dir")
            .help("The directory in which to update (or create) the wrappers — usually a project's root directory. " +
                    "By default, if run inside a project, the project's wrappers are updated; " +
                    "and if run outside a project, the running wrapper updates itself.")
            .path(mustExist = true, canBeFile = false, canBeDir = true)
            .convert { UpdateTarget.InTargetDir(it) },
    )
        .single() // fail if both --target-dir and --self are used at the same time

    private val downloadRoot by option(
        "-r", "--repository",
        help = "The URL to download releases from instead of GitHub. It has a folder for each release, named like its " +
                "tag, and a folder 'latest' with the scripts of the newest stable release. If the URL ends in " +
                "'/download', these scripts are in 'latest/download' next to that folder, as on GitHub.",
    )
        .convert { DownloadRoot(it, customizedBy = "--repository") }
        .defaultLazy(defaultForHelp = GITHUB_DOWNLOAD_ROOT) { DownloadRoot.fromEnvironment() }

    private val desiredRelease by mutuallyExclusiveOptions(
        option("--dev", help = "Use the current nightly instead of the newest stable release. The next nightly replaces it.")
            .flag()
            .convert { DesiredRelease.Nightly },
        // avoid --version to avoid confusion with the "./kotlin --version" command
        option("--target-version", help = "The specific release to update to. By default, the newest stable release is used.")
            .convert { DesiredRelease.Version(it) },
    )
        .single() // fail if both --dev and --target-version are used at the same time
        .default(DesiredRelease.NewestStable)

    private val create by option("-c", "--create", help = "Create the Kotlin wrappers if they don't exist yet")
        .flag()

    override fun help(context: Context): String = """
        Update the Kotlin Toolchain to the latest version or a specific version.
        
        If this command is run outside a project, the running `kotlin` command updates itself (that would usually be 
        your globally installed `kotlin` CLI).
        
        If this command is run in a project (in the root directory or a subdirectory), the wrappers of the current 
        project are updated, no matter whether you're using the local `./kotlin` or a globally installed `kotlin` CLI.
        
        To update the currently running wrapper while inside a project directory, use the `--self` option.
        This means you can update the globally installed `kotlin` CLI with `kotlin update --self`.
        **Watch out: if you do this, your project's wrapper scripts will not be updated, an the global `kotlin` CLI
        will still use the Kotlin Toolchain version dictated by the project-local wrappers when running commands in 
        this project.**

        This command can also be used to create Kotlin wrapper scripts in a directory if they don't exist yet.
        Use the `--create` option to do this without being prompted.
    """.trimIndent()

    private val runningWrapper by lazy { Path(System.getenv(wrapperPathVariable)).absolute() }

    override suspend fun run() {
        val effectiveTarget = updateTarget ?: inferTarget()
        val targetWrappers = effectiveTarget.wrappers()
        checkNotDirectories(targetWrappers)
        if (!create && effectiveTarget is UpdateTarget.InTargetDir) {
            confirmCreateIfMissingWrappers(effectiveTarget, targetWrappers)
        }

        terminal.println("Downloading Kotlin wrapper scripts...")
        val scripts = spanBuilder("Download wrapper scripts").use {
            ForkReleases(downloadRoot,scriptsCache = commonOptions.sharedCachesRoot.downloadCache)
                .fetchScripts(desiredRelease)
        }
        val version = scripts.version
        val newBashWrapperPath = scripts.sh.apply { setReadExecPermissions() }
        val newBatWrapperPath = scripts.bat.apply { setReadExecPermissions() }
        terminal.println("Download complete.")
        if (desiredRelease == DesiredRelease.Nightly) {
            terminal.println("The current nightly is ${terminal.theme.info(version)}. The next nightly replaces it, and this one can then no longer be downloaded.")
        }

        val (targetShPath = sh, targetBatPath = bat) = targetWrappers
        if ((targetShPath == null || targetShPath.isUpToDate(newBashWrapperPath)) &&
            (targetBatPath == null || targetBatPath.isUpToDate(newBatWrapperPath))
        ) {
            terminal.println("The Kotlin Toolchain is already in version $version, nothing to update")
            return
        }

        // Test the new script and download the Kotlin Toolchain distribution and JRE
        val result = spanBuilder("New version first run").use {
            runKotlinToolchainVersionFirstRun(newBatWrapperPath, newBashWrapperPath)
        }
        if (result.exitCode.value != 0) {
            userReadableError("Couldn't run the new Kotlin Toolchain version. Please check the errors above.")
        }

        // Replacing a bash script while it's running is possible. We use move commands to ensure the physical file on
        // disk is not modified, thus we can write a new physical file to the old location. Bash will keep loading the
        // old file incrementally from the old physical file using its old file descriptor, which is good.
        if (targetShPath != null) {
            spanBuilder("Replace 'kotlin' script (bash)").use {
                copyAndReplaceSafely(source = newBashWrapperPath, target = targetShPath)
            }
        }

        // Batch files are different. When running, cmd.exe reloads the file after each command and tries to resume at
        // whatever byte offset it was. We can modify the file while it's running, but when the java command running
        // this code completes, it will resume in the new wrapper code. If the new script is shorter, cmd.exe will just
        // stop and the command completes normally. If the new script is longer, then cmd.exe will likely resume in the
        // middle of a command in the middle of the script, which will fail miserably.
        // Worse now: since the addition of 'call :exitWithErrorLevel' after the launch command, the running script will
        // always try to go to this label in the replaced file, so no matter the length, it will scan for this label. If
        // it doesn't find it, it will crash. If it does find it, it will run some new code that we don't want.
        // Because of this, we can never replace the running .bat script in place anymore. Even with atomic moves, the
        // new file is reloaded, so we have to spawn a process that will replace the old wrapper after the update
        // command (and the current wrapper) finished executing.
        if (targetBatPath != null) {
            val batUpdateInPlaceWouldBreak = targetBatPath.exists() && targetBatPath.isSameFileAs(runningWrapper)
            spanBuilder("Replace 'kotlin.bat' script").use { span ->
                if (batUpdateInPlaceWouldBreak) {
                    copyAndReplaceLaterWindows(source = newBatWrapperPath, target = targetBatPath)
                    span.addEvent("kotlin.bat script copy scheduled for after JVM shutdown")
                } else {
                    copyAndReplaceSafely(source = newBatWrapperPath, target = targetBatPath)
                }
            }
        }
        terminal.success("Update successful")
    }

    private fun Path.isUpToDate(newWrapper: Path): Boolean = exists() && newWrapper.readText() == readText()

    private suspend fun inferTarget(): UpdateTarget = when (val context = findCliContext()) {
        // Maybe the 'create' flag should be replaced with a `kotlin init wrapper` command instead to avoid confusion
        is GlobalCliContext -> if (create) UpdateTarget.InTargetDir(Path(".")) else UpdateTarget.Self
        is ProjectCliContext -> UpdateTarget.InTargetDir(context.projectRoot.path)
    }

    private fun checkNotDirectories(wrappers: Wrappers) {
        val clashingDirs = listOfNotNull(wrappers.sh, wrappers.bat).filter { it.exists() && it.isDirectory() }
        if (clashingDirs.isNotEmpty()) {
            userReadableError(
                "Kotlin wrapper scripts cannot be updated because a directory with a conflicting name exists: " +
                        clashingDirs.first().normalize().absolutePathString()
            )
        }
    }

    private fun confirmCreateIfMissingWrappers(updateTarget: UpdateTarget.InTargetDir, wrappers: Wrappers) {
        val wrapperPaths = listOfNotNull(wrappers.sh, wrappers.bat)
        val missingScripts = wrapperPaths.filterNot { it.exists() }
        if (missingScripts.isEmpty()) {
            return
        }
        val targetDirRef = updateTarget.targetDirPath.pathString.takeIf { it != "." } ?: "the current directory"
        val prompt = if (missingScripts.size == wrapperPaths.size) {
            "Kotlin wrappers were not found in $targetDirRef.\nWould you like to create them from scratch?"
        } else {
            "A Kotlin wrapper is missing: ${missingScripts.first().normalize().absolutePathString()}.\n" +
                    "Updating will create it. Would you like to continue?"
        }
        val answer = terminal.promptBoolean(question = prompt, default = true)
        if (answer != true) {
            terminal.println("Update aborted.")
            exitProcess(0)
        }
    }

    private fun UpdateTarget.wrappers(): Wrappers = when (this) {
        is UpdateTarget.InTargetDir -> Wrappers(
            sh = targetDirPath.resolve("kotlin"),
            bat = targetDirPath.resolve("kotlin.bat"),
        )
        UpdateTarget.Self -> Wrappers(
            sh = runningWrapper.takeIf { it.name == "kotlin" }
                ?: runningWrapper.resolveSibling("kotlin").takeIf { create || it.exists() },
            bat = runningWrapper.takeIf { it.extension == "bat" }
                ?: runningWrapper.resolveSibling("kotlin.bat").takeIf { create || it.exists() },
        )
    }

    private suspend fun runKotlinToolchainVersionFirstRun(batWrapper: Path, bashWrapper: Path): ProcessResult {
        val command = when (OsFamily.current) {
            OsFamily.Windows -> if (runningWrapper.extension == "bat") {
                listOf(batWrapper.absolutePathString(), "--version")
            } else {
                // If we're running the bash script on Windows (probably with Git Bash), we need to also use the bash
                // script here. For this, we need to call bash explicitly.
                // Finding the corresponding unix-style path is not trivial, so we instead use ./name and ensure we're
                // in the correct working directory when running the process.
                listOf("bash.exe", "-c", ShellQuoting.quoteArgumentsPosixShellWay(listOf("./${bashWrapper.name}", "--version")))
            }
            OsFamily.Linux,
            OsFamily.MacOs,
            OsFamily.FreeBSD,
            OsFamily.Solaris -> listOf(bashWrapper.absolutePathString(), "--version")
        }
        // This working dir is intentional to support a plain `./kotlin` in Windows Git bash (without paths shenanigans)
        return runProcess(
            workingDir = bashWrapper.absolute().parent,
            command = command,
            configureEnvironment = { put("KOTLIN_CLI_DOWNLOAD_ROOT", downloadRoot.url) },
            outputMode = ProcessOutputMode.Inherit,
            input = ProcessInput.Inherit,
        )
    }

    private fun Path.setReadExecPermissions() {
        fileAttributesViewOrNull<PosixFileAttributeView>()
            ?.setPermissions(setOf(OWNER_READ, OWNER_WRITE, OWNER_EXECUTE, GROUP_READ, GROUP_EXECUTE, OTHERS_READ, OTHERS_EXECUTE))
            ?: run {
                val file = toFile()
                file.setReadable(true)
                file.setWritable(true, true)
                file.setExecutable(true)
            }
    }

    /**
     * Copies the given [source] file to the given [target], replacing the original file if present.
     * In case of errors, it the original [target] file is restored.
     * The original file is atomically moved to another path (then deleted) so the physical file can be preserved.
     * This means that if [target] points to a currently running bash script, the script execution will not be affected.
     */
    private fun copyAndReplaceSafely(source: Path, target: Path) {
        if (target.notExists()) {
            // We copy (not move) in case of concurrent updates all wanting to move the same file
            source.copyTo(target, StandardCopyOption.REPLACE_EXISTING)
            return
        }
        // Not in a temp dir on purpose. We want to guarantee being in the same drive to allow atomic moves.
        // The name is unique to avoid issues with concurrent updates.
        val oldFileTemp = createTempFile(target.parent, "${target.name}.old")
        try {
            // Renaming a running script allows the execution to continue on unix systems (same inode on disk)
            target.moveTo(oldFileTemp, StandardCopyOption.ATOMIC_MOVE)
            try {
                // We copy (not move) in case of concurrent updates all wanting to move the same file
                source.copyTo(target, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: Exception) {
                // We restore the old file in case of problems.
                // This is non-atomic because we don't want to fail if the file exists
                // (there could have been a partial or concurrent copy)
                oldFileTemp.moveTo(target, overwrite = true)
                throw e
            } finally {
                oldFileTemp.deleteIfExists()
            }
        } catch (e: Exception) {
            userReadableError("Couldn't update Kotlin wrapper: $e", e)
        }
    }

    @OptIn(ProcessLeak::class)
    private fun copyAndReplaceLaterWindows(source: Path, target: Path) {
        // If some cleanup at the end of the update command takes unusually long, we don't want to risk a race and try
        // to replace kotlin.bat while it's still running. For this reason, we try to schedule this external process as
        // close as possible to the termination of the update command's JVM, which is why we do it in a shutdown hook.
        runOnJvmShutdown {
            startLongLivedProcess(
                // The 'ping' here is used to sleep 1 second.
                // The 'timeout' command only works in interactive consoles (thus fails in our case); 'ping' is reliable.
                // Using the IP instead of 'localhost' is a conscious choice, because localhost may involve DNS or hosts
                // file lookup, and also might be mapped to ::1 (IPv6) which might make ping fail or behave differently.
                command = listOf("cmd", "/c", "ping -n 2 127.0.0.1 & copy /y ${source.absolute().quotedForCmd()} ${target.absolute().quotedForCmd()}")
            )
        }
    }

    private fun Path.quotedForCmd(): String {
        // paths can't contain quotes on Windows
        return if (pathString.contains(' ')) "\"$pathString\"" else pathString
    }
}
