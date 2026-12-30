package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.cli.userReadableError
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.pathString

private val classpathInValueByOption: Map<String, (String) -> String> = mapOf(
    "-Xplugin" to { value -> value },
    "-Xcompiler-plugin" to { value -> value.substringBefore('=') },
)

internal fun namesPlugin(compilerArgument: String): Boolean = optionIn(compilerArgument) in classpathInValueByOption

internal fun pluginClasspathNamedIn(compilerArguments: List<String>, compilerDirectory: Path): List<Path> =
    compilerArguments
        .flatMapIndexed { index, argument ->
            pluginPathsNamedBy(argument, nextArgument = compilerArguments.getOrNull(index + 1))
        }
        .map { existingPlugin(compilerDirectory.resolve(it)) }

private fun pluginPathsNamedBy(argument: String, nextArgument: String?): List<String> {
    val classpathInValue = classpathInValueByOption[optionIn(argument)] ?: return []
    val value = argument.substringAfter('=', missingDelimiterValue = nextArgument.orEmpty())
    return classpathInValue(value).split(',').filter { it.isNotEmpty() }
}

private fun optionIn(compilerArgument: String): String = compilerArgument.substringBefore('=')

private fun existingPlugin(path: Path): Path {
    if (!path.exists()) {
        userReadableError("The compiler plugin '${path.pathString}', named in 'freeCompilerArgs', does not exist")
    }
    return path
}
