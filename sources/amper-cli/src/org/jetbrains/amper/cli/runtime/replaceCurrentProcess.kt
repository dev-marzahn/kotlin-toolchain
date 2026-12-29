package org.jetbrains.amper.cli.runtime

import java.lang.foreign.AddressLayout
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemoryLayout
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle

internal fun replaceCurrentProcess(command: List<String>, extraEnvironment: Map<String, String>) {
    val environment = (System.getenv() + extraEnvironment).map { [name, value] -> "$name=$value" }
    Arena.ofConfined().use { arena ->
        val executable = arena.allocateFrom(command.first())
        val arguments = arena.allocateStringArray(command)
        val variables = arena.allocateStringArray(environment)
        val _ = execve().invokeExact(executable, arguments, variables) as Int
    }
}

private fun execve(): MethodHandle {
    val linker = Linker.nativeLinker()
    return linker.downcallHandle(
        linker.defaultLookup().findOrThrow("execve"),
        FunctionDescriptor.of(ValueLayout.JAVA_INT, pointer, pointer, pointer),
    )
}

private val pointer: AddressLayout = ValueLayout.ADDRESS

private fun Arena.allocateStringArray(strings: List<String>): MemorySegment {
    val array = allocate(MemoryLayout.sequenceLayout(strings.size + 1L, pointer))
    strings.forEachIndexed { index, string -> array.setAtIndex(pointer, index.toLong(), allocateFrom(string)) }
    array.setAtIndex(pointer, strings.size.toLong(), MemorySegment.NULL)
    return array
}
