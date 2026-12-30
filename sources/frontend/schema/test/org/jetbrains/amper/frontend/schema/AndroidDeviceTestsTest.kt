package org.jetbrains.amper.frontend.schema

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.LocalModuleDependency
import org.jetbrains.amper.frontend.Model
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.helpers.FrontendTestCaseBase
import org.jetbrains.amper.frontend.helpers.readTestProjectModel
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.div
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

internal class AndroidDeviceTestsTest : FrontendTestCaseBase(Path("testResources") / "android") {

    @Test
    fun `a module of device tests is an Android module with its tests in src`() {
        val walk = readDeviceTestsProject().module("walk")
        val tests = walk.leafFragments.single { !it.isTest }

        assertEquals(setOf(Platform.ANDROID), walk.leafPlatforms)
        assertEquals([walk.source.moduleDir / "src"], tests.sourceRoots)
        assertEquals(
            ["android-library", "multiplatform-library"],
            tests.externalDependencies.filterIsInstance<LocalModuleDependency>().map { it.module.userReadableName },
        )
    }

    @Test
    fun `the model gives the tested app if there is one`() {
        val model = readDeviceTestsProject()

        assertSame(model.module("app"), model.module("walk").testedApp)
        assertNull(model.module("library-tests").testedApp)
        assertNull(model.module("app").testedApp)
    }

    @Test
    fun `a test APK without an application ID takes the namespace`() {
        val model = readDeviceTestsProject()

        assertEquals("com.example.walk", model.module("walk").testApplicationId())
        assertEquals("com.example.library.tests", model.module("library-tests").testApplicationId())
    }

    private fun readDeviceTestsProject(): Model {
        val problemReporter = CollectingProblemReporter()
        val model = context(problemReporter) { readTestProjectModel((base / "device-tests").absolute()) }
        assertEquals([], problemReporter.problems.map { it.message })
        return model
    }

    private fun Model.module(name: String): AmperModule = modules.single { it.userReadableName == name }

    private fun AmperModule.testApplicationId(): String =
        leafFragments.single { !it.isTest }.settings.android.testApplicationId(this)
}
