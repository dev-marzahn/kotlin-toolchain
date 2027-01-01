@file:Suppress("ReplacePrintlnWithLogging")

import org.jetbrains.amper.stdlib.hashing.sha256String
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.copyToRecursively
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.name
import kotlin.io.path.readLines
import kotlin.io.path.relativeTo
import kotlin.io.path.walk
import kotlin.io.path.writeLines

internal const val listOfInputs = "inputs.txt"

internal fun NativeImage.takeFromLastVersionOrBuild(
    name: String,
    compilersDir: Path,
    environment: Map<String, String> = System.getenv(),
) {
    val folder = compilersDir / name
    val inputs = describeInputs(environment)
    fun buildBecause(reason: String) {
        println("Building $name: $reason")
        build(folder.createDirectories() / name, environment)
        (folder / listOfInputs).writeLines(inputs)
    }

    val lastFolder = environment["KOTLIN_TOOLCHAIN_LAST_VERSION_DIR"]?.let { Path(it) / "compilers" / name }
    if (lastFolder == null || !lastFolder.exists()) return buildBecause("there is no last version to take it from")
    val listOfLastInputs = lastFolder / listOfInputs
    if (!listOfLastInputs.exists()) return buildBecause("the last version doesn't say what went into its own")
    val lastInputs = listOfLastInputs.readLines()
    if (lastInputs != inputs) return buildBecause(describeChanges(lastInputs, inputs))

    println("Taking $name from the last version: nothing that goes into it changed")
    lastFolder.copyToRecursively(target = folder, followLinks = false, overwrite = false)
}

private fun describeChanges(lastInputs: List<String>, inputs: List<String>): String {
    val changes = (lastInputs - inputs.toSet()).map { "- $it" } + (inputs - lastInputs.toSet()).map { "+ $it" }
    return "these inputs changed since the last version, or their order did:\n${changes.joinToString("\n")}"
}

internal fun NativeImage.describeInputs(environment: Map<String, String>): List<String> = buildList {
    add("GraalVM $pinnedGraalVmVersion ${(pinnedGraalVmHome(environment) / "release").sha256String()}")
    everyOption.forEach { add("option $it") }
    if (settings.optionsOfEnvironment.isNotEmpty()) add("options of the environment ${settings.optionsOfEnvironment}")
    add("main class $mainClass")
    classpath.forEach { add("library ${it.name} ${it.sha256String()}") }
    compressedProfile?.let { add("profile ${it.sha256String()}") }
    metadataDirs.forEach { dir ->
        dir.walk().sorted().forEach { file ->
            add("metadata ${dir.name}/${file.relativeTo(dir).invariantSeparatorsPathString} ${file.sha256String()}")
        }
    }
}
