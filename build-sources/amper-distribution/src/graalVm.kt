import java.nio.file.Path
import java.util.Properties
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.inputStream
import kotlin.io.path.readText

internal const val pinnedGraalVmVersion = "25.0.4"

private const val startOfTheFreeLicense =
    "Your use of this Program is governed by the GraalVM Free Terms and Conditions including License for Early Adopter " +
            "Versions"

internal fun pinnedGraalVmHome(environment: Map<String, String>): Path {
    val home = Path(checkNotNull(environment["GRAALVM_HOME"]) {
        "GRAALVM_HOME must point to Oracle GraalVM $pinnedGraalVmVersion to build the native executables"
    })
    val license = home / "LICENSE.txt"
    val missingFiles = [home / "release", license].filterNot { it.exists() }
    check(missingFiles.isEmpty()) {
        "The native executables are built with Oracle GraalVM $pinnedGraalVmVersion, but GRAALVM_HOME is not its home. " +
                "These files are missing: ${missingFiles.joinToString()}"
    }
    val version = graalVmVersion(home)
    check(version == pinnedGraalVmVersion) {
        "The native executables are built with Oracle GraalVM $pinnedGraalVmVersion, but GRAALVM_HOME has version " +
                "$version: $home"
    }
    check(license.readText().replace(Regex("\\s+"), " ").trim().startsWith(startOfTheFreeLicense)) {
        "The native executables may only be handed out if GraalVM is under the GraalVM Free Terms and Conditions, but " +
                "this is another license: $license"
    }
    return home
}

private fun graalVmVersion(home: Path): String? {
    val release = Properties()
    (home / "release").inputStream().use { release.load(it) }
    return release.getProperty("GRAALVM_VERSION")?.trim('"')
}
