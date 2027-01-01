package org.jetbrains.amper.cli.test.android

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.javaHomeOfTestedDistribution
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.test.EXECUTABLES_TAG
import org.junit.jupiter.api.Tag
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

@Tag("cli-test-group-android")
@Tag(EXECUTABLES_TAG)
class AndroidVariantsTest : CliTestBase() {

    @Test
    fun `each variant has its own application ID, key, code, manifest and resources, and a demo module only where it names one`() = runSlowTest {
        val projectDir = testProject("android/variants")
        createReleaseKey(projectDir / "app")

        val result = runCli(
            projectDir,
            "build", "--variant=debug", "--variant=release", "--variant=smoke",
            amperJavaHomeMode = javaHomeOfTestedDistribution,
            configureAndroidHome = true,
        )

        assertEquals(
            mapOf(
                "Debug" to BuiltApk(
                    applicationId = "com.example.variants.debug",
                    isDebuggable = true,
                    isShrunk = false,
                    signer = "Android Debug",
                    label = "Variants",
                    permissions = setOf(),
                    textsInCode = setOf("text of common", "text of debug", "text of demo"),
                    hasDemoData = true,
                ),
                "Release" to BuiltApk(
                    applicationId = "com.example.variants",
                    isDebuggable = false,
                    isShrunk = true,
                    signer = "Release",
                    label = "Variants",
                    permissions = setOf(),
                    textsInCode = setOf("text of common", "text of release"),
                    hasDemoData = false,
                ),
                "Smoke" to BuiltApk(
                    applicationId = "com.example.variants",
                    isDebuggable = false,
                    isShrunk = true,
                    signer = "Android Debug",
                    label = "Variants smoke",
                    permissions = setOf("android.permission.INTERNET"),
                    textsInCode = setOf("text of common", "text of smoke", "text of demo"),
                    hasDemoData = true,
                ),
            ),
            ["Debug", "Release", "Smoke"].associateWith { inspectApk(result.apkOf("app", it)) },
        )
    }

    private data class BuiltApk(
        val applicationId: String,
        val isDebuggable: Boolean,
        val isShrunk: Boolean,
        val signer: String,
        val label: String,
        val permissions: Set<String>,
        val textsInCode: Set<String>,
        val hasDemoData: Boolean,
    )

    private suspend fun inspectApk(apk: Path): BuiltApk {
        val description = describeApk(apk)
        val dexFiles = dexFilesOf(apk)
        return BuiltApk(
            applicationId = description.valuesOf("package: name='").single().substringBefore('\''),
            isDebuggable = "application-debuggable" in description,
            isShrunk = dexFiles.none { dex -> dex.classes.any { it.type == "Lcom/example/variants/Unused;" } },
            signer = signerOf(apk),
            label = description.valuesOf("application-label:").single(),
            permissions = description.valuesOf("uses-permission: name=").toSet(),
            textsInCode = dexFiles.flatMap { it.stringSection }.filterTo(mutableSetOf()) { it.startsWith("text of ") },
            hasDemoData = ZipFile(apk.toFile()).use { it.getEntry("demo-data.txt") != null },
        )
    }

    private suspend fun createReleaseKey(projectDir: Path) {
        val password = "password"
        val alias = "release"
        val keystore = projectDir / "release.keystore"
        createKeystore(keystore, password, alias, signer = "Release")
        (projectDir / "keystore.properties").writeText(
            """
            storeFile=${keystore.fileName}
            storePassword=$password
            keyAlias=$alias
            keyPassword=$password
            """.trimIndent()
        )
    }
}
