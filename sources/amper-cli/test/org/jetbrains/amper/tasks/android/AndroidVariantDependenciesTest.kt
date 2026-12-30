package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.cli.AmperBackend
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskGraph
import org.jetbrains.amper.frontend.TaskId
import org.jetbrains.amper.tasks.ResolveExternalDependenciesTask
import org.jetbrains.amper.tasks.jvm.JvmCompileTask
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.name
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidVariantDependenciesTest {
    @TempDir
    lateinit var tempDir: Path

    @BeforeTest
    fun writeProject() {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app, common, demo, demo-data, processor, stubs, tool ]")
        ["common", "demo-data", "processor", "stubs", "tool"].forEach {
            project.write("$it/module.yaml", "product: jvm/lib")
        }
        project.write(
            "demo/module.yaml",
            """
            product:
              type: kmp/lib
              platforms: [ android ]
            settings:
              android:
                namespace: com.example.demo
            dependencies:
              - ../demo-data
              - org.slf4j:slf4j-simple:2.0.13
            """,
        )
        project.write(
            "app/module.yaml",
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.app
              kotlin:
                ksp:
                  processors: [ ../processor ]
            dependencies:
              - ../common
              - org.slf4j:slf4j-api:1.7.36
              - javax.inject:javax.inject:1: runtime-only
            variants:
              debug:
                dependencies:
                  - ../demo
                  - ../tool: runtime-only
                  - ../stubs: compile-only
                  - javax.inject:javax.inject:1
              smoke:
                basedOn: release
                dependencies:
                  - com.google.code.findbugs:jsr305:3.0.2: compile-only
                  - aopalliance:aopalliance:1.0: runtime-only
            """,
        )
    }

    @Test
    fun `a module that one variant names is built for that variant alone`() = runTestWithMdc {
        val graph = backend().taskGraph

        val modulesOfDebug = setOf("app", "common", "demo", "demo-data", "processor", "stubs", "tool")
        val modulesOfOthers = setOf("app", "common", "processor")
        assertEquals(modulesOfDebug, graph.modulesCompiledFor("buildAndroidDebug"))
        assertEquals(modulesOfDebug, graph.modulesCompiledFor("testAndroidDebug"))
        assertEquals(modulesOfOthers, graph.modulesCompiledFor("buildAndroidRelease"))
        assertEquals(modulesOfOthers, graph.modulesCompiledFor("testAndroidRelease"))
        assertEquals(modulesOfOthers, graph.modulesCompiledFor("bundleAndroid"))
        assertEquals(modulesOfOthers, graph.modulesCompiledFor("buildAndroidSmoke"))
    }

    @Test
    fun `a module that a variant names is compiled against or packaged as its scope says`() = runTestWithMdc {
        val graph = backend().taskGraph

        assertEquals(
            setOf("common", "demo", "stubs"),
            graph.modulesDirectlyNeededBy("compileAndroidDebug"),
        )
        assertEquals(
            setOf("app", "common", "demo", "demo-data", "tool"),
            graph.modulesDirectlyNeededBy("codeAndroidDebug"),
        )
    }

    @Test
    fun `annotation processing sees the modules of its own variant`() = runTestWithMdc {
        val graph = backend().taskGraph

        assertEquals(setOf("common", "demo", "stubs"), graph.modulesDirectlyNeededBy("kspAndroid"))
        assertEquals(setOf("common"), graph.modulesDirectlyNeededBy("kspAndroidRelease"))
    }

    @Test
    fun `each variant has its own libraries in its own versions`() = runTestWithMdc {
        val backend = backend()

        val debug = Libraries(
            compile = setOf("slf4j-api-2.0.13.jar", "javax.inject-1.jar"),
            runtime = setOf("slf4j-api-2.0.13.jar", "slf4j-simple-2.0.13.jar", "javax.inject-1.jar"),
        )
        val release = Libraries(
            compile = setOf("slf4j-api-1.7.36.jar"),
            runtime = setOf("slf4j-api-1.7.36.jar", "javax.inject-1.jar"),
        )
        val smoke = Libraries(
            compile = release.compile + "jsr305-3.0.2.jar",
            runtime = release.runtime + "aopalliance-1.0.jar",
        )
        assertEquals(debug, backend.librariesFor("buildAndroidDebug"))
        assertEquals(release, backend.librariesFor("buildAndroidRelease"))
        assertEquals(smoke, backend.librariesFor("buildAndroidSmoke"))
        assertEquals(debug, backend.librariesFor("kspAndroid"))
        assertEquals(release, backend.librariesFor("kspAndroidRelease"))
    }

    @Test
    fun `the tests of a variant run with its libraries in its versions`() = runTestWithMdc {
        val backend = backend()

        assertEquals(
            setOf("slf4j-api-2.0.13.jar", "slf4j-simple-2.0.13.jar"),
            backend.librariesFor("testAndroidDebug", isTest = true).runtime.filterSlf4j(),
        )
        assertEquals(
            setOf("slf4j-api-1.7.36.jar"),
            backend.librariesFor("testAndroidRelease", isTest = true).runtime.filterSlf4j(),
        )
    }

    private fun Set<String>.filterSlf4j(): Set<String> = filterTo(mutableSetOf()) { it.startsWith("slf4j-") }

    private suspend fun backend(): AmperBackend = AndroidTestProject(tempDir).backend()

    private fun TaskGraph.modulesCompiledFor(appTask: String): Set<String> =
        withDependencies(TaskId(":app:$appTask")).map(nameToTask::getValue).compiledModuleNames()

    private fun TaskGraph.modulesDirectlyNeededBy(appTask: String): Set<String> =
        dependencies.getValue(TaskId(":app:$appTask")).map(nameToTask::getValue).compiledModuleNames()

    private fun List<Task<*>>.compiledModuleNames(): Set<String> =
        filterIsInstance<JvmCompileTask>().mapTo(mutableSetOf()) { it.module.userReadableName }

    private suspend fun AmperBackend.librariesFor(appTask: String, isTest: Boolean = false): Libraries {
        val resolution = taskGraph.withDependencies(TaskId(":app:$appTask"))
            .filter { it.value.startsWith(":app:") && taskGraph.nameToTask[it] is ResolveExternalDependenciesTask }
            .single { it.value.contains("AndroidTest") == isTest }
        val result = runTask(resolution) as ResolveExternalDependenciesTask.Result
        return Libraries(result.compileClasspath.libraryNames(), result.runtimeClasspath.libraryNames())
    }

    private fun List<Path>.libraryNames(): Set<String> =
        map { it.name }.filterNotTo(mutableSetOf()) { it.startsWith("kotlin-stdlib") || it.startsWith("annotations-") }

    private data class Libraries(val compile: Set<String>, val runtime: Set<String>)
}
