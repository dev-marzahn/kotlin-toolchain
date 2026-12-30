import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.writeText

private val freeLicense = """
    Your use of this Program is governed by the GraalVM Free Terms and
    Conditions including License for Early Adopter Versions set forth
    below, unless you have received this Program (alone or as part of
""".trimIndent()

internal fun writeGraalVmVersionAndLicense(
    home: Path,
    version: String = pinnedGraalVmVersion,
    license: String = freeLicense,
) {
    (home / "release").writeText("JAVA_VERSION=\"25.0.4\"\nGRAALVM_VERSION=\"$version\"\n")
    (home / "LICENSE.txt").writeText(license)
}
