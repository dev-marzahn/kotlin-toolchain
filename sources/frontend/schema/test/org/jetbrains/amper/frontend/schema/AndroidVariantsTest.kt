/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.frontend.schema

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.AndroidSigning
import org.jetbrains.amper.frontend.AndroidVariant
import org.jetbrains.amper.frontend.LocalModuleDependency
import org.jetbrains.amper.frontend.MavenDependency
import org.jetbrains.amper.frontend.Model
import org.jetbrains.amper.frontend.Notation
import org.jetbrains.amper.frontend.helpers.FrontendTestCaseBase
import org.jetbrains.amper.frontend.helpers.readTestProjectModel
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.problems.reporting.Level
import org.jetbrains.amper.util.BuildType
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.div
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

internal class AndroidVariantsTest : FrontendTestCaseBase(Path("testResources") / "android") {

    @Test
    fun `an app has debug and release without describing them`() {
        val variants = readVariantsProject().module("app-without-variants").androidVariants

        assertEquals(["debug", "release"], variants.map { it.name })
        assertEquals([BuildType.Debug, BuildType.Release], variants.map { it.buildType })
        assertEquals([AndroidSigning.DebugKey, AndroidSigning.Unsigned], variants.map { it.signing })
        assertEquals([], variants.flatMap { it.dependencies + it.forbiddenDependencies })
    }

    @Test
    fun `a library has no variants`() {
        assertEquals([], readVariantsProject().module("library").androidVariants)
    }

    @Test
    fun `an added variant goes back to the build type of the variant it is based on`() {
        val variants = readVariantsProject().module("app").androidVariants

        assertEquals(
            mapOf(
                "debug" to BuildType.Debug,
                "release" to BuildType.Release,
                "smoke" to BuildType.Release,
                "smokeOnDevice" to BuildType.Release,
                "store" to BuildType.Release,
                "beta" to BuildType.Release,
                "unsigned" to BuildType.Release,
                "staging" to BuildType.Debug,
            ),
            variants.associate { it.name to it.buildType },
        )
    }

    @Test
    fun `a variant takes over the signing of the variant it is based on unless it has its own`() {
        val app = readVariantsProject().module("app")
        val moduleDir = app.source.moduleDir

        assertEquals(
            mapOf(
                "debug" to AndroidSigning.DebugKey,
                "release" to AndroidSigning.Keystore(moduleDir / "release.properties"),
                "smoke" to AndroidSigning.DebugKey,
                "smokeOnDevice" to AndroidSigning.DebugKey,
                "store" to AndroidSigning.Keystore(moduleDir / "release.properties"),
                "beta" to AndroidSigning.Keystore(moduleDir / "beta.properties"),
                "unsigned" to AndroidSigning.Unsigned,
                "staging" to AndroidSigning.DebugKey,
            ),
            app.androidVariants.associate { it.name to it.signing },
        )
    }

    @Test
    fun `a variant adds its own ending to the application ID, or else that of the nearest variant it goes back to`() {
        val app = readVariantsProject().module("app")

        assertEquals(
            mapOf(
                "debug" to "com.example.app.debug",
                "release" to "com.example.app",
                "smoke" to "com.example.app.smoke",
                "smokeOnDevice" to "com.example.app.on_device.v2",
                "store" to "com.example.app.store",
                "beta" to "com.example.app.store",
                "unsigned" to "com.example.app.store",
                "staging" to "com.example.app",
            ),
            app.androidVariants.associate { it.name to it.applicationId },
        )
    }

    @Test
    fun `naming environment variables turns signing on unless it is disabled`() {
        val release = AndroidSigning.Environment(
            storeFile = "STORE_FILE",
            storePassword = "STORE_PASSWORD",
            keyAlias = "KEY_ALIAS",
            keyPassword = "KEY_PASSWORD",
        )
        val beta = AndroidSigning.Environment(
            storeFile = "BETA_STORE_FILE",
            storePassword = "BETA_PASSWORD",
            keyAlias = "BETA_KEY_ALIAS",
            keyPassword = "BETA_PASSWORD",
        )

        assertEquals(
            mapOf(
                "debug" to AndroidSigning.DebugKey,
                "release" to release,
                "beta" to beta,
                "internal" to beta,
                "unsigned" to AndroidSigning.Unsigned,
            ),
            readVariantsProject().module("app-signed-from-environment").androidVariants.associate { it.name to it.signing },
        )
    }

    @Test
    fun `a variant has only the dependencies and forbidden dependencies it names`() {
        val variants = readVariantsProject().module("app").androidVariants

        assertEquals(
            mapOf(
                "debug" to ["demo", "com.example:inspector:1.0"],
                "smoke" to ["demo", "com.example:leaks:2.0"],
            ),
            variants.namesOf { it.dependencies },
        )
        assertEquals(
            mapOf("release" to ["demo", "com.example:inspector", "com.example:leaks:2.0"]),
            variants.namesOf { it.forbiddenDependencies },
        )
        val inspector = variants.first().dependencies.filterIsInstance<MavenDependency>().single()
        assertFalse(inspector.compile)
    }

    private fun readVariantsProject(): Model {
        val problemReporter = CollectingProblemReporter()
        val model = context(problemReporter) { readTestProjectModel((base / "variants").absolute()) }
        assertEquals([], problemReporter.problems.filter { it.level == Level.Error }.map { it.message })
        return model
    }

    private fun Model.module(name: String): AmperModule = modules.single { it.userReadableName == name }

    private fun List<AndroidVariant>.namesOf(
        dependencies: (AndroidVariant) -> List<Notation>,
    ): Map<String, List<String>> = associate { it.name to dependencies(it).map(::nameOf) }
        .filterValues { it.isNotEmpty() }

    private fun nameOf(dependency: Notation): String = when (dependency) {
        is LocalModuleDependency -> dependency.module.userReadableName
        is MavenDependency -> dependency.coordinates.toString()
        else -> error("Unexpected dependency $dependency")
    }
}
