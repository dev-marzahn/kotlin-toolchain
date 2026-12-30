package org.jetbrains.amper.test.server

import com.sun.net.httpserver.SimpleFileServer
import org.jetbrains.amper.stdlib.hashing.sha256String
import org.jetbrains.amper.wrapper.AmperWrappers
import org.jetbrains.amper.wrapper.GitHubRelease
import org.jetbrains.amper.wrapper.ReleaseArchive
import org.jetbrains.amper.wrapper.executablesFolder
import org.jetbrains.amper.wrapper.launcherScript
import org.jetbrains.amper.wrapper.pinningScriptVariable
import org.jetbrains.amper.wrapper.releaseTag
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.writeText
import kotlin.test.assertEquals

class ForkReleaseServer(
    private val folder: Path,
    private val fillDistribution: (Path, PublishedRelease, ReleaseArchive) -> Unit = ::addLauncherThatNamesItsArchive,
) : AutoCloseable {

    private val releases = (folder / "releases").createDirectories()

    private val server = SimpleFileServer.createFileServer(
        InetSocketAddress(InetAddress.getLoopbackAddress(), 0),
        releases.toRealPath(),
        SimpleFileServer.OutputLevel.NONE,
    ).apply { start() }

    val url: String = "http://127.0.0.1:${server.address.port}"

    fun publish(version: String, tag: String = releaseTag(version), macExecutables: Boolean = true): PublishedRelease {
        val release = PublishedRelease(version, tag, folder = (releases / tag).createDirectories())
        val archives = if (macExecutables) ReleaseArchive.entries else ReleaseArchive.entries - ReleaseArchive.MacosAarch64
        archives.forEach { archive -> pack(release, archive) }
        AmperWrappers.generate(
            targetDir = release.folder,
            amperVersion = version,
            amperDistTgzSha256 = release.archive(ReleaseArchive.Jvm).sha256String(),
            release = GitHubRelease(
                tag = tag,
                macosAarch64Sha256 = if (macExecutables) release.archive(ReleaseArchive.MacosAarch64).sha256String() else null,
                linuxX64Sha256 = release.archive(ReleaseArchive.LinuxX64).sha256String(),
            ),
        )
        return release
    }

    fun publishNewestStable(version: String): PublishedRelease {
        val release = publish(version)
        release.copyScriptsTo((releases / "latest").createDirectories())
        return release
    }

    private fun pack(release: PublishedRelease, archive: ReleaseArchive) {
        val distribution = (folder / "distributions" / release.tag / archive.system).createDirectories()
        fillDistribution(distribution, release, archive)
        val tar = ProcessBuilder("tar", "-czf", release.archive(archive).pathString, "-C", distribution.pathString, ".")
        assertEquals(0, tar.inheritIO().start().waitFor())
    }

    override fun close() {
        server.stop(0)
    }
}

private fun addLauncherThatNamesItsArchive(distribution: Path, release: PublishedRelease, archive: ReleaseArchive) {
    val launcher = (distribution / executablesFolder).createDirectories() / launcherScript
    launcher.writeText(
        "echo \"\$$pinningScriptVariable\"\necho \"${release.tag} ${release.version} ${archive.system} \$*\""
    )
}

class PublishedRelease(val version: String, val tag: String, val folder: Path) {

    val scripts: List<Path> = [folder / "kotlin", folder / "kotlin.bat"]

    fun archive(archive: ReleaseArchive): Path = folder / archive.fileName(version)

    fun deleteArchives() {
        ReleaseArchive.entries.forEach { archive -> archive(archive).deleteExisting() }
    }

    fun copyScriptsTo(targetDir: Path) {
        scripts.forEach { script -> script.copyTo(targetDir / script.name, overwrite = true) }
    }
}
