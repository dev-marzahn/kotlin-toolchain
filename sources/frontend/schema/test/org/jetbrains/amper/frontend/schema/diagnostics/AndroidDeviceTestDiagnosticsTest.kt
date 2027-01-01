package org.jetbrains.amper.frontend.schema.diagnostics

import org.jetbrains.amper.frontend.helpers.FrontendTestCaseBase
import org.jetbrains.amper.frontend.helpers.diagnosticsTest
import org.junit.jupiter.api.Tag
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.test.Test

@Tag("gold-file")
class AndroidDeviceTestDiagnosticsTest :
    FrontendTestCaseBase(Path("testResources") / "diagnostics" / "android" / "device-tests") {

    @Test
    fun `only a module of device tests has a tested app`() {
        diagnosticsTest("tested-app-in-library/module", additionalFiles = ["app/module.yaml"])
    }

    @Test
    fun `the tested app is an existing module`() {
        diagnosticsTest("tested-app-missing/module")
    }

    @Test
    fun `a tested app whose own module file has an error is not reported as missing`() {
        diagnosticsTest("tested-app-unreadable/module", additionalFiles = ["unreadable-app/module.yaml"])
    }

    @Test
    fun `the tested app is an Android app`() {
        diagnosticsTest("tested-app-is-library/module", additionalFiles = ["library/module.yaml"])
    }

    @Test
    fun `the tested app is not a dependency of its tests`() {
        diagnosticsTest("tested-app-in-dependencies/module", additionalFiles = ["app/module.yaml"])
    }

    @Test
    fun `sources in the test folder are an error`() {
        diagnosticsTest("sources-in-test/module")
    }

    @Test
    fun `a test APK cannot have the application ID of the tested app`() {
        diagnosticsTest("same-application-id/module", additionalFiles = ["app/module.yaml"])
    }

    @Test
    fun `a namespace that the test APK takes cannot be the application ID of the tested app`() {
        diagnosticsTest("same-namespace/module", additionalFiles = ["app/module.yaml"])
    }

    @Test
    fun `a test APK cannot have the application ID of any variant of the tested app`() {
        diagnosticsTest("same-application-id-as-variant/module", additionalFiles = ["app-with-suffixes/module.yaml"])
    }

    @Test
    fun `tests inside the app need a tested app`() {
        diagnosticsTest("inside-app-without-tested-app/module")
    }

    @Test
    fun `tests inside the app do not have its namespace`() {
        diagnosticsTest("inside-app-with-same-namespace/module", additionalFiles = ["app/module.yaml"])
    }

    @Test
    fun `tests inside the app cannot enable desugaring on their own`() {
        diagnosticsTest("inside-app-with-desugaring/module", additionalFiles = ["app/module.yaml"])
    }

    @Test
    fun `the runner is not blank`() {
        diagnosticsTest("blank-runner/module")
    }

    @Test
    fun `only a module of device tests has settings for device tests`() {
        diagnosticsTest("settings-in-library/module")
    }

    @Test
    fun `neither a module nor a variant depends on a module of device tests`() {
        diagnosticsTest("depended-on/module", additionalFiles = ["walk/module.yaml"])
    }
}
