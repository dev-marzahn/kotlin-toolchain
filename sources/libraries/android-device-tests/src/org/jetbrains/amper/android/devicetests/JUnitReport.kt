package org.jetbrains.amper.android.devicetests

import java.io.StringWriter
import java.nio.file.Path
import java.util.Locale
import javax.xml.stream.XMLOutputFactory
import javax.xml.stream.XMLStreamWriter
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.time.Duration
import kotlin.time.DurationUnit

private val charactersNotAllowedInXml =
    Regex("""[^\t\n\r\x{20}-\x{D7FF}\x{E000}-\x{FFFD}\x{10000}-\x{10FFFF}]""")

private val exceptionWithMessage = Regex("""([\w$]+(?:\.[\w$]+)+)(?:: (.*))?""")

fun TestRun.writeJUnitReport(directory: Path, name: String): Path {
    val xml = StringWriter()
    val writer = XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(xml)
    writer.writeStartDocument("UTF-8", "1.0")
    writer.writeSuite(name, results)
    writer.writeEndDocument()
    writer.close()

    val file = directory.createDirectories() / "TEST-$name.xml"
    file.writeText(xml.toString())
    return file
}

private fun XMLStreamWriter.writeSuite(name: String, results: List<TestResult>) = element("testsuite") {
    attribute("name", name)
    attribute("tests", "${results.size}")
    attribute("failures", "${results.count { it.status is TestStatus.Failed }}")
    attribute("errors", "${results.count { it.status is TestStatus.Error }}")
    attribute("skipped", "${results.count { it.status is TestStatus.Skipped }}")
    attribute("time", results.fold(Duration.ZERO) { total, result -> total + result.duration }.inSeconds())
    results.forEach { writeCase(it) }
}

private fun XMLStreamWriter.writeCase(result: TestResult) = element("testcase") {
    attribute("name", result.test.methodName ?: result.test.className)
    attribute("classname", result.test.className)
    attribute("time", result.duration.inSeconds())
    when (val status = result.status) {
        TestStatus.Passed -> Unit
        is TestStatus.Failed -> writeProblem("failure", status.stackTrace)
        is TestStatus.Error -> writeProblem("error", status.description)
        is TestStatus.Skipped -> element("skipped") {
            status.reason?.let { attribute("message", it.lineSequence().first()) }
        }
    }
}

private fun XMLStreamWriter.writeProblem(kind: String, text: String) = element(kind) {
    val firstLine = text.lineSequence().first()
    val exception = exceptionWithMessage.matchEntire(firstLine)
    if (exception == null) {
        attribute("message", firstLine)
    } else {
        attribute("message", exception.groupValues[2])
        attribute("type", exception.groupValues[1])
    }
    writeCharacters(text.allowedInXml())
}

private fun XMLStreamWriter.element(name: String, content: XMLStreamWriter.() -> Unit) {
    writeStartElement(name)
    content()
    writeEndElement()
}

private fun XMLStreamWriter.attribute(name: String, value: String) = writeAttribute(name, value.allowedInXml())

private fun String.allowedInXml(): String = replace(charactersNotAllowedInXml, "\uFFFD")

private fun Duration.inSeconds(): String = "%.3f".format(Locale.ROOT, toDouble(DurationUnit.SECONDS))
