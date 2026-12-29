package org.jetbrains.amper.nativecompiler

import org.jetbrains.kotlin.cli.common.CLICompiler
import org.jetbrains.kotlin.cli.common.arguments.ArgumentParseErrors
import org.jetbrains.kotlin.cli.common.arguments.preprocessCommandLineArguments
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import kotlin.io.path.Path
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val arguments = args.drop(1)
    when (val compiler = args.firstOrNull()) {
        "kotlinc" -> K2JVMCompiler.main(arguments.toTypedArray())
        "kotlinc-incremental" -> compileIncrementally(arguments[0], arguments[1], arguments.drop(2))
        "javac" -> exitProcess(com.sun.tools.javac.Main.compile(arguments.toTypedArray()))
        else -> error("Expected 'kotlinc', 'kotlinc-incremental' or 'javac' as the first argument, got '$compiler'")
    }
}

private fun compileIncrementally(cacheDirectory: String, snapshotsDirectory: String, arguments: List<String>) {
    val commandLine = preprocessCommandLineArguments(arguments, lazy(::ArgumentParseErrors))
    val compiler = IncrementalKotlinCompiler(
        cacheDirectory = Path(cacheDirectory),
        classpathSnapshots = ClasspathSnapshots(Path(snapshotsDirectory)),
        commandLine = commandLine,
    )
    CLICompiler.doMain(compiler, commandLine.toTypedArray())
}
