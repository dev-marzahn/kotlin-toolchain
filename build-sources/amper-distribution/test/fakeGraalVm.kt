import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.io.path.setPosixFilePermissions
import kotlin.io.path.writeText

private val freeLicense = """
    Your use of this Program is governed by the GraalVM Free Terms and
    Conditions including License for Early Adopter Versions set forth
    below, unless you have received this Program (alone or as part of
""".trimIndent()

internal fun writeGraalVmWhoseNativeImageRuns(home: Path, script: String): Map<String, String> {
    val nativeImage = (home / "bin").createDirectories() / "native-image"
    nativeImage.writeText("#!/bin/sh\n$script\n")
    nativeImage.setPosixFilePermissions(PosixFilePermissions.fromString("rwx------"))
    writeGraalVmVersionAndLicense(home)
    return mapOf("GRAALVM_HOME" to home.pathString)
}

internal fun writeGraalVmVersionAndLicense(
    home: Path,
    version: String = pinnedGraalVmVersion,
    license: String = freeLicense,
) {
    (home / "release").writeText("JAVA_VERSION=\"25.0.4\"\nGRAALVM_VERSION=\"$version\"\n")
    (home / "LICENSE.txt").writeText(license)
}
