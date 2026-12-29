package org.jetbrains.amper.nativecompiler

import org.jetbrains.kotlin.cli.common.ExitCode
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class IncrementalKotlinCompilerTest {

    @TempDir
    lateinit var junitTempDir: Path

    private val tempDir: Path
        get() = junitTempDir.toRealPath()

    @Test
    fun `the first build compiles everything`() {
        val project = TestCompilation(tempDir)
        project.write("A.kt", "class A { fun value() = 1 }")
        project.write("B.kt", "class B { fun value() = A().value() }")

        assertEquals(setOf("A", "B"), project.compile())
    }

    @Test
    fun `a build without changes compiles nothing`() {
        val project = TestCompilation(tempDir)
        project.write("A.kt", "class A")
        project.compile()

        assertEquals(emptySet(), project.compile())
    }

    @Test
    fun `an edit inside a function compiles only its file`() {
        val project = TestCompilation(tempDir)
        project.write("A.kt", "class A { fun value(): Int = 1 }")
        project.write("B.kt", "class B { fun value() = A().value() }")
        project.compile()

        project.write("A.kt", "class A { fun value(): Int = 2 }")

        assertEquals(setOf("A"), project.compile())
    }

    @Test
    fun `an edit of a signature compiles the files that use it`() {
        val project = TestCompilation(tempDir)
        project.write("A.kt", "class A { fun value() = 1 }")
        project.write("B.kt", "class B { fun value() = A().value() }")
        project.write("C.kt", "class C")
        project.compile()

        project.write("A.kt", "class A { fun value() = \"one\" }")

        assertEquals(setOf("A", "B"), project.compile())
    }

    @Test
    fun `the classes of a deleted file are deleted`() {
        val project = TestCompilation(tempDir)
        project.write("A.kt", "class A")
        project.write("B.kt", "class B")
        project.compile()

        project.delete("B.kt")

        assertEquals(emptySet(), project.compile())
    }

    @Test
    fun `an edit in common code compiles the platform code but no other common code`() {
        val project = TestCompilation(tempDir, platformFragment = "jvm")
        project.write("common/A.kt", "class A { fun value(): Int = 1 }")
        project.write("common/B.kt", "class B { fun value() = A().value() }")
        project.write("jvm/Platform.kt", "class Platform")
        project.compile()

        project.write("common/A.kt", "class A { fun value(): Int = 2 }")

        assertEquals(setOf("A", "Platform"), project.compile())
    }

    @Test
    fun `an edit in platform code compiles no common code`() {
        val project = TestCompilation(tempDir, platformFragment = "jvm")
        project.write("common/A.kt", "class A")
        project.write("jvm/Platform.kt", "class Platform { fun value(): Int = 1 }")
        project.write("jvm/Other.kt", "class Other")
        project.compile()

        project.write("jvm/Platform.kt", "class Platform { fun value(): Int = 2 }")

        assertEquals(setOf("Platform"), project.compile())
    }

    @Test
    fun `common code never resolves to a platform overload`() {
        val project = TestCompilation(tempDir, platformFragment = "jvm")
        project.write("common/Describe.kt", "fun describe(value: Any) = \"any\"")
        project.write("common/Caller.kt", "class Caller { fun call() = describe(1) }")
        project.write("jvm/Platform.kt", "fun describe(value: Int) = \"int\"")
        project.compile()

        project.write("common/Caller.kt", "class Caller { fun call() = describe(2) }")

        assertEquals(setOf("Caller", "PlatformKt"), project.compile())
    }

    @Test
    fun `an edit of an actual declaration compiles its expect declaration`() {
        val project = TestCompilation(tempDir, platformFragment = "jvm")
        project.write("common/Expected.kt", "expect fun platformName(): String\nclass Next")
        project.write("common/Caller.kt", "class Caller { fun call() = platformName() }")
        project.write("jvm/Platform.kt", "actual fun platformName(): String = \"a\"")
        project.write("jvm/Other.kt", "class Other")
        project.compile()

        project.write("jvm/Platform.kt", "actual fun platformName(): String = \"b\"")

        assertEquals(setOf("Next", "PlatformKt", "Other"), project.compile())
    }

    @Test
    fun `a changed dependency compiles the files that use the changed part`() {
        val library = TestCompilation(tempDir / "library")
        library.write("Library.kt", "class Changing { fun value() = 1 }\nclass Stable { fun value() = 1 }")
        library.compile()
        val project = TestCompilation(tempDir / "project", dependencies = [library.classes])
        project.write("A.kt", "class A { fun value() = Changing().value() }")
        project.write("B.kt", "class B { fun value() = Stable().value() }")
        project.compile()

        library.write("Library.kt", "class Changing { fun value() = \"one\" }\nclass Stable { fun value() = 1 }")
        library.compile()

        assertEquals(setOf("A"), project.compile())
    }

    @Test
    fun `an edit of a Java signature compiles the Kotlin files that use it`() {
        val project = TestCompilation(tempDir)
        project.write("Changing.java", "public class Changing { public int value() { return 1; } }")
        project.write("A.kt", "class A { fun value() = Changing().value() }")
        project.write("B.kt", "class B")
        project.compile()

        project.write("Changing.java", "public class Changing { public String value() { return \"one\"; } }")

        assertEquals(setOf("A"), project.compile())
    }

    @Test
    fun `an added overload compiles the callers it applies to`() {
        val project = TestCompilation(tempDir, platformFragment = "jvm")
        project.write("common/Describe.kt", "fun describe(value: Any) = \"any\"")
        project.write("common/Caller.kt", "class Caller { fun call() = describe(1) }")
        project.write("common/Other.kt", "class Other")
        project.write("jvm/Platform.kt", "class Platform")
        project.compile()

        project.write("common/Added.kt", "fun describe(value: Int) = \"int\"")

        assertEquals(setOf("AddedKt", "Caller", "Platform"), project.compile())
    }

    @Test
    fun `changed compiler arguments compile everything`() {
        val project = TestCompilation(tempDir)
        project.write("A.kt", "class A")
        project.write("B.kt", "class B")
        project.compile()

        project.extraArguments = ["-jvm-target=17"]

        assertEquals(setOf("A", "B"), project.compile())
    }

    @Test
    fun `verbose output names the compiled files and the reason for compiling everything`() {
        val project = TestCompilation(tempDir)
        project.write("A.kt", "class A { fun value(): Int = 1 }")
        project.extraArguments = ["-verbose"]

        assertContains(project.tryCompile().output, "non-incremental compilation will be performed")

        project.write("A.kt", "class A { fun value(): Int = 2 }")

        assertContains(project.tryCompile().output, "logging: compiled ${tempDir / "sources/A.kt"}")
    }

    @Test
    fun `a failed build is repaired by the next edit`() {
        val project = TestCompilation(tempDir)
        project.write("A.kt", "class A { fun value(): Int = 1 }")
        project.write("B.kt", "class B")
        project.compile()

        project.write("A.kt", "class A { fun value(): Int = \"one\" }")
        val failure = project.tryCompile()
        assertEquals(ExitCode.COMPILATION_ERROR, failure.exitCode)
        assertContains(failure.output, "A.kt:1:30: error:")

        project.write("A.kt", "class A { fun value(): Int = 2 }")
        assertEquals(setOf("A"), project.compile())
    }
}
