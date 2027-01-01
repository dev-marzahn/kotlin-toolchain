package org.jetbrains.amper.frontend.schema

import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.MavenDependencyBase
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.PublishedPluginJar
import org.jetbrains.amper.frontend.ResolutionRepository
import org.jetbrains.amper.frontend.aomBuilder.doReadProjectModel
import org.jetbrains.amper.frontend.aomBuilder.plugins.PluginDiagnosticId
import org.jetbrains.amper.frontend.aomBuilder.readEffectiveCatalogForTemplate
import org.jetbrains.amper.frontend.helpers.FrontendTestCaseBase
import org.jetbrains.amper.frontend.helpers.readTestProjectContext
import org.jetbrains.amper.frontend.messages.renderMessage
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.frontend.project.FetchedPlugin
import org.jetbrains.amper.frontend.project.diagnoseTakenPluginIds
import org.jetbrains.amper.frontend.schema.kotlin.ExplicitApiMode
import org.jetbrains.amper.frontend.serialization.YamlTheme
import org.jetbrains.amper.frontend.serialization.serializeAsAmperYaml
import org.jetbrains.amper.frontend.tree.IntNode
import org.jetbrains.amper.plugins.schema.model.Defaults
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.plugins.schema.model.PluginSettingsSearchResult
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.problems.reporting.Level
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.appendText
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.isRegularFile
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs

class PublishedPluginsTest : FrontendTestCaseBase(Path("testResources") / "plugins") {

    private val problemReporter = CollectingProblemReporter()

    @Test
    fun `only a module that enables the plugin gets its template`() {
        writeProject(modules = ["app", "lib"], plugins = ["code-check"])
        writePluginTemplate(
            "code-check",
            """
            dependencies:
              - com.example:check-annotations:1.0
            settings:
              kotlin:
                allWarningsAsErrors: true
            """,
        )
        write("app/module.yaml", "product: jvm/lib\nplugins:\n  code-check: enabled")
        write("lib/module.yaml", "product: jvm/lib\nplugins:\n  code-check:\n    enabled: false")

        val [app, lib] = readModules()

        assertEquals([], problems())
        assertEquals(true, app.mainSettings().kotlin.allWarningsAsErrors)
        assertContains(app.mavenDependencies(), "com.example:check-annotations:1.0")
        assertContains(app.shownSettings(), "allWarningsAsErrors: true  # code-check.module-template.yaml")
        assertEquals(false, lib.mainSettings().kotlin.allWarningsAsErrors)
        assertEquals([], lib.mavenDependencies().filter { it.startsWith("com.example") })
    }

    @Test
    fun `what the module and its own templates set wins`() {
        writeProject(modules = ["app"], plugins = ["code-check"])
        writePluginTemplate(
            "code-check",
            """
            settings:
              kotlin:
                languageVersion: 2.1
                apiVersion: 2.1
                progressiveMode: true
            """,
        )
        write("shared.module-template.yaml", "settings:\n  kotlin:\n    languageVersion: 2.2")
        write(
            "app/module.yaml",
            """
            product: jvm/lib
            apply:
              - ../shared.module-template.yaml
            plugins:
              code-check: enabled
            settings:
              kotlin:
                apiVersion: 2.2
            """,
        )

        val kotlin = readModules().single().mainSettings().kotlin

        assertEquals([], problems())
        assertEquals("2.2", kotlin.languageVersion?.notation)
        assertEquals("2.2", kotlin.apiVersion?.notation)
        assertEquals(true, kotlin.progressiveMode)
    }

    @Test
    fun `what the module sets for all wins over what the template sets for tests or a platform`() {
        writeProject(modules = ["app"], plugins = ["code-check"])
        writePluginTemplate(
            "code-check",
            """
            test-settings:
              kotlin:
                languageVersion: 2.1
                progressiveMode: true
            settings@jvm:
              kotlin:
                explicitApi: warning
            """,
        )
        write(
            "app/module.yaml",
            """
            product: jvm/lib
            plugins:
              code-check: enabled
            settings:
              kotlin:
                languageVersion: 2.2
                explicitApi: strict
            """,
        )

        val app = readModules().single()

        assertEquals([], problems())
        assertEquals(ExplicitApiMode.Strict, app.mainSettings().kotlin.explicitApi)
        assertEquals("2.2", app.testSettings().kotlin.languageVersion?.notation)
        assertEquals(true, app.testSettings().kotlin.progressiveMode)
        assertEquals(false, app.mainSettings().kotlin.progressiveMode)
    }

