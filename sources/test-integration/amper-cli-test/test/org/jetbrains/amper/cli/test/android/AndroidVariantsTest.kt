package org.jetbrains.amper.cli.test.android

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import org.jetbrains.amper.test.AmperCliResult
import org.jetbrains.amper.test.JavaHomeMode
import org.jetbrains.amper.test.processes.checkExitCodeIsZero
import org.junit.jupiter.api.Tag
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

@Tag("cli-test-group-android")
class AndroidVariantsTest : CliTestBase() {

    @Test
    fun `each variant has its own key, code, manifest and resources, and a demo module only where it names one`() = runSlowTest {
        val projectDir = testProject("android/variants")
        createReleaseKey(projectDir / "app")

        val result = runCliWithoutJvm(
            projectDir,
            "build", "--variant=debug", "--variant=release", "--variant=smoke",
        )

        assertEquals(
            mapOf(
                "Debug" to BuiltApk(
                    isDebuggable = true,
                    isShrunk = false,
                    signer = "Android Debug",
                    label = "Variants",
                    permissions = setOf(),
                    textsInCode = setOf("text of common", "text of debug", "text of demo"),
                    hasDemoData = true,
                ),
                "Release" to BuiltApk(
                    isDebuggable = false,
                    isShrunk = true,
                    signer = "Release",
                    label = "Variants",
                    permissions = setOf(),
                    textsInCode = setOf("text of common", "text of release"),
                    hasDemoData = false,
                ),
                "Smoke" to BuiltApk(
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
            isDebuggable = "application-debuggable" in description,
            isShrunk = dexFiles.none { dex -> dex.classes.any { it.type == "Lcom/example/variants/Unused;" } },
            signer = signerOf(apk),
            label = description.valuesOf("application-label:").single(),
            permissions = description.valuesOf("uses-permission: name=").toSet(),
            textsInCode = dexFiles.flatMap { it.stringSection }.filterTo(mutableSetOf()) { it.startsWith("text of ") },
            hasDemoData = ZipFile(apk.toFile()).use { it.getEntry("demo-data.txt") != null },
        )
    }

    private suspend fun runCliWithoutJvm(projectDir: Path, vararg args: String): AmperCliResult = runCli(
        projectDir,
        *args,
        amperJavaHomeMode = JavaHomeMode.Custom(tempRoot / "no-jvm"),
        configureAndroidHome = true,
    )

    private suspend fun createReleaseKey(projectDir: Path) {
        val password = "password"
        val alias = "release"
        val keystore = projectDir / "release.keystore"
        runProcess(
            command = [
                (Path(System.getProperty("java.home")) / "bin" / "keytool").pathString,
                "-genkeypair", "-keyalg", "RSA", "-dname", "CN=Release",
                "-keystore", keystore.pathString, "-storepass", password, "-alias", alias, "-keypass", password,
            ],
            outputMode = ProcessOutputMode.capture(),
        ).checkExitCodeIsZero()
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
