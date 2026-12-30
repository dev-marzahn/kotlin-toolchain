import org.jetbrains.amper.buildinfo.AmperBuild
import org.jetbrains.amper.plugins.ExecutionAvoidance
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import org.jetbrains.amper.stdlib.hashing.sha256String
import org.jetbrains.amper.stdlib.io.path.clean
import org.jetbrains.amper.wrapper.AmperWrappers
import org.jetbrains.amper.wrapper.GitHubRelease
import org.jetbrains.amper.wrapper.ReleaseArchive
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.io.path.isRegularFile
import kotlin.io.path.notExists

private const val withoutMacosExecutablesVariable = "KOTLIN_TOOLCHAIN_WITHOUT_MACOS_EXECUTABLES"

@TaskAction(ExecutionAvoidance.Disabled)
fun generateReleaseScripts(@Output scriptsDir: Path) {
    scriptsDir.clean()
    writeReleaseScripts(
        scriptsDir = scriptsDir,
        archivesDir = Path(requiredVariable("KOTLIN_TOOLCHAIN_ARCHIVES_DIR")),
        version = AmperBuild.mavenVersion,
        tag = requiredVariable("KOTLIN_TOOLCHAIN_RELEASE_TAG"),
        withoutMacosExecutables = booleanVariable(withoutMacosExecutablesVariable) ?: false,
    )
}

internal fun writeReleaseScripts(
    scriptsDir: Path,
    archivesDir: Path,
    version: String,
    tag: String,
    withoutMacosExecutables: Boolean = false,
) {
    fun checksumOf(archive: ReleaseArchive): String {
        val file = archivesDir / archive.fileName(version)
        check(file.isRegularFile()) { "The scripts need the checksum of every archive, but there is no $file" }
        return file.sha256String()
    }

    if (withoutMacosExecutables) {
        val macosArchive = archivesDir / ReleaseArchive.MacosAarch64.fileName(version)
        check(macosArchive.notExists()) {
            "$withoutMacosExecutablesVariable says that there are no executables for the Mac, but there is $macosArchive"
        }
    }
    AmperWrappers.generate(
        targetDir = scriptsDir,
        amperVersion = version,
        amperDistTgzSha256 = checksumOf(ReleaseArchive.Jvm),
        release = GitHubRelease(
            tag = tag,
            macosAarch64Sha256 = if (withoutMacosExecutables) null else checksumOf(ReleaseArchive.MacosAarch64),
            linuxX64Sha256 = checksumOf(ReleaseArchive.LinuxX64),
        ),
    )
}

private fun requiredVariable(name: String): String =
    checkNotNull(variable(name)) { "Set $name to generate the scripts of a release" }

private fun booleanVariable(name: String): Boolean? {
    val value = variable(name) ?: return null
    return checkNotNull(value.toBooleanStrictOrNull()) { "$name must be 'true' or 'false', but is '$value'" }
}

private fun variable(name: String): String? = System.getenv(name)?.takeIf { it.isNotEmpty() }
