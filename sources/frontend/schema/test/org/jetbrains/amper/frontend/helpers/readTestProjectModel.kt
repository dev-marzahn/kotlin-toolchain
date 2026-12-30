package org.jetbrains.amper.frontend.helpers

import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.frontend.Model
import org.jetbrains.amper.frontend.aomBuilder.doReadProjectModel
import org.jetbrains.amper.problems.reporting.ProblemReporter
import java.nio.file.Path

context(_: ProblemReporter)
internal fun readTestProjectModel(projectDir: Path): Model {
    val projectContext = readProjectContextWithTestFrontendResolver(projectDir)
    return runBlocking { projectContext.doReadProjectModel(pluginData = [], mavenPluginXmls = []) }
}
