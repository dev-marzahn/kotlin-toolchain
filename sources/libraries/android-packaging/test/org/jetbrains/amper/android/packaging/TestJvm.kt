package org.jetbrains.amper.android.packaging

import kotlin.reflect.KClass

internal fun testJvm(
    mainClass: KClass<*>,
    arguments: List<String>,
    jvmOptions: List<String> = [],
): ProcessBuilder {
    val java = ProcessHandle.current().info().command().get()
    val classPath = System.getProperty("java.class.path")
    return ProcessBuilder(listOf(java) + jvmOptions + listOf("-cp", classPath, mainClass.java.name) + arguments)
}
