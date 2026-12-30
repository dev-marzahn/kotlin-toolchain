package org.jetbrains.amper.tasks.jvm

import org.jetbrains.amper.tasks.jvm.selection.Arrays
import org.jetbrains.amper.tasks.jvm.selection.Enclosing
import org.jetbrains.amper.tasks.jvm.selection.Other
import org.jetbrains.amper.tasks.jvm.selection.Outer
import org.jetbrains.amper.tasks.jvm.selection.Overloads
import org.jetbrains.amper.test.FilterMode
import org.jetbrains.amper.test.TestFilter
import org.junit.jupiter.api.io.TempDir
import java.io.PrintWriter
import java.io.StringWriter
import java.nio.file.Path
import java.util.spi.ToolProvider
import kotlin.io.path.createFile
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.writeBytes
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

private const val FixturePackage = "org.jetbrains.amper.tasks.jvm.selection"

private val otherTests = setOf("Other#test()", $$"Other$Inner#test()")
private val innerTests = setOf($$"Outer$Inner#test()", $$"Outer$Inner#test2()", $$"Outer$Inner$Deep#test()")

class JvmTestOptionsTest {

    @TempDir
    lateinit var classesRoot: Path

    private val other = classes("Oth*")

    @BeforeTest
    fun copyFixtureClasses() {
        listOf(Outer::class.java, Other::class.java, Overloads::class.java, Arrays::class.java, Enclosing::class.java)
            .flatMap { it.withNestedClasses() }
            .forEach { it.copyTo(classesRoot) }
    }

    @Test
    fun `a test in a static nested class runs next to a class pattern`() {
        assertRuns(otherTests + $$"Outer$Static#test()", test("Outer/Static.test"), other)
    }

    @Test
    fun `a test in a Nested class runs next to a class pattern`() {
        assertRuns(otherTests + $$"Outer$Inner#test()", test("Outer/Inner.test"), other)
    }

    @Test
    fun `a test in a class nested two deep runs next to a class pattern`() {
        assertRuns(otherTests + $$"Outer$Static$Deep#test()", test("Outer/Static/Deep.test"), other)
        assertRuns(otherTests + $$"Outer$Inner$Deep#test()", test("Outer/Inner/Deep.test"), other)
    }

    @Test
    fun `a test with regex characters in its name runs next to a class pattern`() {
        assertRuns(
            otherTests + $$"Outer$Static#adds (1 + 1) correctly()",
            test("Outer/Static.adds (1 + 1) correctly"),
            other,
        )
    }

    @Test
    fun `a test in a static nested class runs without its siblings when a pattern matches the outer class`() {
        assertRuns(
            innerTests + "Outer#test()" + $$"Outer$Static#test()",
            test("Outer/Static.test"),
            classes("*Outer"),
        )
    }

    @Test
    fun `a test in a static nested class runs without its siblings when the outer class is named`() {
        assertRuns(
            otherTests + innerTests + "Outer#test()" + $$"Outer$Static#test()",
            test("Outer/Static.test"),
            classes("Outer"),
            other,
        )
    }

    @Test
    fun `a nested class runs next to a class pattern and an exact test`() {
        assertRuns(
            otherTests + innerTests + $$"Outer$Static#test()",
            classes("Outer/Inner"),
            other,
            test("Outer/Static.test"),
        )
    }

    @Test
    fun `a static nested class runs without the classes nested in it next to a class pattern`() {
        assertRuns(
            otherTests + $$"Outer$Static#test()" + $$"Outer$Static#adds (1 + 1) correctly()",
            classes("Outer/Static"),
            other,
        )
    }

    @Test
    fun `a test named without its parameters runs in every overload next to a class pattern`() {
        assertRuns(
            otherTests + "Overloads#test()" + "Overloads#test(org.junit.jupiter.api.TestInfo)" +
                    "Overloads#test(org.junit.jupiter.api.TestInfo, org.junit.jupiter.api.TestReporter)",
            test("Overloads.test"),
            other,
        )
    }

    @Test
    fun `a test inherited from a library runs without its parameters named next to a class pattern`() {
        assertRuns(
            otherTests + "Overloads#fromClass(org.junit.jupiter.api.TestInfo)" +
                    "Overloads#fromInterface(org.junit.jupiter.api.TestInfo)",
            test("Overloads.fromClass"),
            test("Overloads.fromInterface"),
            other,
        )
    }

    @Test
    fun `a test with an array parameter runs next to a class pattern`() {
        assertRuns(
            otherTests + "Arrays#test([Ljava.lang.String;)",
            test("Arrays.test(java.lang.String[])"),
            other,
        )
    }

