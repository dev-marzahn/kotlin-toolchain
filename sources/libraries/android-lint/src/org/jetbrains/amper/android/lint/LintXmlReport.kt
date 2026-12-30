package org.jetbrains.amper.android.lint

import org.w3c.dom.Element
import org.w3c.dom.NodeList
import java.nio.file.Path

internal fun readFindings(xmlReport: Path, moduleDirectory: Path): List<LintFinding> =
    parseXmlWrittenByLint(xmlReport).getElementsByTagName("issue").elements().map { issue ->
        val location = issue.getElementsByTagName("location").elements().first()
        LintFinding(
            id = issue.getAttribute("id"),
            severity = LintSeverity.valueOf(issue.getAttribute("severity")),
            message = issue.getAttribute("message"),
            file = moduleDirectory.resolve(location.getAttribute("file")),
            line = location.getAttribute("line").toIntOrNull(),
            column = location.getAttribute("column").toIntOrNull(),
        )
    }

private fun NodeList.elements(): List<Element> = (0 until length).map { item(it) }.filterIsInstance<Element>()
