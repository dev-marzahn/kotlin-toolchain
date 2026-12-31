/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.cli.test.compilerplugins

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.assertStdoutContains
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.frontend.schema.DefaultVersions
import org.jetbrains.amper.test.NeedsExecutables
import org.junit.jupiter.api.Tag
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertTrue

@Tag("cli-test-group-compilerplugins")
class CompilerPluginsTest : CliTestBase() {

    @Test
    fun koin() = runSlowTest {
        val projectRoot = testProject("compiler-plugin-koin")
        val result = runCli(projectDir = projectRoot, "run")
        result.assertStdoutContains("Hello 'Alice' (alice@example.com)!")
    }

    @Test
    @NeedsExecutables
    fun `koin in the bundled compiler`() = runSlowTest {
        val projectRoot = testProject("compiler-plugin-koin")
        val moduleFile = projectRoot / "module.yaml"
        moduleFile.writeText(
            moduleFile.readText()
                .replace("version: 2.3.21", "version: ${DefaultVersions.kotlin}")
                .replace("koin-compiler-plugin:1.1.0", "koin-compiler-plugin:1.3.0-Beta1")
        )
        val result = runCli(projectDir = projectRoot, "run")
        result.assertStdoutContains("Hello 'Alice' (alice@example.com)!")

        val abi = result.buildDir / "artifacts/CompiledJvmArtifact/compiler-plugin-koinjvm/kotlin-abi"
        assertTrue(abi.exists(), "Only the bundled compiler writes '$abi'")
    }

    @Test
    fun koin_test() = runSlowTest {
        val projectRoot = testProject("compiler-plugin-koin")
        // need -XX:+EnableDynamicAgentLoading to remove the bytebuddy warning and have empty stderr
        // need -Xshare:off to remove the warning about class data sharing not being usable (caused by the agent AFAIU)
        runCli(projectDir = projectRoot, "test", "--jvm-args=-XX:+EnableDynamicAgentLoading", "--jvm-args=-Xshare:off")
    }

    @Test
    fun metro() = runSlowTest {
        val projectRoot = testProject("compiler-plugin-metro")
        val result = runCli(projectDir = projectRoot, "run")
        result.assertStdoutContains("Hourly forecast")
    }
}
