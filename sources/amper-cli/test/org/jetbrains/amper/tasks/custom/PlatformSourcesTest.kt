package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.cli.context.AmperBuildOutputRoot
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Fragment
import org.jetbrains.amper.frontend.LocalPluginModule
import org.jetbrains.amper.frontend.api.SchemaNode
import org.jetbrains.amper.frontend.contexts.EmptyContexts
import org.jetbrains.amper.frontend.plugins.PlatformSourcesRequest
import org.jetbrains.amper.frontend.plugins.TaskFromPluginDescription
import org.jetbrains.amper.frontend.plugins.TaskFromPluginDescription.ModuleSourcesRequest
import org.jetbrains.amper.frontend.plugins.generated.ShadowCompilationType
import org.jetbrains.amper.frontend.plugins.generated.ShadowModuleSources
import org.jetbrains.amper.frontend.plugins.generated.ShadowPlatform
import org.jetbrains.amper.frontend.plugins.generated.ShadowPlatformSources
import org.jetbrains.amper.frontend.plugins.generated.ShadowSourcesKind
import org.jetbrains.amper.frontend.TaskId
import org.jetbrains.amper.frontend.tree.CompleteObjectNode
import org.jetbrains.amper.frontend.tree.MappingNode
import org.jetbrains.amper.frontend.tree.TreeRefiner
import org.jetbrains.amper.frontend.tree.add
import org.jetbrains.amper.frontend.tree.buildTree
import org.jetbrains.amper.frontend.tree.completeTree
import org.jetbrains.amper.frontend.tree.instance
import org.jetbrains.amper.frontend.tree.invoke
import org.jetbrains.amper.frontend.types.generated.*
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.problems.reporting.NoopProblemReporter
import org.jetbrains.amper.tasks.android.AndroidTestProject
import org.jetbrains.amper.tasks.android.testExecutionContext
import org.jetbrains.amper.tasks.artifacts.JvmResourcesDirArtifact
import org.jetbrains.amper.tasks.artifacts.KotlinJavaSourceDirArtifact
import org.jetbrains.amper.tasks.artifacts.api.Artifact
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.name
import kotlin.test.Test
import kotlin.test.assertEquals

class PlatformSourcesTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `a request without platforms gets the main and test folders of each platform, with the shared ones`() =
        runTestWithMdc {
            val library = library("android, iosArm64")

            assertEquals(
                [
                    "android main: src, src@android, src@shared",
                    "android test: test, test@android, test@shared",
                    "iosArm64 main: src, src@apple, src@ios, src@iosArm64, src@native, src@shared",
                    "iosArm64 test: test, test@apple, test@ios, test@iosArm64, test@native, test@shared",
                ],
                library.resolve(platformSources()),
            )
        }

    @Test
    fun `a request can name platforms, tests and resources`() = runTestWithMdc {
        val library = library("jvm, android")

        assertEquals(
            ["android test: testResources, testResources@android, testResources@shared"],
            library.resolve(
                platformSources(
                    platforms = [ShadowPlatform.Android],
                    compilations = [ShadowCompilationType.Test],
                    kind = ShadowSourcesKind.Resources,
                )
            ),
        )
    }

    @Test
    fun `the main code of an Android app has the folders of every variant`() = runTestWithMdc {
        val app = module(
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.app
            variants:
              smoke:
                basedOn: release
            """
        )

        assertEquals(
            [
                "android main: src, src@debug, src@release, src@smoke",
                "android test: test",
            ],
            app.resolve(platformSources()),
        )
        assertEquals(
            [
                "android main: resources, resources@debug, resources@release, resources@smoke",
                "android test: testResources",
            ],
            app.resolve(platformSources(kind = ShadowSourcesKind.Resources)),
        )
    }

    @Test
    fun `generated folders belong to the platforms and tests they are generated for`() = runTestWithMdc {
        val library = library("jvm, android")
        val generated = [
            library.fragment("common").generated("for-all"),
            library.fragment("android").generated("for-android"),
            library.fragment("jvmTest").generated("for-jvm-test"),
            library.fragment("jvm").generatedResources("resources-for-jvm"),
        ]

        assertEquals(
            [
                "jvm main: for-all, src, src@jvm, src@shared",
                "jvm test: for-jvm-test, test, test@jvm, test@shared",
                "android main: for-all, for-android, src, src@android, src@shared",
                "android test: test, test@android, test@shared",
            ],
            library.resolve(platformSources(includeGenerated = true), generated),
        )
        assertEquals(
            ["jvm main: src, src@jvm, src@shared"],
            library.resolve(
                platformSources(platforms = [ShadowPlatform.Jvm], compilations = [ShadowCompilationType.Main]),
                generated,
            ),
        )
    }

    @Test
    fun `a request for a platform the module doesn't have names the task, the setting and the module`() =
        runTestWithMdc {
            val library = library("android, iosArm64")

            assertEquals(
                [
                    "The task ':library:lint@linter' gets no Kotlin and Java sources of jvm for " +
                            "'tasks.lint.action.code.main', because the module 'library' only has these platforms: " +
                            "android, iosArm64",
                    "The task ':library:lint@linter' gets no resources of js, jvm for " +
                            "'tasks.lint.action.code.all', because the module 'library' only has these platforms: " +
                            "android, iosArm64",
                ],
                library.messages(
                    moduleSources(),
                    platformSources(
                        platforms = [ShadowPlatform.Js, ShadowPlatform.Android, ShadowPlatform.Jvm],
                        kind = ShadowSourcesKind.Resources,
                    ),
                ),
            )
        }

    @Test
    fun `a request that finds its platforms gives no message although no folder exists`() = runTestWithMdc {
        val library = library("jvm, android")

        assertEquals([], library.messages(moduleSources(), platformSources()))
        assertEquals([], library.messages(moduleSources(), platformSources(platforms = [ShadowPlatform.Android])))
    }

    private suspend fun library(platforms: String): AmperModule = module(
        """
        product:
          type: kmp/lib
          platforms: [ $platforms ]
        aliases:
          - shared: [ $platforms ]
        """
    )

    private suspend fun module(yaml: String): AmperModule {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ library ]")
        project.write("library/module.yaml", yaml)
        return project.modules().single()
    }

    private suspend fun AmperModule.resolve(
        node: ShadowPlatformSources,
        generated: List<Artifact> = [],
    ): List<String> {
        val request = PlatformSourcesRequest(node, from = this, propertyLocation = ["sources"])
        val name = PlatformSourcesResolveTask.Name(description(platformSources = [request]), request)
        val task = PlatformSourcesResolveTask(name, request)
        task.injectConsumes(task.consumes.associateWith { selector -> generated.filter(selector::matches) })
        val _ = context(testExecutionContext()) { task.run() }
        return node.sources.map { sources ->
            "${sources.platform.schemaValue} ${sources.compilation.schemaValue}: " +
                    sources.sourceDirectories.map { it.name }.sorted().joinToString()
        }
    }

    private fun AmperModule.messages(
        moduleSources: ShadowModuleSources,
        platformSources: ShadowPlatformSources,
    ): List<String> = description(
        moduleSources = [ModuleSourcesRequest(moduleSources, from = this, propertyLocation = ["code", "main"])],
        platformSources = [PlatformSourcesRequest(platformSources, from = this, propertyLocation = ["code", "all"])],
    ).sourcesOfMissingPlatforms().map { it.message }

    private fun AmperModule.description(
        moduleSources: List<ModuleSourcesRequest> = [],
        platformSources: List<PlatformSourcesRequest>,
    ) = TaskFromPluginDescription(
        name = "lint",
        pluginId = PluginData.Id("linter"),
        enabledIn = this,
        backendTaskId = TaskId.moduleTask(this, "lint@linter"),
        actionClassJvmName = "PluginKt",
        actionFunctionJvmName = "lint",
        actionArguments = localDependency().complete(),
        inputs = [],
        requestedModuleSources = moduleSources,
        requestedPlatformSources = platformSources,
        requestedClasspaths = [],
        requestedPlatformClasspaths = [],
        requestedMergedManifests = [],
        requestedCompilationArtifacts = [],
        outputs = [],
        appVersionFile = null,
        codeSource = LocalPluginModule(this),
        explicitOptOutOfExecutionAvoidance = false,
    )

    private fun moduleSources(): ShadowModuleSources =
        buildTree(DeclarationOfShadowModuleSources) { from(localDependency()) }.completeInstance()

    private fun platformSources(
        platforms: List<ShadowPlatform> = [],
        compilations: List<ShadowCompilationType> = [],
        kind: ShadowSourcesKind = ShadowSourcesKind.KotlinJavaSources,
        includeGenerated: Boolean = false,
    ): ShadowPlatformSources = buildTree(DeclarationOfShadowPlatformSources) {
        from(localDependency())
        platforms { platforms.forEach { add(it) } }
        compilations { compilations.forEach { add(it) } }
        kind(kind)
        includeGenerated(includeGenerated)
    }.completeInstance()

    private fun localDependency(): MappingNode =
        buildTree(DeclarationOfShadowDependencyLocal) { modulePath(tempDir / "library") }

    private inline fun <reified T : SchemaNode> MappingNode.completeInstance(): T = complete().instance<T>()

    private fun MappingNode.complete(): CompleteObjectNode = context(NoopProblemReporter) {
        checkNotNull(TreeRefiner().refineTree(this, EmptyContexts).completeTree())
    }

    private fun AmperModule.fragment(name: String): Fragment = fragments.single { it.name == name }

    private fun Fragment.generated(directory: String) =
        KotlinJavaSourceDirArtifact(AmperBuildOutputRoot(tempDir / "build"), this, tempDir / directory)

    private fun Fragment.generatedResources(directory: String) =
        JvmResourcesDirArtifact(AmperBuildOutputRoot(tempDir / "build"), this, tempDir / directory)
}
