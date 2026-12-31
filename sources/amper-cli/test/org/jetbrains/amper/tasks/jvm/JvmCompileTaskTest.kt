package org.jetbrains.amper.tasks.jvm

import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.frontend.TaskId
import org.jetbrains.amper.tasks.ClasspathElementType
import org.jetbrains.amper.tasks.ClasspathProvider
import org.jetbrains.amper.tasks.DownloadCompilerPluginsTask
import org.jetbrains.amper.tasks.ResolveExternalDependenciesTask
import org.jetbrains.amper.tasks.android.AndroidTestProject
import org.jetbrains.amper.tasks.android.testExecutionContext
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.deleteExisting
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.walk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class JvmCompileTaskTest {
    @TempDir
    lateinit var tempDir: Path

    @ParameterizedTest
    @CsvSource("Kept.java, Deleted.kt", "Kept.kt, Deleted.java")
    fun `deleting the last file of a language removes its classes`(keptFile: String, deletedFile: String) = runTestWithMdc {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app ]")
        project.write(
            "app/module.yaml",
            """
            product: jvm/lib
            settings:
              java:
                compileIncrementally: true
            """,
        )
        project.write("app/src/$keptFile", "class Kept {}")
        project.write("app/src/$deletedFile", "class Deleted {}")
        assertEquals(setOf("Kept.class", "Deleted.class"), compiledClasses(project))

        (tempDir / "app/src" / deletedFile).deleteExisting()

        assertEquals(setOf("Kept.class"), compiledClasses(project))
    }

    @Test
    fun `a variant's resource wins over the module's without incremental compilation`() = runTestWithMdc {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app ]")
        project.write(
            "app/module.yaml",
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.app
              kotlin:
                compileIncrementally: false
            variants:
              smoke:
                basedOn: release
            """,
        )
        project.write("app/resources/greeting.txt", "module")
        project.write("app/resources@smoke/greeting.txt", "smoke")

        assertEquals("smoke", compileWithoutAndroidSdk(project, "compileAndroidSmoke").resource("greeting.txt"))
        assertEquals("module", compileWithoutAndroidSdk(project, "compileAndroidRelease").resource("greeting.txt"))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "-Xplugin=<plugin>",
            "-Xplugin <plugin>",
            "-Xcompiler-plugin=<plugin>",
            "-Xcompiler-plugin <plugin>",
        ],
    )
    fun `a module naming a plugin no native compiler contains is compiled`(arguments: String) = runTestWithMdc {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app ]")
        val plugin = downloadPlugin(project, "dataframe").invariantSeparatorsPathString
        val quotedArguments = arguments.split(" ").map { "\"${it.replace("<plugin>", plugin)}\"" }
        project.write(
            "app/module.yaml",
            """
            product: jvm/lib
            settings:
              kotlin:
                freeCompilerArgs: $quotedArguments
            """,
        )
        project.write("app/src/Page.kt", "class Page")

        assertEquals(setOf("Page.class"), compiledClasses(project))
    }

    @ParameterizedTest
    @CsvSource(
        "jvm/lib, jvm: {}, compileJvm",
        "android/app, android: { applicationId: com.example.app }, compileAndroidDebug",
    )
    fun `a replaced plugin jar compiles the module that names it again`(
        product: String,
        platformSettings: String,
        compileTask: String,
    ) = runTestWithMdc {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app ]")
        val pluginChangingNothing = downloadPlugin(project, "dataframe")
        val pluginChangingAssertions = downloadPlugin(project, "powerAssert")
        val plugin = pluginChangingNothing.copyTo(tempDir / "plugin.jar")
        project.write(
            "app/module.yaml",
            """
            product: $product
            settings:
              $platformSettings
              kotlin:
                freeCompilerArgs:
                  - "-Xplugin=${plugin.invariantSeparatorsPathString}"
                  - "-P"
                  - "plugin:org.jetbrains.kotlin.powerassert:function=kotlin.assert"
            """,
        )
        project.write("app/src/Page.kt", "class Page { fun check(title: String) = assert(title.length == 3) }")
        project.write("app/src/Book.kt", "class Book { fun check(title: String) = assert(title.length == 4) }")
        val classesOfFirstPlugin = compileWithoutAndroidSdk(project, compileTask).classes()

        pluginChangingAssertions.copyTo(plugin, overwrite = true)
        val classesOfSecondPlugin = compileWithoutAndroidSdk(project, compileTask).classes()
        val unchangedBuild = compileWithoutAndroidSdk(project, compileTask)
        val classesOfCleanBuild = cleanClasses(project, compileTask)

        assertNotEquals(classesOfFirstPlugin, classesOfCleanBuild)
        assertEquals(classesOfCleanBuild, classesOfSecondPlugin)
        assertEquals([], unchangedBuild.changes)

        project.write("app/src/Page.kt", "class Page { fun check(title: String) = assert(title.length == 5) }")
        val buildAfterEdit = compileWithoutAndroidSdk(project, compileTask)
        val classesAfterEdit = buildAfterEdit.classes()

        assertEquals(setOf("Page.class"), buildAfterEdit.changedClasses())
        assertEquals(cleanClasses(project, compileTask), classesAfterEdit)
    }

    @Test
    fun `a replaced plugin jar compiles the Java classes that use its Kotlin classes again`() = runTestWithMdc {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app ]")
        val pluginChangingNothing = downloadPlugin(project, "dataframe")
        val pluginOpeningClasses = downloadPlugin(project, "allOpen")
        val plugin = pluginOpeningClasses.copyTo(tempDir / "plugin.jar")
        project.write(
            "app/module.yaml",
            """
            product: jvm/lib
            settings:
              java:
                compileIncrementally: true
              kotlin:
                freeCompilerArgs:
                  - "-Xplugin=${plugin.invariantSeparatorsPathString}"
                  - "-P"
                  - "plugin:org.jetbrains.kotlin.allopen:annotation=Open"
            """,
        )
        project.write("app/src/Page.kt", "annotation class Open\n\n@Open class Page")
        project.write("app/src/TitlePage.java", "class TitlePage extends Page {}")
        assertEquals(setOf("Open.class", "Page.class", "TitlePage.class"), compiledClasses(project))

        pluginChangingNothing.copyTo(plugin, overwrite = true)

        val incrementalFailure = assertFailsWith<UserReadableError> { compiledClasses(project) }
        (tempDir / "build").deleteRecursively()
        val cleanFailure = assertFailsWith<UserReadableError> { compiledClasses(project) }

        assertEquals("Task ':app:compileJvm' failed: Java compilation failed (see errors above)", cleanFailure.message)
        assertEquals(cleanFailure.message, incrementalFailure.message)
    }

    private suspend fun cleanClasses(project: AndroidTestProject, compileTask: String): Map<String, Int> {
        (tempDir / "build").deleteRecursively()
        return compileWithoutAndroidSdk(project, compileTask).classes()
    }

    private suspend fun downloadPlugin(project: AndroidTestProject, setting: String): Path {
        project.write(
            "app/module.yaml",
            """
            product: jvm/lib
            settings:
              kotlin:
                $setting: enabled
            """,
        )
        val backend = project.backend()
        val downloadTask = backend.taskGraph.nameToTask.values.first { it is DownloadCompilerPluginsTask }
        val result = backend.runTask(downloadTask.taskName.id) as DownloadCompilerPluginsTask.Result
        return result.plugins.single().classpath.single { "compiler-plugin" in it.name }
    }

    private suspend fun compileWithoutAndroidSdk(project: AndroidTestProject, taskName: String): JvmCompileTask.Result {
        val backend = project.backend()
        val compileTask = backend.taskGraph.nameToTask.getValue(TaskId(":app:$taskName")) as JvmCompileTask
        val [withoutAndroidSdk, withAndroidSdk] = backend.taskGraph.dependencies.getValue(compileTask.taskName.id)
            .partition {
                val dependency = backend.taskGraph.nameToTask.getValue(it)
                dependency is ProvideJdkTask ||
                        dependency is ProvideKotlinToolchainsTask ||
                        dependency is DownloadCompilerPluginsTask ||
                        dependency is ResolveExternalDependenciesTask
            }
        val results = backend.runTasks(withoutAndroidSdk.toSet()) + withAndroidSdk.associateWith { EmptyClasspath }
        return with(testExecutionContext(results)) { compileTask.run() }
    }

    private object EmptyClasspath : ClasspathProvider {
        override val classpathElementType: ClasspathElementType
            get() = ClasspathElementType.PlatformJar
    }

    private fun JvmCompileTask.Result.classes(): Map<String, Int> = classesOutputRoots
        .flatMap { it.walk() }
        .filter { it.extension == "class" }
        .associate { it.name to it.readBytes().contentHashCode() }

    private fun JvmCompileTask.Result.changedClasses(): Set<String> =
        changes.map { it.path.name }.filterTo(mutableSetOf()) { it.endsWith(".class") }

    private fun JvmCompileTask.Result.resource(name: String): String =
        classesOutputRoots.flatMap { it.walk() }.single { it.name == name }.readText()

    private suspend fun compiledClasses(project: AndroidTestProject): Set<String> {
        val result = project.backend().runTask(TaskId(":app:compileJvm")) as JvmCompileTask.Result
        return result.classesOutputRoots
            .flatMap { it.walk() }
            .filter { it.extension == "class" }
            .mapTo(mutableSetOf()) { it.name }
    }
}
