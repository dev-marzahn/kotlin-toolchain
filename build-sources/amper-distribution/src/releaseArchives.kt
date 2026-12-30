import org.jetbrains.amper.buildinfo.AmperBuild
import org.jetbrains.amper.plugins.Input
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import org.jetbrains.amper.stdlib.io.path.clean
import org.jetbrains.amper.system.info.Arch
import org.jetbrains.amper.system.info.OsFamily
import org.jetbrains.amper.system.info.SystemInfo
import org.jetbrains.amper.wrapper.releaseArchivePrefix
import java.nio.file.Path
import kotlin.io.path.div

internal enum class ReleaseArchive(private val system: String, val requiredNotices: List<String>) {
    MacosAarch64("macos-aarch64", noticesOfNativeArchives),
    LinuxX64("linux-x64", noticesOfNativeArchives),
    Jvm("jvm", noticesOfEveryArchive);

    fun fileName(version: String): String = "$releaseArchivePrefix-$version-$system.tgz"
}

@TaskAction
fun packNativeArchive(@Input distributionDir: Path, @Output archiveDir: Path) {
    pack(distributionDir, archiveDir, nativeArchiveOfThisMachine())
}

@TaskAction
fun packJvmArchive(@Input distributionDir: Path, @Output archiveDir: Path) {
    pack(distributionDir, archiveDir, ReleaseArchive.Jvm)
}

private fun pack(distributionDir: Path, archiveDir: Path, archive: ReleaseArchive) {
    checkNotices(distributionDir, archive.requiredNotices)
    archiveDir.clean()
    distributionDir.tarGzTo(archiveDir / archive.fileName(AmperBuild.mavenVersion))
}

private fun nativeArchiveOfThisMachine(): ReleaseArchive {
    val machine = SystemInfo.CurrentHost
    return when {
        machine.family == OsFamily.MacOs && machine.arch == Arch.Arm64 -> ReleaseArchive.MacosAarch64
        machine.family == OsFamily.Linux && machine.arch == Arch.X64 -> ReleaseArchive.LinuxX64
        else -> error("There is no archive with native executables for ${machine.familyArch}")
    }
}
