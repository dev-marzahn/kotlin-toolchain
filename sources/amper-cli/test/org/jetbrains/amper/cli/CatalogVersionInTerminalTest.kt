package org.jetbrains.amper.cli

import com.github.ajalt.mordant.rendering.AnsiLevel
import com.github.ajalt.mordant.terminal.Terminal
import com.github.ajalt.mordant.terminal.TerminalRecorder
import org.jetbrains.amper.frontend.CatalogVersionBuildProblemSource
import org.jetbrains.amper.frontend.diagnostics.FrontendDiagnosticId
import org.jetbrains.amper.problems.reporting.BuildProblemImpl
import org.jetbrains.amper.problems.reporting.BuildProblemSource
import org.jetbrains.amper.problems.reporting.BuildProblemType
import org.jetbrains.amper.problems.reporting.Level
import org.jetbrains.amper.problems.reporting.MultipleLocationsBuildProblemSource
import org.jetbrains.amper.problems.reporting.Position
import org.jetbrains.amper.problems.reporting.SourceRange
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains

class CatalogVersionInTerminalTest {

    @TempDir
    private lateinit var projectRoot: Path

    @Test
    fun `the terminal names the catalog key of each refused version`() {
        val moduleFile = projectRoot / "module.yaml"
        moduleFile.writeText($$"jdk: $libs.versions.jdk\nkotlin: $libs.versions.kotlin\n")
        val jdk = CatalogVersionBuildProblemSource(
            file = moduleFile,
            range = SourceRange(Position(0, 5), Position(0, 23)),
            versionOrigin = $$"25 from $libs.versions.jdk",
        )
        val kotlin = CatalogVersionBuildProblemSource(
            file = moduleFile,
            range = SourceRange(Position(1, 8), Position(1, 29)),
            versionOrigin = $$"2.2.0 from $libs.versions.kotlin",
        )

        assertContains(terminalOutput(jdk), $$"module.yaml:1:6 (25 from $libs.versions.jdk)")

        val outputWithBoth = terminalOutput(MultipleLocationsBuildProblemSource(jdk, kotlin, groupingMessage = "At:"))
        assertContains(outputWithBoth, $$"module.yaml:1:6 (25 from $libs.versions.jdk)")
        assertContains(outputWithBoth, $$"module.yaml:2:9 (2.2.0 from $libs.versions.kotlin)")
    }

    private fun terminalOutput(source: BuildProblemSource): String {
        val recorder = TerminalRecorder(ansiLevel = AnsiLevel.NONE)
        RichTerminalProblemReporter(Terminal(terminalInterface = recorder), projectRoot).reportMessage(
            BuildProblemImpl(
                source = source,
                message = "Refused",
                level = Level.Error,
                type = BuildProblemType.InconsistentConfiguration,
                diagnosticId = FrontendDiagnosticId.KotlinVersionDoesNotSupportJvmTarget,
            )
        )
        return recorder.output()
    }
}
