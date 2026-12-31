package org.jetbrains.amper.frontend.schema

import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.FileContentProvider
import org.jetbrains.amper.frontend.MavenDependencyBase
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.aomBuilder.doReadProjectModel
import org.jetbrains.amper.frontend.aomBuilder.readEffectiveCatalogForTemplate
import org.jetbrains.amper.frontend.catalogs.parseGradleVersionCatalog
import org.jetbrains.amper.frontend.helpers.FrontendTestCaseBase
import org.jetbrains.amper.frontend.helpers.readTestProjectContext
import org.jetbrains.amper.frontend.messages.renderMessage
import org.jetbrains.amper.frontend.project.AmperFrontendProjectRoot
import org.jetbrains.amper.frontend.tree.StringNode
import org.jetbrains.amper.frontend.tree.TreeNode
import org.jetbrains.amper.frontend.tree.reading.CatalogVersionsParsingMode
import org.jetbrains.amper.frontend.tree.reading.YamlDocumentsCache
import org.jetbrains.amper.frontend.tree.reading.readTree
import org.jetbrains.amper.frontend.tree.visitNodes
import org.jetbrains.amper.frontend.types.SchemaTypingContext
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.plugins.schema.model.PluginSettingsSearchResult
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class CatalogVersionsInSettingsTest : FrontendTestCaseBase(Path("testResources") / "catalogs") {

    @Test
    fun `the settings of the toolchains take their versions from the catalog`() {
        writeCatalog(
            """
            [versions]
            android-compile_sdk = "35"
            compose = "1.10.1"
            jdk = "23"
            kotlin = "2.3.10"
            kotlinx-serialization = "1.9.0"
            ksp = "2.3.2"
            ktor = "3.2.1"
            """
        )
        val settings = readValidModule(
            $$"""
            product: android/app
            settings:
              android:
                applicationId: com.example.app
                compileSdk: $libs.versions.android.compile.sdk
              compose:
                enabled: true
                version: $libs.versions.compose
              jvm:
                jdk:
                  version: $libs.versions.jdk
              kotlin:
                version: $libs.versions.kotlin
                serialization:
                  enabled: true
                  version: $libs.versions.kotlinx.serialization
                ksp:
                  version: $libs.versions.ksp
              ktor:
                enabled: true
                version: $libs.versions.ktor
            """
        ).leafFragments.single { it.platform == Platform.ANDROID && !it.isTest }.settings

        assertEquals(35, settings.android.compileSdk.apiLevel.versionNumber)
        assertEquals("1.10.1", settings.compose.version)
        assertEquals(23, settings.jvm.jdk.version)
        assertEquals("2.3.10", settings.kotlin.version.notation)
        assertEquals("1.9.0", settings.kotlin.serialization.version)
        assertEquals("2.3.2", settings.kotlin.ksp.version)
        assertEquals("3.2.1", settings.ktor.version)
    }

    @Test
    fun `a version that a template takes from the catalog counts for the libraries of the toolchain`() {
        writeCatalog(
            """
            [versions]
            compose = "1.10.1"
            kotlin = "2.3.10"
            """
        )
        val template = testProjectDir / "shared.module-template.yaml"
        template.writeText(
            $$"""
            settings:
              compose:
                enabled: true
                version: $libs.versions.compose
              kotlin:
                version: $libs.versions.kotlin
            """.trimIndent()
        )
        val coordinates = readValidModule(
            $$"""
            product: jvm/app
            apply:
              - ./shared.module-template.yaml
            dependencies:
              - $kotlin.reflect
              - $compose.foundation
            """
        ).mavenCoordinates()

        assertContains(coordinates, "org.jetbrains.kotlin:kotlin-reflect:2.3.10")
        assertContains(coordinates, "org.jetbrains.compose.foundation:foundation:1.10.1")

        val templateCatalog = context(CollectingProblemReporter()) {
            readTestProjectContext(testProjectDir).readEffectiveCatalogForTemplate(template)
        }
        assertEquals(
            "org.jetbrains.kotlin:kotlin-reflect:2.3.10",
            templateCatalog.findInCatalog("kotlin.reflect")?.value,
        )
    }

    @Test
    fun `the setting of a plugin takes its version from the catalog`() {
        writeCatalog(
            """
            [versions]
            linter = "1.23.8"
            """
        )
        val linter = readLinterSettings(version = $$"$libs.versions.linter", catalogName = "libs")

        assertEquals([], linter.problems)
        assertContains(linter.tree.stringValues(), "1.23.8")
    }

    @Test
    fun `an unknown version is an error at the setting`() {
        writeCatalog(
            """
            [versions]
            kotlin = "2.3.10"
            """
        )
        assertEquals(
            ["module.yaml:4:14: No catalog version for the key `libs.versions.kotln`"],
            problemsWithKotlinVersion($$"$libs.versions.kotln"),
        )
    }

    @Test
    fun `a version is unknown in a project without a catalog`() {
        assertEquals(
            ["module.yaml:4:14: No catalog version for the key `libs.versions.kotlin`"],
            problemsWithKotlinVersion($$"$libs.versions.kotlin"),
        )
    }

    @Test
    fun `a Kotlin version that is none is an error that names its key`() {
        writeCatalog(
            """
            [versions]
            kotlin = "latest"
            """
        )
        assertEquals(
            [
                $$"module.yaml:4:14 (latest from $libs.versions.kotlin): Invalid Kotlin compiler version `latest`. " +
                        "Should be in the format `x.y.*`.",
            ],
            problemsWithKotlinVersion($$"$libs.versions.kotlin"),
        )
    }

    @Test
    fun `a version of the wrong type is an error that names its key`() {
        writeCatalog(
            """
            [versions]
            jdk = "21.0.2"
            """
        )
        assertEquals(
            [$$"module.yaml:5:16 (21.0.2 from $libs.versions.jdk): Expected: integer"],
            readProblems(
                $$"""
                product: jvm/app
                settings:
                  jvm:
                    jdk:
                      version: $libs.versions.jdk
                """
            ),
        )
    }

    @Test
    fun `a version refused next to another setting is an error that names its key`() {
        writeCatalog(
            """
            [versions]
            compile-sdk = "24"
            """
        )
        assertEquals(
            [
                $$"module.yaml:5:17 (24 from $libs.versions.compile.sdk): Version for `compileSdk` (24) " +
                        "should be at least `minSdk` version (26)",
            ],
            readProblems(
                $$"""
                product: android/app
                settings:
                  android:
                    applicationId: com.example.app
                    compileSdk: $libs.versions.compile.sdk
                    targetSdk: 26
                    minSdk: 26
                """
            ),
        )
    }

    @Test
    fun `an error at several settings names the key of each version`() {
        writeCatalog(
            """
            [versions]
            jdk = "26"
            kotlin = "2.3.10"
            """
        )
        val problem = readProblems(
            $$"""
            product: jvm/app
            settings:
              kotlin:
                version: $libs.versions.kotlin
              jvm:
                jdk:
                  version: $libs.versions.jdk
            """
        ).single()

        assertContains(problem, $$"module.yaml:4:14 (2.3.10 from $libs.versions.kotlin)")
        assertContains(problem, $$"module.yaml:7:16 (26 from $libs.versions.jdk)")
    }

    @Test
    fun `a version without quotes is an error where a module uses it`() {
        writeCatalog(
            """
            [versions]
            jdk = 21

            [libraries]
            by-reference = { module = "com.example:by-reference", version.ref = "jdk" }
            inline = { module = "com.example:inline", version = 1.0 }
            """
        )
        assertEquals(
            [
                $$"module.yaml:5:16: `$libs.versions.jdk` cannot be used: the version of `jdk` at " +
                        "libs.versions.toml:2 has to be a quoted string, such as `\"1.2.3\"`.",
                $$"module.yaml:7:5: `$libs.by.reference` cannot be used: the version of `jdk` at " +
                        "libs.versions.toml:2 has to be a quoted string, such as `\"1.2.3\"`.",
                $$"module.yaml:8:5: `$libs.inline` cannot be used: the version of `inline` at " +
                        "libs.versions.toml:6 has to be a quoted string, such as `\"1.2.3\"`.",
            ],
            readProblems(
                $$"""
                product: jvm/app
                settings:
                  jvm:
                    jdk:
                      version: $libs.versions.jdk
                dependencies:
                  - $libs.by.reference
                  - $libs.inline
                """
            ),
        )
    }

    @Test
    fun `a catalog with another name is recognised when all its versions are rich`() {
        writeCatalog(
            """
            [versions]
            linter = { strictly = "1.23.8" }
            """
        )
        assertEquals(
            [
                $$"module.yaml:4:18: `$company.versions.linter` cannot be used: `linter` at libs.versions.toml:2 " +
                        "has a rich version. Only plain versions such as `1.2.3` are supported.",
            ],
            readLinterSettings(version = $$"$company.versions.linter", catalogName = "company").problems,
        )
    }

    @Test
    fun `a rich version is an error where a setting uses it`() {
        writeCatalog(
            """
            [versions]
            kotlin = { strictly = "2.3.10" }
            """
        )
        assertEquals(
            [
                $$"module.yaml:4:14: `$libs.versions.kotlin` cannot be used: `kotlin` at libs.versions.toml:2 " +
                        "has a rich version. Only plain versions such as `1.2.3` are supported.",
            ],
            problemsWithKotlinVersion($$"$libs.versions.kotlin"),
        )
    }

    @Test
    fun `a rich version is an error where a module uses its library`() {
        writeCatalog(
            """
            [versions]
            shared = { require = "1.0", reject = ["1.1"] }

            [libraries]
            by-reference = { module = "com.example:by-reference", version.ref = "shared" }
            inline = { module = "com.example:inline", version = { prefer = "1.0" } }
            unused = { module = "com.example:unused", version = { strictly = "1.0" } }
            """
        )
        assertEquals(
            [
                $$"module.yaml:3:5: `$libs.by.reference` cannot be used: `shared` at libs.versions.toml:2 " +
                        "has a rich version. Only plain versions such as `1.2.3` are supported.",
                $$"module.yaml:4:5: `$libs.inline` cannot be used: `inline` at libs.versions.toml:6 " +
                        "has a rich version. Only plain versions such as `1.2.3` are supported.",
            ],
            readProblems(
                $$"""
                product: jvm/app
                dependencies:
                  - $libs.by.reference
                  - $libs.inline
                """
            ),
        )
    }

    @Test
    fun `a catalog written by Gradle is read`() {
        writeCatalog(
            """
            [metadata]
            format.version = "1.1"

            [versions]
            junit = "5.14.5"
            pinned = {strictly = "1.0" }

            [libraries]
            junit-bom = {group = "org.junit", name = "junit-bom", version.ref = "junit" }
            junit-launcher = {group = "org.junit.platform", name = "junit-platform-launcher", version = "" }
            pinned = {group = "com.example", name = "pinned", version.ref = "pinned" }

            [bundles]
            junit = ["junit-bom", "junit-launcher"]

            [plugins]
            jvm = {id = "org.jetbrains.kotlin.jvm", version = "2.3.10" }
            """
        )
        val coordinates = readValidModule(
            $$"""
            product: jvm/app
            dependencies:
              - bom: $libs.junit.bom
              - $libs.junit.launcher
            """
        ).mavenCoordinates()

        assertContains(coordinates, "org.junit:junit-bom:5.14.5")
        assertContains(coordinates, "org.junit.platform:junit-platform-launcher")
    }

    private fun writeCatalog(content: String) =
        (testProjectDir / "libs.versions.toml").writeText(content.trimIndent())

    private fun writeModule(content: String) =
        (testProjectDir / "module.yaml").writeText(content.trimIndent())

    private fun problemsWithKotlinVersion(version: String): List<String> = readProblems(
        """
        product: jvm/app
        settings:
          kotlin:
            version: $version
        """
    )

    private fun readProblems(moduleContent: String): List<String> = readModule(moduleContent).problems

    private fun readValidModule(moduleContent: String): AmperModule {
        val result = readModule(moduleContent)
        assertEquals([], result.problems)
        return result.module
    }

    private fun readModule(moduleContent: String): ReadModule {
        writeModule(moduleContent)
        val problemReporter = CollectingProblemReporter()
        val model = context(problemReporter) {
            val projectContext = readTestProjectContext(testProjectDir)
            runBlocking { projectContext.doReadProjectModel(pluginData = [], mavenPluginXmls = []) }
        }
        return ReadModule(
            module = model.modules.single(),
            problems = problemReporter.renderedProblems(),
        )
    }

    private class ReadModule(val module: AmperModule, val problems: List<String>)

    private fun readLinterSettings(version: String, catalogName: String): ReadLinterSettings {
        writeModule(
            """
            product: jvm/lib
            plugins:
              linter:
                toolVersion: $version
            """
        )
        val catalog = parseGradleVersionCatalog(
            testProjectDir / "libs.versions.toml",
            FileContentProvider.FromDisk,
            catalogName = catalogName,
        )
        val problemReporter = CollectingProblemReporter()
        val tree = context(
            problemReporter,
            FileContentProvider.FromDisk,
            AmperFrontendProjectRoot(testProjectDir),
            YamlDocumentsCache(),
        ) {
            readTree(
                file = testProjectDir / "module.yaml",
                declaration = SchemaTypingContext(pluginData = [linterPlugin()]).moduleDeclaration,
                catalogVersionsMode = CatalogVersionsParsingMode.TakeFrom(checkNotNull(catalog)),
            )
        }
        return ReadLinterSettings(tree, problemReporter.renderedProblems())
    }

    private class ReadLinterSettings(val tree: TreeNode, val problems: List<String>)

    private fun CollectingProblemReporter.renderedProblems(): List<String> =
        problems.map { renderMessage(it).replace("$testProjectDir/", "") }

    private fun AmperModule.mavenCoordinates(): List<String> = fragments
        .filter { !it.isTest }
        .flatMap { it.externalDependencies }
        .filterIsInstance<MavenDependencyBase>()
        .map { it.coordinates.toString() }

    private fun TreeNode.stringValues(): List<String> = buildList {
        visitNodes { if (it is StringNode) add(it.value) }
    }

    private fun linterPlugin(): PluginData {
        val settingsClass = PluginData.SchemaName("com.example", ["LinterSettings"])
        return PluginData(
            id = PluginData.Id("linter"),
            pluginSettingsSearchResult = PluginSettingsSearchResult.Success(settingsClass),
            source = PluginData.Source.Local(testProjectDir / "linter"),
            declarations = PluginData.Declarations(
                classes = [
                    PluginData.ClassData(
                        name = settingsClass,
                        properties = [PluginData.ClassData.Property("toolVersion", PluginData.Type.StringType())],
                    ),
                ],
            ),
        )
    }
}
