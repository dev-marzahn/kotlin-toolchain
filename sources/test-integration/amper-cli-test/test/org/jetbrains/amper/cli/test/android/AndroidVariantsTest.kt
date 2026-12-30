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
import org.junit.jupiter.api.Tag
import java.nio.file.Path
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
    fun `a variant based on release is shrunk and not debuggable, and signed with its own key`() = runSlowTest {
        val projectDir = testProject("android/variants")
        createReleaseKey(projectDir)

        val result = runCliWithoutJvm(
            projectDir,
            "build", "--variant=debug", "--variant=release", "--variant=smoke",
        )

        assertEquals(
            mapOf(
                "Debug" to BuiltApk(isDebuggable = true, isShrunk = false, signer = "Android Debug"),
                "Release" to BuiltApk(isDebuggable = false, isShrunk = true, signer = "Release"),
                "Smoke" to BuiltApk(isDebuggable = false, isShrunk = true, signer = "Android Debug"),
            ),
            ["Debug", "Release", "Smoke"].associateWith { inspectApk(result.apkOf(it)) },
        )
    }

    private data class BuiltApk(val isDebuggable: Boolean, val isShrunk: Boolean, val signer: String)

    private suspend fun inspectApk(apk: Path) = BuiltApk(
        isDebuggable = "application-debuggable" in describeApk(apk),
        isShrunk = "Lcom/example/variants/Unused;" !in classesOf(apk),
        signer = signerOf(apk),
    )

    private suspend fun describeApk(apk: Path): List<String> = AndroidTools.prepareForTests()
        .aapt2("dump", "badging", apk.pathString)
        .checkExitCodeIsZero().stdout.lines()

    private fun classesOf(apk: Path): Set<String> {
        val dexFiles = DexFileFactory.loadDexContainer(apk.toFile(), Opcodes.forApi(34))
        return dexFiles.dexEntryNames
            .flatMap { dexFiles.getEntry(it)!!.dexFile.classes }
            .mapTo(mutableSetOf()) { it.type }
    }

    private fun signerOf(apk: Path): String {
        val verification = ApkVerifier.Builder(apk.toFile()).build().verify()
        assertEquals([], verification.allErrors.map { it.toString() })
        val signer = LdapName(verification.signerCertificates.single().subjectX500Principal.name)
        return signer.rdns.single { it.type == "CN" }.value.toString()
    }

    private fun AmperCliResult.apkOf(variant: String): Path =
        getTaskOutputPath(":variants:buildAndroid$variant").walk().single { it.extension == "apk" }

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
