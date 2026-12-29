package org.jetbrains.amper.nativecompiler

import org.junit.jupiter.api.io.TempDir
import org.koin.compiler.plugin.KoinPluginComponentRegistrar
import org.koin.core.Koin
import org.koin.core.annotation.ComponentScan
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class KoinIncrementalCompilationTest {

    @TempDir
    lateinit var junitTempDir: Path

    private val tempDir: Path
        get() = junitTempDir.toRealPath()

    private val project by lazy { compilationWithKoin(tempDir / "project") }

    @Test
    fun `an edit compiles the Koin modules that provide the class but not the other provided classes`() {
        writeProvidedClasses()
        project.compile()

        project.write("common/First.kt", "class First { fun value(): Int = 2 }")

        assertCompiled(expected = setOf("First", "ModuleKt", "PlatformKt"), notExpected = setOf("Second", "Third"))
    }

    @Test
    fun `an edit of a constructor compiles the Koin module that calls it`() {
        writeProvidedClasses()
        project.compile()

        project.write("common/First.kt", "class First(val second: Second) { fun value(): Int = 1 }")

        assertCompiled(expected = setOf("First", "ModuleKt"), notExpected = setOf("Second", "Third"))
    }

    @Test
    fun `everything is compiled when a Koin module is edited`() {
        writeProvidedClasses()
        project.compile()

        project.write("common/Module.kt", "$koinImports\nval common = module { single<First>() }")

        assertCompiled(expected = setOf("First", "Second", "Third", "ModuleKt", "PlatformKt"))
    }

    @Test
    fun `a call that no Koin module of the project answers is forgotten when it is removed`() {
        writeProvidedClasses()
        project.write("common/Unprovided.kt", "class Unprovided")
        project.write("common/Screen.kt", "class Screen(koin: org.koin.core.Koin) { val it = koin.get<Unprovided>() }")
        project.compile()

        project.write("common/Screen.kt", "class Screen(koin: org.koin.core.Koin) { val it = koin.get<First>() }")

        assertCompiled(expected = setOf("Screen"))
    }

    @Test
    fun `the dependencies of an edited class are checked where Koin starts`() {
        writeProjectThatStartsKoin()
        project.compile()

        project.write("common/First.kt", "class First(val missing: Unprovided)")

        assertContains(project.tryCompile().output, "error: [Koin][KOIN-D001] Missing dependency: Unprovided")
    }

    @Test
    fun `the calls in an edited file are checked where Koin starts`() {
        writeProjectThatStartsKoin()
        project.compile()

        writeScreen(shown = "Unprovided")

        assertContains(project.tryCompile().output, "error: [Koin][KOIN-D002]")
    }

    @Test
    fun `the calls in other files are checked when a definition is removed where Koin starts`() {
        writeProjectThatStartsKoin()
        project.compile()

        project.write("common/Module.kt", "$koinImports\nval common = module { single<First>() }")

        assertContains(project.tryCompile().output, "error: [Koin][KOIN-D002]")
    }

    @Test
    fun `an edit where Koin starts compiles only what builds the graph`() {
        writeProjectThatStartsKoin()
        project.compile()

        project.write("common/First.kt", "class First { fun value(): Int = 2 }")

        assertCompiled(
            expected = setOf("First", "ModuleKt", "PlatformKt", "MainKt"),
            notExpected = setOf("Second", "Third", "Screen", "Unprovided"),
        )
    }

    @Test
    fun `scanned components keep their definitions`() {
        project.write(
            "common/Module.kt",
            """
                package scanned
                import org.koin.core.annotation.*
                @Module @ComponentScan class Scanning
            """,
        )
        project.write("common/First.kt", "package scanned\n@org.koin.core.annotation.Single class First")
        project.write("common/Second.kt", "package scanned\n@org.koin.core.annotation.Single class Second")
        project.compile()

        project.write("common/First.kt", "package scanned\n@org.koin.core.annotation.Factory class First")

        assertCompiled(expected = setOf("scanned/First", "scanned/Second", "scanned/Scanning"))
    }

    @Test
    fun `a module that starts Koin sees the definitions of an edited dependency`() {
        writeProvidedClasses()
        project.write("common/Second.kt", "class Second(val first: First)")
        project.compile()
        val application = compilationWithKoin(tempDir / "application", dependencies = [project.classes])
        application.write(
            "jvm/Main.kt",
            """
                import org.koin.core.context.startKoin
                import org.koin.dsl.module
                import org.koin.plugin.module.dsl.*
                class Local(val third: Third)
                val local = module { single<Local>() }
                fun main() { startKoin { modules(common, platform, local) } }
            """,
        )
        application.compile()

        project.write("common/Third.kt", "class Third(val second: Second)")
        project.compile()
        application.compile()

        project.write("common/Module.kt", "$koinImports\nval common = module { single<Second>() }")
        project.compile()

        assertContains(application.tryCompile().output, "error: [Koin][KOIN-D001] Missing dependency: First")
    }

    private fun compilationWithKoin(root: Path, dependencies: List<Path> = []): TestCompilation {
        val compilation = TestCompilation(
            root = root,
            dependencies = listOf(jarOf<Koin>(), jarOf<ComponentScan>()) + dependencies,
            platformFragment = "jvm",
        )
        compilation.extraArguments = [
            "-Xplugin=${jarOf<KoinPluginComponentRegistrar>()}",
            "-P",
            "plugin:io.insert-koin.compiler.plugin:compileSafety=true",
        ]
        return compilation
    }

    private fun writeProjectThatStartsKoin() {
        writeProvidedClasses()
        project.write("common/Unprovided.kt", "class Unprovided")
        writeScreen(shown = "Second")
        project.write(
            "jvm/Main.kt",
            "import org.koin.core.context.startKoin\nfun main() { startKoin { modules(common, platform) } }",
        )
    }

    private fun writeScreen(shown: String) {
        project.write(
            "common/Screen.kt",
            "import org.koin.core.component.*\nclass Screen : KoinComponent { val shown = get<$shown>() }",
        )
    }

    private fun writeProvidedClasses() {
        project.write("common/First.kt", "class First { fun value(): Int = 1 }")
        project.write("common/Second.kt", "class Second")
        project.write("common/Third.kt", "class Third")
        project.write("common/Module.kt", "$koinImports\nval common = module { single<First>(); single<Second>() }")
        project.write("jvm/Platform.kt", "$koinImports\nval platform = module { single<Third>() }")
    }

    private fun assertCompiled(expected: Set<String>, notExpected: Set<String> = emptySet()) {
        val compiled = project.compile()
        expected.forEach { assertContains(compiled, it) }
        assertEquals(emptySet(), compiled intersect notExpected)
    }

    private inline fun <reified T : Any> jarOf(): Path =
        Path(T::class.java.protectionDomain.codeSource.location.path)

    private companion object {
        val koinImports = "import org.koin.dsl.module\nimport org.koin.plugin.module.dsl.*"
    }
}
