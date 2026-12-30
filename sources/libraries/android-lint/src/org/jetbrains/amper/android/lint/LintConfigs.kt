package org.jetbrains.amper.android.lint

import java.nio.file.Path
import kotlin.io.path.PathWalkOption
import kotlin.io.path.absolute
import kotlin.io.path.div
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.walk
import kotlin.io.path.writeText

internal const val ID_OF_PROBLEMS_IN_LINT_ITSELF = "LintError"

private const val CONFIG_NAME = "lint.xml"

private val CONFIG_KEEPING_PROBLEMS_IN_LINT_ITSELF = XmlElement(
    "lint",
    emptyMap(),
    [
        XmlElement(
            "issue",
            mapOf("id" to ID_OF_PROBLEMS_IN_LINT_ITSELF),
            [XmlElement("suppress-with", mapOf("annotation" to "no.annotation.suppresses.LintError"))],
        ),
    ],
)

internal fun writeOverridingConfig(directory: Path): Path {
    val config = directory / "overriding-lint.xml"
    config.writeText(CONFIG_KEEPING_PROBLEMS_IN_LINT_ITSELF.render())
    return config
}

internal fun configsFor(module: LintModule, settings: LintSettings): Sequence<Path> {
    val moduleFolder = module.directory.absolute().normalize()
    val sourceFolders = with(module.sources) { code + resources + assets + generatedCode + generatedResources }
        .map { it.absolute().normalize() }
    val foldersOfOtherFiles = (with(module.sources) { manifests + shrinkerRules } + listOf(module.mergedManifest))
        .map { it.absolute().normalize().parent }

    val configsUpToModule = (sourceFolders + foldersOfOtherFiles).asSequence()
        .flatMap { it.withFoldersAbove().takeWhile { folder -> folder != moduleFolder } }
        .map { it / CONFIG_NAME }
    val configsInSourceFolders = sourceFolders.asSequence()
        .flatMap { it.walk(PathWalkOption.FOLLOW_LINKS) }
        .filter { it.name == CONFIG_NAME }

    val configs = listOfNotNull(settings.config).asSequence() +
            configsFromModuleUp(moduleFolder, settings) + configsUpToModule + configsInSourceFolders
    return configs.distinct().filter { it.isRegularFile() }
}

private fun configsFromModuleUp(moduleFolder: Path, settings: LintSettings): Sequence<Path> {
    val namedConfigReplacesFoundOnes = settings.config != null && !(moduleFolder / CONFIG_NAME).isRegularFile()
    if (namedConfigReplacesFoundOnes) return emptySequence()
    return moduleFolder.withFoldersAbove().map { it / CONFIG_NAME }
}

private fun Path.withFoldersAbove(): Sequence<Path> = generateSequence(this) { it.parent }