    @Test
    fun `what the module sets for tests wins over what the template sets for a platform`() {
        writeProject(modules = ["app"], plugins = ["code-check"])
        writePluginTemplate("code-check", "settings@jvm:\n  kotlin:\n    explicitApi: warning")
        write(
            "app/module.yaml",
            """
            product: jvm/lib
            plugins:
              code-check: enabled
            test-settings:
              kotlin:
                explicitApi: strict
            """,
        )

        val app = readModules().single()

        assertEquals([], problems())
        assertEquals(ExplicitApiMode.Warning, app.mainSettings().kotlin.explicitApi)
        assertEquals(ExplicitApiMode.Strict, app.testSettings().kotlin.explicitApi)
        assertContains(app.shownSettings(app.testSettings()), "explicitApi: strict  # module.yaml")
    }

    @Test
    fun `what a template of the project sets for a platform wins over what the plugin's template sets for tests`() {
        writeProject(modules = ["app"], plugins = ["code-check"])
        writePluginTemplate(
            "code-check",
            "test-settings:\n  kotlin:\n    explicitApi: warning\n    progressiveMode: true",
        )
        write("shared.module-template.yaml", "settings@jvm:\n  kotlin:\n    explicitApi: strict")
        write(
            "app/module.yaml",
            "product: jvm/lib\napply: [../shared.module-template.yaml]\nplugins:\n  code-check: enabled",
        )

        val app = readModules().single()

        assertEquals([], problems())
        assertEquals(ExplicitApiMode.Strict, app.mainSettings().kotlin.explicitApi)
        assertEquals(ExplicitApiMode.Strict, app.testSettings().kotlin.explicitApi)
        assertEquals(true, app.testSettings().kotlin.progressiveMode)
    }

    @Test
    fun `where platform groups overlap the module wins, and elsewhere the template applies`() {
        writeProject(modules = ["app"], plugins = ["code-check"])
        writePluginTemplate("code-check", "settings@native:\n  kotlin:\n    explicitApi: warning")
        write(
            "app/module.yaml",
            """
            product:
              type: kmp/lib
              platforms: [jvm, linuxX64, macosArm64]
            aliases:
              - jvmAndLinux: [jvm, linuxX64]
            plugins:
              code-check: enabled
            settings@jvmAndLinux:
              kotlin:
                explicitApi: strict
            """,
        )

        val app = readModules().single()

        assertEquals([], problems())
        assertEquals(ExplicitApiMode.Strict, app.mainSettings(Platform.JVM).kotlin.explicitApi)
        assertEquals(ExplicitApiMode.Strict, app.mainSettings(Platform.LINUX_X64).kotlin.explicitApi)
        assertEquals(ExplicitApiMode.Warning, app.mainSettings(Platform.MACOS_ARM64).kotlin.explicitApi)
    }

    @Test
    fun `the template takes libraries of the toolchain in the version of the module`() {
        writeProject(modules = ["app"], plugins = ["code-check"])
        writePluginTemplate("code-check", $$"dependencies:\n  - $kotlin.reflect")
        write(
            "app/module.yaml",
            "product: jvm/lib\nplugins:\n  code-check: enabled\nsettings:\n  kotlin:\n    version: 2.3.10",
        )

        val app = readModules().single()

        assertEquals([], problems())
        assertContains(app.mavenDependencies(), "org.jetbrains.kotlin:kotlin-reflect:2.3.10")
    }

    @Test
    fun `a template of the project can enable the plugin, and a module can disable it again`() {
        writeProject(modules = ["app", "lib"], plugins = ["code-check"])
        writePluginTemplate("code-check", "settings:\n  kotlin:\n    allWarningsAsErrors: true")
        write("shared.module-template.yaml", "plugins:\n  code-check: enabled")
        write("app/module.yaml", "product: jvm/lib\napply: [../shared.module-template.yaml]")
        write(
            "lib/module.yaml",
            "product: jvm/lib\napply: [../shared.module-template.yaml]\nplugins:\n  code-check:\n    enabled: false",
        )

        val [app, lib] = readModules()

        assertEquals([], problems())
        assertEquals(true, app.mainSettings().kotlin.allWarningsAsErrors)
        assertEquals(false, lib.mainSettings().kotlin.allWarningsAsErrors)
    }

