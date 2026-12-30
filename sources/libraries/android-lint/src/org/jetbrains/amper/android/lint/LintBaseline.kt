package org.jetbrains.amper.android.lint

import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

private val CHECK_WITH_PATHS_IN_MESSAGE = Regex("""\sid="(?:IconMissingDensityFolder|IconXmlAndPng)"""")
private val ISSUE_WITH_LOCATIONS = Regex("""<issue\s[^<]*(?:<location\s[^<]*)*""")
private val FILE = Regex("""(?<=\sfile=")[^"]*""")
private val MESSAGE = Regex("""(?<=\smessage=")[^"]*""")

private val FOLDER_IN_GRADLE =
    Regex("""(?<![\w./-])src/(\w+)(?:/(kotlin|java|res|assets)(?![\w.-])|(?=/AndroidManifest\.xml))""")

internal fun baselineForFoldersOfToolchain(baseline: Path, module: LintModule, workDirectory: Path): Path {
    if (!baseline.exists()) return baseline

    val recorded = baseline.readText()
    val translated = recorded.replace(ISSUE_WITH_LOCATIONS) { module.translateIssue(it.value) }
    if (translated == recorded) return baseline

    val copy = workDirectory / "baseline-for-folders-of-toolchain.xml"
    copy.createParentDirectories()
    copy.writeText(translated)
    return copy
}

private fun LintModule.translateIssue(issue: String): String {
    val withMovedFiles = issue.replace(FILE) { fullPathIfMoved(it.value) }
    if (withMovedFiles == issue || CHECK_WITH_PATHS_IN_MESSAGE !in issue) return withMovedFiles
    return withMovedFiles.replace(MESSAGE) { translateFolders(it.value) }
}

private fun LintModule.fullPathIfMoved(file: String): String {
    val fileInToolchain = translateFolders(file)
    if (fileInToolchain == file || (directory / file).exists()) return file
    return "${directory.absolutePathString().escapeXml()}/$fileInToolchain"
}

private fun LintModule.translateFolders(text: String): String = text.replace(FOLDER_IN_GRADLE) { folder ->
    val [sourceSet, kind] = folder.destructured
    val folderInToolchain = if (kind == "res" || kind == "assets") kind else "src"
    val qualifier = qualifierInToolchain(sourceSet, isCode = kind == "kotlin" || kind == "java")
    if (qualifier == null) folder.value else folderInToolchain + qualifier
}

private fun LintModule.qualifierInToolchain(sourceSet: String, isCode: Boolean): String? = when {
    sourceSet == "main" || sourceSet == "commonMain" -> ""
    sourceSet.endsWith("Main") ->
        if (isCode && type == LintModuleType.Library) "@${sourceSet.removeSuffix("Main")}" else ""
    type == LintModuleType.Application && isOfVariant(sourceSet) -> "@$variant"
    else -> null
}

private fun LintModule.isOfVariant(sourceSet: String): Boolean =
    sourceSet == variant || sourceSet == "android${variant.replaceFirstChar { it.uppercase() }}"
