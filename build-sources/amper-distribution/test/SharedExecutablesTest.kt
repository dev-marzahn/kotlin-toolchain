import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.appendText
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.div
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.setLastModifiedTime
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.toJavaInstant

@EnabledOnOs(OS.MAC, OS.LINUX)
class SharedExecutablesTest {

    @TempDir
    private lateinit var tempDir: Path

    private val sharedFolder by lazy { tempDir / "shared" }
    private val library by lazy { tempDir / "library.jar" }

    @BeforeEach
    fun writeInputs() {
        library.writeText("library")
        (tempDir / "native-image").createDirectories()
    }

    @Test
    fun `another worktree takes an executable with the same inputs`() {
        takeOrBuild(graalVmThatBuilds("first"))

        assertEquals("first", takeOrBuild(graalVmThatBuilds("second")))
    }

    @Test
    fun `an executable is built when something that goes into it changed`() {
        takeOrBuild(graalVmThatBuilds("first"))
        library.appendText(" changed")

        assertEquals("second", takeOrBuild(graalVmThatBuilds("second")))
    }

    @Test
    fun `a build with NATIVE_IMAGE_OPTIONS leaves nothing that one without them takes`() {
        takeOrBuild(graalVmThatBuilds("checked"), optionsOfEnvironment = "--exact-reachability-metadata")

        assertEquals("usual", takeOrBuild(graalVmThatBuilds("usual")))
    }

    @Test
    fun `a build that ended halfway leaves nothing that another one takes`() {
        assertFailsWith<IllegalStateException> { takeOrBuild(graalVmThatBuilds("half", exitCode = 1)) }

        assertEquals("whole", takeOrBuild(graalVmThatBuilds("whole")))
        assertEquals(1, sharedEntries().size)
    }

    @Test
    fun `two builds at once run native-image once`() {
        val graalVm = graalVmThatBuilds("built", beforeBuilding = "echo run >> '${tempDir / "runs.txt"}'")

        val builds = runBlocking(Dispatchers.IO) {
            List(2) { async { takeOrBuild(graalVm) } }.awaitAll()
        }

        assertEquals(["built", "built"], builds)
        assertEquals("run\n", (tempDir / "runs.txt").readText())
    }

    @Test
    fun `only an executable that no build used for two weeks is removed`() {
        takeOrBuild(graalVmThatBuilds("old"))
        val oldEntry = sharedEntries().single()
        library.writeText("other library")

        oldEntry.pretendLastUseWas(13.days)
        takeOrBuild(graalVmThatBuilds("other"))
        assertEquals(2, sharedEntries().size)

        oldEntry.pretendLastUseWas(15.days)
        takeOrBuild(graalVmThatBuilds("other"))
        assertEquals(1, sharedEntries().size)
        assertEquals("other", takeOrBuild(graalVmThatBuilds("new")))
    }

    @Test
    fun `an old executable that a build takes stays`() {
        takeOrBuild(graalVmThatBuilds("old"))
        sharedEntries().single().pretendLastUseWas(15.days)

        assertEquals("old", takeOrBuild(graalVmThatBuilds("new")))
        assertEquals("old", takeOrBuild(graalVmThatBuilds("new")))
    }

    @Test
    fun `of each executable only the five used last stay`() {
        takeOrBuild(graalVmThatBuilds("cli"), name = "kotlin-cli")
        sharedEntries().single().pretendLastUseWas(10.days)
        val versions = (1..6).map { "version $it" }
        versions.forEachIndexed { index, version ->
            val entriesBefore = sharedEntries().toSet()
            library.writeText(version)
            takeOrBuild(graalVmThatBuilds(version))
            (sharedEntries() - entriesBefore).single().pretendLastUseWas((9 - index).days)
        }

        val stored = sharedEntries().map { (it / "files").listDirectoryEntries().single().readText() }

        assertEquals((versions.drop(1) + "cli").toSet(), stored.toSet())
    }

    private fun takeOrBuild(
        graalVm: Map<String, String>,
        name: String = "kotlin-compiler",
        optionsOfEnvironment: String = "",
    ): String {
        val targetDir = createTempDirectory(tempDir, "worktree")
        NativeImage(
            settings = NativeBuildSettings(BuildPurpose.Development, optionsOfEnvironment),
            mainClass = "MainKt",
            classpath = [library],
            configurationDir = tempDir / "native-image",
            preservedPackages = [],
            classesInitializedAtBuildTime = [],
        ).takeFromSharedFolderOrBuild(name, targetDir, sharedFolder, graalVm)
        assertEquals([name], targetDir.listDirectoryEntries().map { it.name })
        return (targetDir / name).readText()
    }

    private fun sharedEntries(): List<Path> = sharedFolder.listDirectoryEntries().filter { it.name != "lock" }

    private fun Path.pretendLastUseWas(age: Duration) {
        (this / "inputs.txt").setLastModifiedTime(FileTime.from((Clock.System.now() - age).toJavaInstant()))
    }

    private fun graalVmThatBuilds(content: String, exitCode: Int = 0, beforeBuilding: String = ":") =
        writeGraalVmWhoseNativeImageRuns(
            home = tempDir / "graalvm",
            script = """
                $beforeBuilding
                while [ "${'$'}1" != -o ]; do shift; done
                printf '$content' > "${'$'}2"
                exit $exitCode
            """.trimIndent(),
        )
}
