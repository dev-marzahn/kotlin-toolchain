package org.jetbrains.amper.android.lint

import org.jetbrains.amper.processes.ProcessResult
import org.jetbrains.amper.system.info.OsFamily
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.pathString

private const val EXIT_CODE_SUCCESS = 0
private const val EXIT_CODE_CREATED_BASELINE = 6
private const val MAJOR_VERSIONS_AHEAD_OF_ANDROID_GRADLE_PLUGIN = 23

private val WARNING_OF_JVM_ABOUT_UNSAFE =
    Regex("^WARNING: (.*sun\\.misc\\.Unsafe|Please consider reporting this to the maintainers of class)")

class AndroidLint(
    private val version: String,
    private val classpath: List<Path>,
    private val javaHome: Path,
    private val androidSdkHome: Path,
) {
    private val java = javaHome / "bin" / if (OsFamily.current.isWindows) "java.exe" else "java"

    suspend fun check(
        module: LintModule,
        settings: LintSettings,
        reports: LintReports,
        workDirectory: Path,
    ): LintResult {
        reports.prepareFiles()

        val platform = androidSdkHome / "platforms" / module.sdkLevels.compilePlatform
        val androidJar = platform / "android.jar"
        val requiredFiles = [java, androidJar, platform / "data/api-versions.xml", module.mergedManifest]
        val problem = findMissing(requiredFiles + listOfNotNull(settings.config)) ?: findUnreadable(module, settings)
        if (problem != null) return LintResult.Failed(problem)

        val model = workDirectory / "model"
        val partialResults = workDirectory / "partial-results"
        [model, partialResults].forEach { it.deleteRecursively() }
        val baseline = settings.baseline?.let { baselineForFoldersOfToolchain(it, module, workDirectory) }
        LintModel(module, settings.copy(baseline = baseline), androidGradlePluginVersion(), androidJar, partialResults)
            .writeTo(model)

        val sharedArguments = ["--override-config", writeOverridingConfig(workDirectory).pathString] +
                sharedArguments(model, cache = workDirectory / "cache-$version")
        val missingBaseline = settings.baseline?.takeIf { !it.exists() }
        val result = LintProcess(java, classpath, workDirectory)
            .analyzeAndReport(sharedArguments, reports, module.directory, missingBaseline)
        if (result is LintResult.Failed) missingBaseline?.deleteIfExists()
        return result
    }

    private fun sharedArguments(model: Path, cache: Path): List<String> = [
        "--jdk-home", javaHome.pathString,
        "--sdk-home", androidSdkHome.pathString,
        "--lint-model", "$model;",
        "--cache-dir", cache.pathString,
        "--client-id", "gradle",
        "--client-name", "AGP",
        "--client-version", androidGradlePluginVersion(),
        "--offline",
    ]

    private fun androidGradlePluginVersion(): String {
        val major = version.substringBefore('.').toInt() - MAJOR_VERSIONS_AHEAD_OF_ANDROID_GRADLE_PLUGIN
        return "$major.${version.substringAfter('.')}"
    }
}

private fun findMissing(files: List<Path>): String? = files.find { !it.exists() }?.let { "'$it' doesn't exist" }

private fun findUnreadable(module: LintModule, settings: LintSettings): String? = try {
    configsFor(module, settings).forEach { parseXml(it) }
    settings.baseline?.takeIf { it.exists() }?.let { parseXmlWrittenByLint(it) }
    null
} catch (e: UnreadableXmlException) {
    e.message
} catch (e: IOException) {
    "Can't look for lint.xml files: $e"
}

private fun LintReports.prepareFiles() = [text, html, xml].forEach {
    it.deleteIfExists()
    it.createParentDirectories()
}

private fun LintReports.arguments(): List<String> =
    ["--text", text.pathString, "--html", html.pathString, "--xml", xml.pathString]

private fun ProcessResult.WithOutputs.toFailure() =
    LintResult.Failed("Android Lint failed with exit code ${exitCode.value}:\n${(stdout + stderr).trim()}")

private fun withoutWarningsOfJvm(output: String): String =
    output.lines().filterNot { WARNING_OF_JVM_ABOUT_UNSAFE.containsMatchIn(it) }.joinToString("\n").trim()

private suspend fun LintProcess.analyzeAndReport(
    sharedArguments: List<String>,
    reports: LintReports,
    moduleDirectory: Path,
    missingBaseline: Path?,
): LintResult {
    val analysis = run(["--analyze-only"] + sharedArguments)
    if (analysis.exitCode.value != EXIT_CODE_SUCCESS) return analysis.toFailure()

    val report = run(["--report-only", "--no-check-dependencies"] + reports.arguments() + sharedArguments)
    if (report.exitCode.value !in [EXIT_CODE_SUCCESS, EXIT_CODE_CREATED_BASELINE]) return report.toFailure()

    val messages = withoutWarningsOfJvm(analysis.stderr + report.stderr)
    val reported = try {
        readFindings(reports.xml, moduleDirectory)
    } catch (e: UnreadableXmlException) {
        return LintResult.Failed("${e.message}\n$messages".trim())
    }
    val [problemsInLint, findings] = reported.partition { it.id == ID_OF_PROBLEMS_IN_LINT_ITSELF }
    if (problemsInLint.isEmpty()) {
        return LintResult.Completed(findings, createdBaseline = missingBaseline?.takeIf { it.exists() }, messages)
    }
    val reasons = problemsInLint.map { "${it.file}: ${it.message}" } + messages
    return LintResult.Failed(reasons.joinToString("\n").trim(), findings)
}
