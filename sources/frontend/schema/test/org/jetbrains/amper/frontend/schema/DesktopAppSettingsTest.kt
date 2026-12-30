package org.jetbrains.amper.frontend.schema

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.helpers.FrontendTestCaseBase
import org.jetbrains.amper.frontend.helpers.readTestProjectModel
import org.jetbrains.amper.frontend.messages.renderMessage
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.test.MacOrLinuxOnly
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectory
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DesktopAppSettingsTest : FrontendTestCaseBase(Path("testResources") / "desktop-app") {

    @Test
    fun `the model holds every setting of the desktop app`() {
        val module = readModule("all-settings")
        val desktopApp = module.desktopApp()
        val packagingDir = base.absolute() / "all-settings" / "packaging"

        assertEquals("Example", desktopApp.effectiveName(module))
        assertEquals("1.2.0", desktopApp.version)
        assertEquals(["-Xmx512m"], desktopApp.jvmArgs.map { it.value })
        assertEquals(["java.instrument"], desktopApp.jdkModules.map { it.value })
        assertEquals(packagingDir / "resources", desktopApp.appResources)
        assertEquals("com.example.app", desktopApp.macos.bundleId)
        assertEquals(packagingDir / "icon.icns", desktopApp.macos.icon)
    }

    @Test
    fun `settings that are left out have defaults`() {
        val module = readModule("only-required-settings")
        val desktopApp = module.desktopApp()

        assertEquals("only-required-settings", desktopApp.effectiveName(module))
        assertEquals("1.0.0", desktopApp.version)
        assertEquals([], desktopApp.jvmArgs)
        assertEquals([], desktopApp.jdkModules)
        assertNull(desktopApp.appResources)
        assertNull(desktopApp.macos.icon)
    }

    @Test
    @MacOrLinuxOnly
    fun `a module folder that cannot name the app is an error at the desktop app`() {
        val moduleDir = (testProjectDir / "f:g").createDirectory()
        val moduleFile = (base / "only-required-settings" / "module.yaml").copyTo(moduleDir / "module.yaml")
        (testProjectDir / "project.yaml").writeText("modules:\n  - \"f:g\"\n")

        val problemReporter = CollectingProblemReporter()
        context(problemReporter) { readTestProjectModel(testProjectDir) }

        val message = "The name `f:g` cannot be a file name. " +
                "Use a name without `/`, `:` and control characters that is not `.` or `..`."
        assertEquals(["$moduleFile:5:5: $message"], problemReporter.problems.map(::renderMessage))
    }

    private fun readModule(name: String): AmperModule {
        val problemReporter = CollectingProblemReporter()
        val model = context(problemReporter) { readTestProjectModel(base) }
        assertEquals([], problemReporter.problems.map { it.message })
        return assertNotNull(model.getModuleByNameOrNull(name))
    }

    private fun AmperModule.desktopApp(): DesktopAppSettings =
        assertNotNull(leafFragments.single { !it.isTest }.settings.jvm.desktopApp)
}
