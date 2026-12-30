package org.jetbrains.amper.test.server

import com.sun.net.httpserver.SimpleFileServer
import org.jetbrains.amper.stdlib.hashing.sha256String
import org.jetbrains.amper.wrapper.AmperWrappers
import org.jetbrains.amper.wrapper.GitHubRelease
import org.jetbrains.amper.wrapper.releaseArchivePrefix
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

class ForkReleaseServer(private val folder: Path) : AutoCloseable {

    private val releases = (folder / "releases").createDirectories()

    private val server = SimpleFileServer.createFileServer(
        InetSocketAddress(InetAddress.getLoopbackAddress(), 0),
        releases.toRealPath(),
        SimpleFileServer.OutputLevel.NONE,
    ).apply { start() }

    val url: String = "http://127.0.0.1:${server.address.port}"

    fun publish(version: String, tag: String = "v$version", macExecutables: Boolean = true): PublishedRelease {
        val release = PublishedRelease(version, tag, folder = (releases / tag).createDirectories())
        val systems = if (macExecutables) archiveSystems else archiveSystems - "macos-aarch64"
        systems.forEach { system -> packArchive(release, system) }
        AmperWrappers.generate(
            targetDir = release.folder,
            amperVersion = version,
            amperDistTgzSha256 = release.archive("jvm").sha256String(),
            release = GitHubRelease(
                tag = tag,
                macosAarch64Sha256 = if (macExecutables) release.archive("macos-aarch64").sha256String() else null,
                linuxX64Sha256 = release.archive("linux-x64").sha256String(),
            ),
        )
        return release
    }

    fun publishNewestStable(version: String): PublishedRelease {
        val release = publish(version)
        release.copyScriptsTo((releases / "latest").createDirectories())
        return release
    }

    private fun packArchive(release: PublishedRelease, system: String) {
        val distribution = folder / "distributions" / release.tag / system
        val launcher = (distribution / "bin").createDirectories() / "launcher.sh"
        launcher.writeText("echo \"\$KOTLIN_CLI_PINNING_SCRIPT\"\necho \"${release.tag} ${release.version} $system \$*\"")
        val archive = release.archive(system).pathString
        val tar = ProcessBuilder("tar", "-czf", archive, "-C", distribution.pathString, "bin").inheritIO().start()
        assertEquals(0, tar.waitFor())
    }

    override fun close() {
        server.stop(0)
    }
}

private val archiveSystems: List<String> = ["macos-aarch64", "linux-x64", "jvm"]

class PublishedRelease(val version: String, val tag: String, val folder: Path) {

    val scripts: List<Path> = [folder / "kotlin", folder / "kotlin.bat"]

    fun archive(system: String): Path = folder / "$releaseArchivePrefix-$version-$system.tgz"

    fun deleteArchives() {
        archiveSystems.forEach { system -> archive(system).deleteExisting() }
    }

    fun copyScriptsTo(targetDir: Path) {
        scripts.forEach { script -> script.copyTo(targetDir / script.name, overwrite = true) }
    }
}
