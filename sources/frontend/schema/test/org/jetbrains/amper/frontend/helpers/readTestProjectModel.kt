/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.frontend.helpers

import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.frontend.Model
import org.jetbrains.amper.frontend.aomBuilder.doReadProjectModel
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.problems.reporting.ProblemReporter
import java.nio.file.Path

context(_: ProblemReporter)
internal fun readTestProjectModel(projectDir: Path, pluginData: List<PluginData> = []): Model {
    val projectContext = readTestProjectContext(projectDir)
    return runBlocking { projectContext.doReadProjectModel(pluginData, mavenPluginXmls = []) }
}