    @Test
    fun `a template read by itself sees the catalog that the template of its plugin enables`() {
        writeProject(modules = ["app"], plugins = ["code-check"])
        writePluginTemplate("code-check", "settings:\n  ktor:\n    enabled: true\n    version: 3.2.1")
        write("app/module.yaml", "product: jvm/lib")
        write("shared.module-template.yaml", "plugins:\n  code-check: enabled")

        val catalog = context(problemReporter) {
            val project = readTestProjectContext(testProjectDir)
            project.readEffectiveCatalogForTemplate(
                testProjectDir / "shared.module-template.yaml",
                fetchedPlugins = project.fetchedPlugins(),
            )
        }

        assertEquals([], problems())
        assertEquals("io.ktor:ktor-client-core:3.2.1", catalog.findInCatalog("ktor.client.core")?.value)
    }

    @Test
    fun `the settings of the plugin are checked`() {
        writeProject(modules = ["app"], plugins = ["code-check"])
        write(
            "app/module.yaml",
            """
            product: jvm/lib
            plugins:
              code-check:
                enabled: true
                maxProblems: many
                maxProblem: 3
            """,
        )

        val _ = readModules()

        assertEquals(
            [
                "app/module.yaml:5:18: Expected: integer",
                "app/module.yaml:6:5: Unknown property `maxProblem` (inferred type `integer`) in " +
                        "`CheckSettings`",
            ],
            problems(),
        )
    }

    @Test
    fun `each module that enables the plugin gets its tasks, checks and commands with its own settings`() {
        writeProject(modules = ["app", "lib", "other"], plugins = ["code-check"])
        write("app/module.yaml", "product: jvm/lib\nplugins:\n  code-check:\n    enabled: true\n    maxProblems: 3")
        write("lib/module.yaml", "product: jvm/lib\nplugins:\n  code-check: enabled")
        write("other/module.yaml", "product: jvm/lib")

        val [app, lib, other] = readModules()

        assertEquals([], problems())
        assertEquals([":app:check@code-check with 3 problems"], app.tasksWithProblemLimit())
        assertEquals([":lib:check@code-check with 0 problems"], lib.tasksWithProblemLimit())
        assertEquals([], other.tasksWithProblemLimit())
        assertEquals([":app:check@code-check"], app.checksFromPlugins.map { it.performedBy.value })
        assertEquals([":app:check@code-check"], app.customCommandsFromPlugins.map { it.performedBy.value })
        assertEquals([], other.checksFromPlugins)
    }

    @Test
    fun `settings for a plugin that the module does not enable are a warning`() {
        writeProject(modules = ["app"], plugins = ["code-check"])
        write("app/module.yaml", "product: jvm/lib\nplugins:\n  code-check:\n    maxProblems: 3")

        val app = readModules().single()

        assertEquals([], app.tasksFromPlugins)
        val warning = problemReporter.problems.single()
        assertEquals(PluginDiagnosticId.PluginNotEnabledButConfigured, warning.diagnosticId)
        assertEquals(Level.Warning, warning.level)
        assertContains(problems().single(), "app/module.yaml:4:5")
    }

    @Test
    fun `an ID that another plugin of the project has is an error at the coordinates`() {
        writeProject(modules = ["local-check"], plugins = ["local-check", "code-check", "code-check"])
        (testProjectDir / "project.yaml").appendText("\nplugins: [./local-check]")
        write("local-check/module.yaml", "product: jvm/amper-plugin")

        context(problemReporter) {
            val project = readTestProjectContext(testProjectDir)
            project.diagnoseTakenPluginIds(project.fetchedPlugins())
        }

        assertEquals(
            [
                "project.yaml:2:11: The plugin `com.example:local-check:1.2.0` has the ID `local-check`, which " +
                        "`local-check/module.yaml` already has. Remove one of the two, because each plugin of a " +
                        "project needs its own ID.",
                "project.yaml:6:11: The plugin `com.example:code-check:1.2.0` has the ID `code-check`, which " +
                        "`com.example:code-check:1.2.0` already has. Remove one of the two, because each plugin of " +
                        "a project needs its own ID.",
            ],
            problems(),
        )
    }

