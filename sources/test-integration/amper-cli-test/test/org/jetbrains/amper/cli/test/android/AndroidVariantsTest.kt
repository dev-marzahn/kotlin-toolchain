package org.jetbrains.amper.cli.test.android

import com.android.apksig.ApkVerifier
import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.getTaskOutputPath
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import org.jetbrains.amper.test.AmperCliResult
import org.jetbrains.amper.test.JavaHomeMode
import org.jetbrains.amper.test.android.AndroidTools
import org.jetbrains.amper.test.processes.checkExitCodeIsZero
import org.jf.dexlib2.DexFileFactory
import org.jf.dexlib2.Opcodes
import org.jf.dexlib2.dexbacked.DexBackedDexFile
import org.junit.jupiter.api.Tag
import java.nio.file.Path
import java.util.zip.ZipFile
import javax.naming.ldap.LdapName
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.io.path.extension
import kotlin.io.path.pathString
import kotlin.io.path.walk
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
            ["Debug", "Release", "Smoke"].associateWith { inspectApk(result.apkOf(it)) },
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

    private suspend fun describeApk(apk: Path): List<String> = AndroidTools.prepareForTests()
        .aapt2("dump", "badging", apk.pathString)
        .checkExitCodeIsZero().stdout.lines()

    private fun List<String>.valuesOf(prefix: String): List<String> =
        filter { it.startsWith(prefix) }.map { it.removePrefix(prefix).removeSurrounding("'") }

    private fun dexFilesOf(apk: Path): List<DexBackedDexFile> {
        val container = DexFileFactory.loadDexContainer(apk.toFile(), Opcodes.forApi(34))
        return container.dexEntryNames.map { container.getEntry(it)!!.dexFile }
    }

    private fun signerOf(apk: Path): String {
        val verification = ApkVerifier.Builder(apk.toFile()).build().verify()
        assertEquals([], verification.allErrors.map { it.toString() })
        val signer = LdapName(verification.signerCertificates.single().subjectX500Principal.name)
        return signer.rdns.single { it.type == "CN" }.value.toString()
    }

    private fun AmperCliResult.apkOf(variant: String): Path =
        getTaskOutputPath(":app:buildAndroid$variant").walk().single { it.extension == "apk" }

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
