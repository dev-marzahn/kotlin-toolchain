import org.jetbrains.amper.plugins.Classpath
import org.jetbrains.amper.plugins.Dependency
import org.jetbrains.amper.test.assertReleasedScriptsFindTheirFiles
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createDirectory
import kotlin.io.path.createFile
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.test.Test
import kotlin.test.assertEquals

private const val busyboxVersion = "FRP-1"

private object EmptyClasspath : Classpath {
    override val dependencies: List<Dependency> = []
    override val resolvedFiles: List<Path> = []
}

class ReleasedScriptsFitArchiveTest {

    @TempDir
    private lateinit var tempDir: Path

    @Test
    fun `released scripts find the files they start in the archive that the build packs`() {
        val thirdPartyStagingDir = (tempDir / "third-party").createDirectory()
        val distribution = tempDir / "distribution"
        val archive = tempDir / "cli.tgz"

        stageBusybox(distributionWithBusybox(), busyboxVersion, thirdPartyStagingDir)
        buildUnpackedDist(
            outputDir = distribution,
            baseClasspath = EmptyClasspath,
            thirdPartyStagingDir = thirdPartyStagingDir,
        )
        packArchive(distribution, archive, requiredNotices = [])

        assertReleasedScriptsFindTheirFiles(unpack(archive))
    }

    private fun distributionWithBusybox(): Path {
        val distribution = tempDir / "distribution that runs the build"
        val executables = (distribution / "bin").createDirectories()
        ["busybox64a.exe", "busybox64u.exe"].forEach { (executables / it).createFile() }
        val sources = (distribution / "third-party-sources").createDirectories()
        (sources / "busybox-w32-$busyboxVersion.tgz").createFile()
        return distribution
    }

    private fun unpack(archive: Path): Path {
        val target = (tempDir / "unpacked").createDirectory()
        val tar = ProcessBuilder("tar", "-xzf", archive.pathString, "-C", target.pathString)
        assertEquals(0, tar.inheritIO().start().waitFor())
        return target
    }
}