    @Test
    fun `coordinates that are not exact are refused`() {
        write("module.yaml", "product: jvm/lib")
        write(
            "project.yaml",
            """
            publishedPlugins:
              - from: com.example:code-check
                repository: https://repo.example.com/maven
              - from: com.example:code-check:1.+
                repository: https://repo.example.com/maven
            """,
        )

        context(problemReporter) { val _ = readTestProjectContext(testProjectDir) }

        assertEquals(
            [
                "project.yaml:2:11: `com.example:code-check` does not name a published plugin. Write its coordinates " +
                        "as `group:artifact:version`, for example `com.example:code-check:1.2.0`.",
                "project.yaml:4:11: The version of `com.example:code-check:1.+` is not exact. Set one that always " +
                        "stands for the same plugin, for example `1.2.0`.",
            ],
            problems(),
        )
    }

    private fun writeProject(modules: List<String>, plugins: List<String>) = write(
        "project.yaml",
        buildString {
            appendLine("publishedPlugins:")
            for (plugin in plugins) {
                appendLine("  - from: com.example:$plugin:1.2.0")
                appendLine("    repository: https://repo.example.com/maven")
            }
            appendLine("modules: $modules")
        },
    )

    private fun write(path: String, content: String) {
        (testProjectDir / path).createParentDirectories().writeText(content.trimIndent())
    }

    private fun writePluginTemplate(pluginId: String, content: String) =
        write("build/$pluginId.module-template.yaml", content)

    private fun readModules(): List<AmperModule> = context(problemReporter) {
        val project = readTestProjectContext(testProjectDir)
        runBlocking {
            project.doReadProjectModel(
                pluginData = [],
                mavenPluginXmls = [],
                fetchedPlugins = project.fetchedPlugins(),
            )
        }.modules
    }

    private fun AmperProjectContext.fetchedPlugins(): List<FetchedPlugin> = publishedPluginReferences.map { reference ->
        val id = reference.coordinates.artifactId
        write(
            "build/$id.plugin.yaml",
            $$"""
            tasks:
              check:
                action: !com.example.check
                  maxProblems: ${pluginSettings.maxProblems}
            checks:
              - check
            commands:
              - check
            """,
        )
        FetchedPlugin(
            source = PublishedPluginJar(
                coordinates = reference.coordinates,
                repository = ResolutionRepository(reference.repository.id, reference.repository.url),
                pluginYaml = testProjectDir / "build/$id.plugin.yaml",
            ),
            data = pluginData(id, source = PluginData.Source.Published(reference.coordinates.toString())),
            moduleTemplate = (testProjectDir / "build/$id.module-template.yaml").takeIf(Path::isRegularFile),
        )
    }

    private fun pluginData(id: String, source: PluginData.Source): PluginData {
        val settingsClass = PluginData.SchemaName("com.example", ["CheckSettings"])
        val maxProblems = PluginData.ClassData.Property(
            name = "maxProblems",
            type = PluginData.Type.IntType(),
            default = Defaults.IntDefault(0),
        )
        return PluginData(
            id = PluginData.Id(id),
            pluginSettingsSearchResult = PluginSettingsSearchResult.Success(settingsClass),
            source = source,
            declarations = PluginData.Declarations(
                classes = [PluginData.ClassData(name = settingsClass, properties = [maxProblems])],
                tasks = [
                    PluginData.TaskInfo(
                        syntheticType = PluginData.ClassData(
                            name = PluginData.SchemaName("com.example", ["check"]),
                            properties = [maxProblems],
                        ),
                        jvmFunctionClassName = "com.example.CheckKt",
                        jvmFunctionName = "check",
                    ),
                ],
            ),
        )
    }

    private fun AmperModule.mainSettings(platform: Platform = Platform.JVM) =
        leafFragments.single { it.platform == platform && !it.isTest }.settings

    private fun AmperModule.testSettings() = leafFragments.single { it.platform == Platform.JVM && it.isTest }.settings

    private fun AmperModule.tasksWithProblemLimit(): List<String> = tasksFromPlugins.map { task ->
        val limit = assertIs<IntNode>(task.actionArguments.refinedChildren.getValue("maxProblems").value).value
        "${task.backendTaskId.value} with $limit problems"
    }

    private fun AmperModule.mavenDependencies(): List<String> = fragments.flatMap { it.externalDependencies }
        .filterIsInstance<MavenDependencyBase>()
        .map { it.coordinates.toString() }

    private fun AmperModule.shownSettings(settings: Settings = mainSettings()): String = settings.serializeAsAmperYaml(
        productType = type,
        contexts = setOf(Platform.JVM),
        theme = object : YamlTheme {
            override fun colorize(text: String, type: YamlTheme.SpecialElementType) = text
        },
    )

    private fun problems() = problemReporter.problems.map { renderMessage(it).replace("$testProjectDir/", "") }
}
