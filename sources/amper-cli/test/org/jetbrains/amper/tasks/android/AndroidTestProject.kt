package org.jetbrains.amper.tasks.android

import com.github.ajalt.mordant.terminal.Terminal
import org.jetbrains.amper.cli.AmperBackend
import org.jetbrains.amper.cli.context.ProjectCliContext
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.events.sink.NoopEventSink
import org.jetbrains.amper.frontend.aomBuilder.readProjectModel
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.tasks.AllRunSettings
import org.jetbrains.amper.test.Dirs
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.assertEquals

internal class AndroidTestProject(private val rootDir: Path) {
    fun write(path: String, content: String) {
        (rootDir / path).createParentDirectories().writeText(content.trimIndent())
    }

    suspend fun backend(): AmperBackend {
        val problemReporter = CollectingProblemReporter()
        return with(problemReporter) {
            val projectContext = checkNotNull(
                AmperProjectContext.create(rootDir = rootDir, buildDir = (rootDir / "build").createDirectories())
            )
            val model = projectContext.readProjectModel(pluginData = [], mavenPluginXmls = [])
            assertEquals([], problemReporter.problems.map { it.message })
            AmperBackend(
                context = ProjectCliContext(
                    commandName = "variants-test",
                    userCacheRoot = AmperUserCacheRoot(Dirs.userCacheRoot),
                    terminal = Terminal(),
                    problemReporter = problemReporter,
                    projectContext = projectContext,
                ),
                model = model,
                runSettings = AllRunSettings(),
                globalEventSink = NoopEventSink,
            )
        }
    }
}
