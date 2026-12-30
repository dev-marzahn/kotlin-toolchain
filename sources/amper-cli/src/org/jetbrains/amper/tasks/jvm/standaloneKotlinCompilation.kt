package org.jetbrains.amper.tasks.jvm

import io.opentelemetry.api.trace.SpanBuilder
import org.jetbrains.amper.ProcessRunner
import org.jetbrains.amper.cli.context.AmperProjectTempRoot
import org.jetbrains.amper.compilation.CompilerBuildProblem
import org.jetbrains.amper.compilation.compiler.KotlinAbiOutput
import org.jetbrains.amper.compilation.compiler.KotlinIncrementalState
import org.jetbrains.amper.compilation.compiler.StandaloneKotlinCompiler
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.jdk.provisioning.Jdk
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.problems.reporting.plus
import org.jetbrains.amper.telemetry.use
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.pathString

context(problemReporter: ProblemReporter)
internal suspend fun StandaloneKotlinCompiler.compileModule(
    module: AmperModule,
    jdk: Jdk,
    compileIncrementally: Boolean,
    sourceFiles: List<Path>,
    compilerArgs: List<String>,
    output: CompiledJvmArtifact,
    classpathSnapshotsDirectory: Path,
    processRunner: ProcessRunner,
    tempRoot: AmperProjectTempRoot,
    compilationSpan: SpanBuilder,
): JvmCompileTask.CompilationResult {
    val classesDirectory = output.kotlinCompilerOutputRoot
    val incrementalState = if (compilesIncrementally && compileIncrementally) {
        KotlinIncrementalState(output.kotlinIcDataDir, classpathSnapshotsDirectory)
    } else {
        output.discardKotlinOutput()
        null
    }
    classesDirectory.createDirectories()

    val collectedProblems = CollectingProblemReporter()
    suspend fun runCompiler(abiArguments: List<String>) {
        compilationSpan.use {
            context(problemReporter + collectedProblems) {
                compile(
                    processRunner = processRunner,
                    tempRoot = tempRoot,
                    jdk = jdk,
                    moduleName = module.userReadableName,
                    arguments = compilerArgs +
                            abiArguments +
                            listOf("-d", classesDirectory.pathString) +
                            sourceFiles.map { it.pathString },
                    incrementalState = incrementalState,
                )
            }
        }
    }
    if (generatesAbi) {
        val abiOutput = KotlinAbiOutput(output.kotlinAbiRoot, classesDirectory)
        abiOutput.update { runCompiler(abiOutput.compilerArguments) }
    } else {
        output.kotlinAbiRoot.deleteRecursively()
        runCompiler(abiArguments = [])
    }
    return JvmCompileTask.CompilationResult(
        problems = collectedProblems.problems.map { it as CompilerBuildProblem },
        didCompileSomething = true,
    )
}
