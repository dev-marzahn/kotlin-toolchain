package org.jetbrains.amper.nativecompiler

import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val compilerArguments = args.drop(1).toTypedArray()
    when (val compiler = args.firstOrNull()) {
        "kotlinc" -> K2JVMCompiler.main(compilerArguments)
        "javac" -> exitProcess(com.sun.tools.javac.Main.compile(compilerArguments))
        else -> error("Expected 'kotlinc' or 'javac' as the first argument, got '$compiler'")
    }
}
