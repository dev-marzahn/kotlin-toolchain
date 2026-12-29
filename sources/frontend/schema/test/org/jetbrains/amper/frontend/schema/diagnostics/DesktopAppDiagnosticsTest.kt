package org.jetbrains.amper.frontend.schema.diagnostics

import org.jetbrains.amper.frontend.helpers.FrontendTestCaseBase
import org.jetbrains.amper.frontend.helpers.diagnosticsTest
import org.junit.jupiter.api.Tag
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.test.Test

@Tag("gold-file")
class DesktopAppDiagnosticsTest : FrontendTestCaseBase(Path("testResources") / "diagnostics" / "desktop-app") {

    @Test
    fun `a library cannot be a desktop app`() {
        diagnosticsTest("desktop-app-in-library")
    }

    @Test
    fun `a desktop app without macOS settings has no bundle ID`() {
        diagnosticsTest("no-macos-settings")
    }

    @Test
    fun `macOS settings without a bundle ID`() {
        diagnosticsTest("no-bundle-id")
    }

    @Test
    fun `values that macOS does not accept and paths that do not exist`() {
        diagnosticsTest("invalid-values")
    }

    @Test
    fun `other values that macOS does not accept and an icon that is no icns file`() {
        diagnosticsTest("other-invalid-values")
    }
}