    @Test
    fun `a test that the Enclosed runner of JUnit 4 also reaches runs once next to a class pattern`() {
        val first = $$"Enclosing$First#test()"
        val second = $$"Enclosing$Second#test()"

        assertRuns(otherTests + first, test("Enclosing/First.test"), other)
        assertRuns(otherTests + first, classes("Enclosing/First"), other)
        assertRuns(setOf(first, second), test("Enclosing/First.test"), classes("*Second"))
        assertRuns(otherTests + first + second, classes("Enclosing"), other)
    }

    @Test
    fun `a class that cannot be loaded is skipped when a pattern matches it next to an exact test`() {
        (classesRoot / FixturePackage.replace('.', '/') / "OtherUnloadable.class").createFile()

        assertRuns(otherTests + $$"Outer$Static#test()", test("Outer/Static.test"), other)
    }

    @Test
    fun `a test named with its parameters runs in that overload only next to a class pattern`() {
        assertRuns(
            otherTests + "Overloads#test(org.junit.jupiter.api.TestInfo)",
            test("Overloads.test(org.junit.jupiter.api.TestInfo)"),
            other,
        )
    }

    @Test
    fun `names of classes that the module lacks are skipped next to a class pattern`() {
        assertRuns(otherTests, test("Missing.test"), classes("AlsoMissing"), other)
        assertRuns(emptySet(), test("Missing.test"), classes("?"))
    }

    @Test
    fun `an excluded class stays out next to an exact test and a class pattern`() {
        assertRuns(
            setOf($$"Outer$Static#test()"),
            test("Outer/Static.test"),
            classes("O*r"),
            exclude("Outer"),
            exclude("Other"),
        )
    }

    @Test
    fun `a class pattern alone runs the classes it matches`() {
        assertRuns(otherTests, other)
    }

    @Test
    fun `a test that starts JUnit itself finds tests outside the selection of its own run`() {
        val run = discoveryOf(test("Outer/Static.test"), other)
        val startedByTest = discoveryOf(classes("Over*"))

        val [testsOfRun, testsStartedByTest] = withSystemProperties(run.systemProperties) {
            discoverTests(run.options) to discoverTests(startedByTest.options)
        }

        assertEquals((otherTests + $$"Outer$Static#test()").sorted(), testsOfRun.sorted())
        assertContains(testsStartedByTest, "Overloads#test()")
    }

    private fun test(name: String) = TestFilter.includeTest("$FixturePackage.$name")

    private fun classes(pattern: String) =
        TestFilter.includeOrExcludeSuite("$FixturePackage.$pattern", FilterMode.Include)

    private fun exclude(pattern: String) =
        TestFilter.includeOrExcludeSuite("$FixturePackage.$pattern", FilterMode.Exclude)

    private fun assertRuns(expectedTests: Set<String>, vararg filters: TestFilter) {
        val discovery = discoveryOf(*filters)
        val tests = withSystemProperties(discovery.systemProperties) { discoverTests(discovery.options) }
        assertEquals(expectedTests.sorted(), tests.sorted())
    }

    private fun discoveryOf(vararg filters: TestFilter): JUnitDiscovery =
        filters.toList().toJUnitDiscovery([classesRoot])
}

private val methodSourceRegex =
    Regex("""MethodSource \[className = '(.+?)', methodName = '(.+?)', methodParameterTypes = '(.*?)']""")

private fun discoverTests(options: List<String>): List<String> {
    val junit = ToolProvider.findFirst("junit").orElseThrow()
    val output = StringWriter()
    val exitCode = PrintWriter(output).use {
        restoringStandardStreams {
            junit.run(it, it, "discover", "--disable-banner", "--disable-ansi-colors", "--details=verbose", *options.toTypedArray())
        }
    }
    assertEquals(0, exitCode, output.toString())
    return methodSourceRegex.findAll(output.toString())
        .map { it.destructured }
        .map { [className, method, parameters] -> "${className.removePrefix("$FixturePackage.")}#$method($parameters)" }
        .toList()
}

private fun <T> restoringStandardStreams(block: () -> T): T {
    val stdout = System.out
    val stderr = System.err
    try {
        return block()
    } finally {
        System.setOut(stdout)
        System.setErr(stderr)
    }
}

private fun <T> withSystemProperties(properties: Map<String, String>, block: () -> T): T {
    properties.forEach { [name, value] -> System.setProperty(name, value) }
    try {
        return block()
    } finally {
        properties.keys.forEach { System.clearProperty(it) }
    }
}

private fun Class<*>.withNestedClasses(): List<Class<*>> = [this] + declaredClasses.flatMap { it.withNestedClasses() }

private fun Class<*>.copyTo(classesRoot: Path) {
    val classFile = "${name.replace('.', '/')}.class"
    val bytes = checkNotNull(classLoader.getResourceAsStream(classFile)).use { it.readBytes() }
    (classesRoot / classFile).createParentDirectories().writeBytes(bytes)
}
