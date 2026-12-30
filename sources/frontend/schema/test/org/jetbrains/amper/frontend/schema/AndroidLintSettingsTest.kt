/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.frontend.schema

import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.aomBuilder.doReadProjectModel
import org.jetbrains.amper.frontend.helpers.FrontendTestCaseBase
import org.jetbrains.amper.frontend.helpers.readProjectContextWithTestFrontendResolver
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.div
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AndroidLintSettingsTest : FrontendTestCaseBase(Path("testResources") / "android" / "lint") {

    @Test
    fun `an app adds its own Lint settings to those of a template`() {
        val lint = readLintSettings("app")

        assertEquals("32.4.0", lint.version)
        assertEquals(base.absolute() / "shared" / "lint.xml", lint.config)
        assertEquals(base.absolute() / "app" / "lint-baseline.xml", lint.baseline)
        assertTrue(lint.warningsAsErrors)
        assertEquals(setOf("ChromeOsAbiSupport", "GradleDependency"), lint.disable.map { it.value }.toSet())
    }

    @Test
    fun `a library shares the config of the template and keeps the other defaults`() {
        val lint = readLintSettings("library")

        assertEquals(DefaultVersions.androidLint, lint.version)
        assertEquals(base.absolute() / "shared" / "lint.xml", lint.config)
        assertNull(lint.baseline)
        assertFalse(lint.warningsAsErrors)
        assertEquals(["ChromeOsAbiSupport"], lint.disable.map { it.value })
    }

    private fun readLintSettings(moduleName: String): AndroidLintSettings {
        val problemReporter = CollectingProblemReporter()
        val model = context(problemReporter) {
            val projectContext = readProjectContextWithTestFrontendResolver(base)
            runBlocking { projectContext.doReadProjectModel(pluginData = [], mavenPluginXmls = []) }
        }
        assertEquals([], problemReporter.problems.map { it.message })
        val module = assertNotNull(model.getModuleByNameOrNull(moduleName))
        return module.leafFragments.single { it.platform == Platform.ANDROID && !it.isTest }.settings.android.lint
    }
}
