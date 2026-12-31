package org.jetbrains.amper.frontend.schema

import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.FileContentProvider
import org.jetbrains.amper.frontend.MavenDependencyBase
import org.jetbrains.amper.frontend.aomBuilder.doReadProjectModel
import org.jetbrains.amper.frontend.aomBuilder.readEffectiveCatalogForTemplate
import org.jetbrains.amper.frontend.catalogs.readFetchedFile
import org.jetbrains.amper.frontend.helpers.FrontendTestCaseBase
import org.jetbrains.amper.frontend.helpers.readTestProjectContext
import org.jetbrains.amper.frontend.messages.renderMessage
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import kotlin.io.path.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class ImportedCatalogsTest : FrontendTestCaseBase(Path("testResources") / "catalogs") {

    private val problemReporter = CollectingProblemReporter()

    @Test
    fun `modules and templates use imported catalogs next to the project's own`() {
        writeProject(modules = ["app"], catalogs = ["company", "my-team"])
        write("company.toml", "[versions]\nkotlin = \"2.3.10\"\n[libraries]\nktor-client-core = \"com.example:ktor:3.2.1\"")
        write("my-team.toml", "[libraries]\ntools = \"com.example:tools:1.0\"")
        write("libs.versions.toml", "[versions]\ncompose = \"1.10.1\"\n[libraries]\nown = \"com.example:own:2.0\"")
        write(
            "shared.module-template.yaml",
            $$"""
            dependencies:
              - $company.ktor.client.core
            settings:
              kotlin:
                version: $company.versions.kotlin
              compose:
                enabled: true
                version: $libs.versions.compose
            """,
        )
        write(
            "app/module.yaml",
            $$"""
            product: jvm/app
            apply:
              - ../shared.module-template.yaml
            dependencies:
              - $my-team.tools
              - $libs.own
              - $kotlin.reflect
            """,
        )

        val app = readModules().single()

        assertEquals([], problems())
        val settings = app.leafFragments.first().settings
        assertEquals("2.3.10", settings.kotlin.version.notation)
        assertEquals("1.10.1", settings.compose.version)
        val dependencies = app.fragments.flatMap { it.externalDependencies }
            .filterIsInstance<MavenDependencyBase>()
            .map { it.coordinates.toString() }
        assertContains(dependencies, "com.example:ktor:3.2.1")
        assertContains(dependencies, "com.example:tools:1.0")
        assertContains(dependencies, "com.example:own:2.0")
        assertContains(dependencies, "org.jetbrains.kotlin:kotlin-reflect:2.3.10")
    }

    @Test
    fun `a template read by itself sees the imported catalogs`() {
        writeProject(modules = ["app"], catalogs = ["company"])
        write("app/module.yaml", "product: jvm/app")
        write("company.toml", "[versions]\nkotlin = \"2.3.10\"\n[libraries]\nktor = \"com.example:ktor:3.2.1\"")
        write("shared.module-template.yaml", $$"settings:\n  kotlin:\n    version: $company.versions.kotlin")

        val catalog = context(problemReporter) {
            val project = readTestProjectContext(testProjectDir)
            project.readEffectiveCatalogForTemplate(testProjectDir / "shared.module-template.yaml", project.catalogs())
        }

        assertEquals([], problems())
        assertEquals("com.example:ktor:3.2.1", catalog.findInCatalog("company.ktor")?.value)
        assertEquals("org.jetbrains.kotlin:kotlin-reflect:2.3.10", catalog.findInCatalog("kotlin.reflect")?.value)
    }

    @Test
    fun `an unknown catalog or key in a template is one error for all modules`() {
        writeProject(modules = ["app", "lib"], catalogs = ["company"])
        write("company.toml", "[versions]\nkotlin = \"2.3.10\"")
        write(
            "shared.module-template.yaml",
            $$"""
            dependencies:
              - $company.ktor
              - $compny.ktor
            settings:
              kotlin:
                version: $company.versions.kotln
                ksp:
                  version: $compny.versions.ksp
            """,
        )
        ["app", "lib"].forEach {
            write("$it/module.yaml", "product: jvm/lib\napply:\n  - ../shared.module-template.yaml")
        }

        val _ = readModules()

        assertEquals(
            [
                "shared.module-template.yaml:2:5: No catalog value for the key `company.ktor`",
                "shared.module-template.yaml:3:5: No catalog value for the key `compny.ktor`",
                "shared.module-template.yaml:6:14: No catalog version for the key `company.versions.kotln`",
                "shared.module-template.yaml:8:16: No catalog version for the key `compny.versions.ksp`",
            ],
            problems().sorted(),
        )
    }

    @Test
    fun `the names of the project's catalog and of the built-in ones are taken`() {
        write(
            "module.yaml",
            """
            product: jvm/app
            settings:
              compose: enabled
              ktor: enabled
              springBoot: enabled
              kotlin:
                serialization: enabled
                rpc: enabled
                dataframe: enabled
            """,
        )
        write("libs.versions.toml", "[libraries]\nown = \"com.example:own:2.0\"")
        val takenNames = readModules().single().usedCatalog.entries.keys.map { it.substringBefore('.') }.distinct()
        assertEquals([], problems())
        assertContains(takenNames, "libs")
        assertContains(takenNames, "kotlin")

        writeProject(modules = [], catalogs = takenNames)

        assertEquals(
            takenNames.mapIndexed { index, name ->
                "project.yaml:${2 + index * 3}:3: A catalog cannot be named `$name`, because `$$name` already is " +
                        "the catalog of the project or a built-in one. Choose another name."
            },
            problemsOfProjectFile(),
        )
    }

    @ParameterizedTest
    @ValueSource(strings = ["my.company", "1company", "my company"])
    fun `a name that a reference cannot hold is refused`(name: String) {
        write("module.yaml", "product: jvm/app")
        writeProject(modules = [], catalogs = [name])

        assertEquals(
            [
                "project.yaml:2:3: A catalog cannot be named `$name`. Start its name with a letter, and use only " +
                        "letters, digits, `-` and `_`.",
            ],
            problemsOfProjectFile(),
        )
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "company-catalog", "com.example:company-catalog", "com.example:company-catalog:", "com.example::1.2.0",
            "com.example:company-catalog:1.2.0:extra", "com.example:company catalog:1.2.0",
        ]
    )
    fun `coordinates in another form are refused`(coordinates: String) {
        assertEquals(
            [
                "project.yaml:3:11: `$coordinates` does not name a published catalog. Write its coordinates as " +
                        "`group:artifact:version`, for example `com.example:company-catalog:1.2.0`.",
            ],
            problemsOfImport("from: '$coordinates'\n    repository: https://repo.example.com/maven"),
        )
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "[1.0,2.0)", "1.+", "+", "latest.release", "LATEST", "RELEASE", "1.2.0-SNAPSHOT", $$"$libs.versions.company",
        ]
    )
    fun `a version that can change is refused`(version: String) {
        assertEquals(
            [
                "project.yaml:3:11: The version of `com.example:catalog:$version` is not exact. Set one that always " +
                        "stands for the same catalog, for example `1.2.0`.",
            ],
            problemsOfImport("from: 'com.example:catalog:$version'\n    repository: https://repo.example.com/maven"),
        )
    }

    @Test
    fun `coordinates and repository are required`() {
        assertContains(problemsOfImport("from: com.example:catalog:1.2.0").single(), "repository")
        assertContains(problemsOfImport("repository: https://repo.example.com/maven").single(), "from")
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "[metadata]\nformat.version = \"1.1\""])
    fun `a file that is no catalog is one error at the import`(content: String) {
        writeProject(modules = [], catalogs = ["company"])
        write("module.yaml", $$"product: jvm/app\ndependencies: [$company.ktor, $company.tools]")
        write("company.toml", content)

        context(problemReporter) {
            assertEquals([], readTestProjectContext(testProjectDir).catalogs())
        }

        assertEquals(
            [
                "project.yaml:3:11: The file for `com.example:company:1.2.0` in the repository " +
                        "https://repo.example.com/maven is not a version catalog, because it has no valid " +
                        "`[versions]` or `[libraries]`. It was downloaded to company.toml",
            ],
            problems(),
        )
    }

    @ParameterizedTest
    @CsvSource(
        "<html></html>, 1, 'Unexpected ''<'', expected a key, a table key, a newline, or end-of-input'",
        "'[versions\nkotlin = \"2.3.10\"', 1, 'Unexpected end of line, expected ]'",
        "'[versions]\nkotlin = \"2.3.10\"\n[plugins]\nksp = ', 4, 'Unexpected end of input, expected a value'",
    )
    fun `a syntax error in a catalog is named with its line`(content: String, line: Int, reason: String) {
        write("module.yaml", "product: jvm/app")
        writeProject(modules = [], catalogs = ["company"])
        write("company.toml", content)

        context(problemReporter) {
            assertEquals([], readTestProjectContext(testProjectDir).catalogs())
        }

        assertEquals(
            [
                "project.yaml:3:11: The file for `com.example:company:1.2.0` in the repository " +
                        "https://repo.example.com/maven is not a version catalog, because line $line is not valid " +
                        "TOML: $reason. It was downloaded to company.toml",
            ],
            problems(),
        )
    }

    @ParameterizedTest
    @ValueSource(strings = ["[plugins]\nksp = \"com.example.ksp:1.0\"", "[bundles]\nall = []"])
    fun `a catalog with only parts that the project cannot use is no error`(content: String) {
        write("module.yaml", "product: jvm/app")
        writeProject(modules = [], catalogs = ["company"])
        write("company.toml", content)

        val _ = readModules()

        assertEquals([], problems())
    }

    @Test
    fun `a library that is no coordinates is an error at its reference`() {
        writeProject(modules = [], catalogs = ["company"])
        write("module.yaml", $$"product: jvm/app\ndependencies:\n  - $company.tools\n  - $company.spaced")
        write("company.toml", "[libraries]\ntools = \"onlyone\"\nspaced = \"com.example:my tools:1.0\"")

        val _ = readModules()

        assertEquals(
            [
                $$"module.yaml:3:5: `$company.tools` cannot be used, because of `onlyone` at company.toml:2: Maven " +
                        "coordinates `onlyone` should contain at least two parts separated by `:`, but got `1`",
                $$"module.yaml:4:5: `$company.spaced` cannot be used, because of `com.example:my tools:1.0` at " +
                        "company.toml:3: Maven coordinates should not contain spaces",
            ],
            problems(),
        )
    }

    private fun writeProject(modules: List<String>, catalogs: List<String>) = write(
        "project.yaml",
        buildString {
            appendLine("catalogs:")
            for (name in catalogs) {
                appendLine("  $name:")
                appendLine("    from: com.example:${name.replace(' ', '-')}:1.2.0")
                appendLine("    repository: https://repo.example.com/maven")
            }
            appendLine("modules: $modules")
        },
    )

    private fun write(path: String, content: String) {
        (testProjectDir / path).createParentDirectories().writeText(content.trimIndent())
    }

    private fun readModules(): List<AmperModule> = context(problemReporter) {
        val project = readTestProjectContext(testProjectDir)
        runBlocking {
            project.doReadProjectModel(
                pluginData = [],
                mavenPluginXmls = [],
                fetchedCatalogs = project.catalogs(),
            )
        }.modules
    }

    context(_: CollectingProblemReporter)
    private fun AmperProjectContext.catalogs() = context(FileContentProvider.FromDisk) {
        importedCatalogs.mapNotNull { it.readFetchedFile(testProjectDir / "${it.name}.toml") }
    }

    private fun problemsOfImport(entry: String): List<String> {
        write("module.yaml", "product: jvm/app")
        write("project.yaml", "catalogs:\n  company:\n    $entry\n")
        return problemsOfProjectFile()
    }

    private fun problemsOfProjectFile(): List<String> {
        val reporter = CollectingProblemReporter()
        context(reporter) { val _ = readTestProjectContext(testProjectDir) }
        return reporter.rendered()
    }

    private fun problems() = problemReporter.rendered()

    private fun CollectingProblemReporter.rendered() =
        problems.map { renderMessage(it).replace("$testProjectDir/", "") }
}
