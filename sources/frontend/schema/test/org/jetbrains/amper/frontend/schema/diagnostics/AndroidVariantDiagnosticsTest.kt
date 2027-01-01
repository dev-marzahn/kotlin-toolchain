package org.jetbrains.amper.frontend.schema.diagnostics

import org.jetbrains.amper.frontend.helpers.FrontendTestCaseBase
import org.jetbrains.amper.frontend.helpers.diagnosticsTest
import org.junit.jupiter.api.Tag
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.test.Test
import kotlin.test.assertEquals

@Tag("gold-file")
class AndroidVariantDiagnosticsTest :
    FrontendTestCaseBase(Path("testResources") / "diagnostics" / "android" / "variants") {

    @Test
    fun `a library cannot have variants`() {
        diagnosticsTest("in-library")
    }

    @Test
    fun `a template cannot have variants`() {
        diagnosticsTest("in-template") { problems ->
            assertEquals(["Unknown property `variants`"], problems.map { it.message })
        }
    }

    @Test
    fun `an added variant is based on another existing variant`() {
        diagnosticsTest("based-on")
    }

    @Test
    fun `a variant name fits into folder and task names`() {
        diagnosticsTest("names")
    }

    @Test
    fun `dependencies of a variant exist and have no qualifier`() {
        diagnosticsTest("dependencies")
    }

    @Test
    fun `a variant cannot depend on a loop, a module without Android or a Swift package`() {
        diagnosticsTest(
            "module-dependencies/app/module",
            additionalFiles = listOf(
                "module-dependencies/demo/module.yaml",
                "module-dependencies/ios-only/module.yaml",
            ),
        )
    }

    @Test
    fun `nothing inside a variant has a platform qualifier`() {
        diagnosticsTest("qualifiers")
    }

    @Test
    fun `the signing of a variant is either a key or an enabled keystore`() {
        diagnosticsTest("signing")
    }

    @Test
    fun `a key from the environment excludes a properties file and the debug key`() {
        diagnosticsTest("signing-environment")
    }

    @Test
    fun `a missing or incomplete keystore is reported at the variant that names it`() {
        diagnosticsTest("keystore")
    }

    @Test
    fun `an ending of the application ID is empty or made of valid parts that each start with a dot`() {
        diagnosticsTest("application-id-suffix")
    }
}
