package org.jetbrains.amper.cli.test.android

import com.android.apksig.ApkVerifier
import org.jetbrains.amper.cli.test.utils.getTaskOutputPath
import org.jetbrains.amper.test.AmperCliResult
import org.jetbrains.amper.test.android.AndroidTools
import org.jetbrains.amper.test.processes.checkExitCodeIsZero
import org.jf.dexlib2.DexFileFactory
import org.jf.dexlib2.Opcodes
import org.jf.dexlib2.dexbacked.DexBackedDexFile
import java.nio.file.Path
import javax.naming.ldap.LdapName
import kotlin.io.path.extension
import kotlin.io.path.pathString
import kotlin.io.path.walk
import kotlin.test.assertEquals

internal fun AmperCliResult.apkOf(module: String, variant: String): Path =
    getTaskOutputPath(":$module:buildAndroid$variant").walk().single { it.extension == "apk" }

internal suspend fun describeApk(apk: Path): List<String> = AndroidTools.prepareForTests()
    .aapt2("dump", "badging", apk.pathString)
    .checkExitCodeIsZero().stdout.lines()

internal suspend fun dumpManifest(apk: Path): List<String> = AndroidTools.prepareForTests()
    .aapt2("dump", "xmltree", "--file", "AndroidManifest.xml", apk.pathString)
    .checkExitCodeIsZero().stdout.lines()

internal fun List<String>.valuesOf(prefix: String): List<String> =
    filter { it.startsWith(prefix) }.map { it.removePrefix(prefix).removeSurrounding("'") }

internal fun dexFilesOf(apk: Path): List<DexBackedDexFile> {
    val container = DexFileFactory.loadDexContainer(apk.toFile(), Opcodes.forApi(34))
    return container.dexEntryNames.map { container.getEntry(it)!!.dexFile }
}

internal fun signerOf(apk: Path): String {
    val verification = ApkVerifier.Builder(apk.toFile()).build().verify()
    assertEquals([], verification.allErrors.map { it.toString() })
    val signer = LdapName(verification.signerCertificates.single().subjectX500Principal.name)
    return signer.rdns.single { it.type == "CN" }.value.toString()
}
