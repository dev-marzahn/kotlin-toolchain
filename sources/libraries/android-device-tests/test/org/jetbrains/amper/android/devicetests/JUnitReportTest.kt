package org.jetbrains.amper.android.devicetests

import org.junit.jupiter.api.io.TempDir
import org.w3c.dom.Element
import java.nio.file.Path
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.io.path.div
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds

class JUnitReportTest {

    @TempDir
    lateinit var directory: Path

    @Test
    fun `lists every test with its outcome, and counts them`() {
        val suite = report(
            TestStatus.Passed,
            TestStatus.Failed("java.lang.AssertionError: expected <1> & got \"2\"\n\tat WalkTest.kt:7"),
            TestStatus.Error("The device went away"),
            TestStatus.Skipped(reason = null),
        )

        assertEquals("walk", suite.getAttribute("name"))
        assertEquals(["4", "1", "1", "1"], ["tests", "failures", "errors", "skipped"].map(suite::getAttribute))
        assertEquals("6.000", suite.getAttribute("time"))
        val cases = suite.children()
        assertEquals([[], ["failure"], ["error"], ["skipped"]], cases.map { case -> case.children().map { it.tagName } })
        assertEquals("com.example.WalkTest", cases.first().getAttribute("classname"))
        assertEquals("opens the shop", cases.first().getAttribute("name"))
        assertEquals("1.500", cases.first().getAttribute("time"))
        val failure = cases[1].children().single()
        assertEquals("java.lang.AssertionError", failure.getAttribute("type"))
        assertEquals("expected <1> & got \"2\"", failure.getAttribute("message"))
        assertContains(failure.textContent, "at WalkTest.kt:7")
    }

    @Test
    fun `stays readable XML when a stack trace has characters that XML doesn't allow`() {
        val suite = report(TestStatus.Failed("java.lang.Error: \u001B[31mred\u0000 \uD83D\uDE00 \uD83D"))

        assertContains(suite.textContent, "[31mred")
        assertContains(suite.textContent, "\uD83D\uDE00")
    }

    private fun report(vararg statuses: TestStatus): Element {
        val results = statuses.map {
            TestResult(TestId("com.example.WalkTest", "opens the shop"), 1500.milliseconds, it)
        }
        val file = TestRun(results, failure = null).writeJUnitReport(directory / "reports", "walk")

        assertEquals(directory / "reports" / "TEST-walk.xml", file)
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file.toFile()).documentElement
    }

    private fun Element.children(): List<Element> =
        (0 until childNodes.length).map(childNodes::item).filterIsInstance<Element>()
}
