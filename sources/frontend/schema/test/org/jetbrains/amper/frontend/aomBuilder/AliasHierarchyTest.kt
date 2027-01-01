package org.jetbrains.amper.frontend.aomBuilder

import org.jetbrains.amper.frontend.helpers.readTestProjectModel
import org.jetbrains.amper.frontend.refinedFragments
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class AliasHierarchyTest {
    @TempDir
    lateinit var projectDir: Path

    @Test
    fun `an alias with the platforms of built-in groups is between these groups and the single platforms`() {
        assertEquals(
            mapOf(
                "common" to [],
                "native" to ["common"],
                "apple" to ["native"],
                "ios" to ["apple"],
                "phones" to ["ios"],
                "iosArm64" to ["phones"],
                "iosSimulatorArm64" to ["phones"],
            ),
            refinedFragmentsByName(
                platforms = "iosArm64, iosSimulatorArm64",
                aliases = "phones: [ iosArm64, iosSimulatorArm64 ]",
            ),
        )
    }

    @Test
    fun `an alias of one platform is between that platform and every group that contains it`() {
        assertEquals(
            mapOf(
                "common" to [],
                "shared" to ["common"],
                "desktop" to ["shared"],
                "jvm" to ["desktop"],
                "android" to ["shared"],
            ),
            refinedFragmentsByName(
                platforms = "jvm, android",
                aliases = "{ desktop: [ jvm ], shared: [ jvm, android ] }",
            ),
        )
    }

    private fun refinedFragmentsByName(platforms: String, aliases: String): Map<String, List<String>> {
        (projectDir / "module.yaml").writeText(
            """
            product:
              type: kmp/lib
              platforms: [ $platforms ]
            aliases:
              $aliases
            """.trimIndent()
        )
        val model = context(CollectingProblemReporter()) { readTestProjectModel(projectDir) }
        return model.modules.single().fragments
            .filter { !it.isTest }
            .associate { fragment -> fragment.name to fragment.refinedFragments.map { it.name } }
    }
}
