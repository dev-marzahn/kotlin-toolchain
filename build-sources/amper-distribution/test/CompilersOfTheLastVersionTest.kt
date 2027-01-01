import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.nio.file.Path
import java.util.zip.GZIPOutputStream
import kotlin.io.path.appendText
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.outputStream
import kotlin.io.path.pathString
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

private const val name = "kotlin-compiler"

@EnabledOnOs(OS.MAC, OS.LINUX)
class CompilersOfTheLastVersionTest {

    @TempDir
    private lateinit var tempDir: Path

    private val graalVmHome by lazy { tempDir / "graalvm" }
    private val configurationDir by lazy { tempDir / "native-image" }
    private val module by lazy { tempDir / "amper-native-compiler-jvm.jar" }
    private val library by lazy { tempDir / "kotlin-compiler-embeddable-2.4.0.jar" }
    private val lastVersion by lazy { tempDir / "last version" }

    private lateinit var compiler: NativeImage

    @BeforeEach
    fun buildLastVersion() {
        (graalVmHome / "bin").createDirectories()
        writeGraalVmVersionAndLicense(graalVmHome)
        writeMetadata("kotlin")
        writeMetadata("recorded")
        writeProfile("profile")
        module.writeText("module")
        library.writeText("library")
        compiler = nativeImage()
        compiler.takeFromLastVersionOrBuild(name, lastVersion / "compilers", graalVmThatBuilds("last"))
    }

    enum class Change(internal val apply: CompilersOfTheLastVersionTest.() -> Unit) {
        Module({ module.appendText(" changed") }),
        Library({ library.appendText(" changed") }),
        KotlinVersion({
            val newLibrary = tempDir / "kotlin-compiler-embeddable-2.4.1.jar"
            newLibrary.writeText("library")
            compiler = nativeImage(classpath = [module, newLibrary])
        }),
        OrderOfTheLibraries({ compiler = nativeImage(classpath = [library, module]) }),
        Metadata({ (configurationDir / "recorded" / "reachability-metadata.json").appendText(" ") }),
        NewMetadata({ writeMetadata("koin") }),
        SharedMetadata({ compiler = nativeImage(sharedMetadataDirs = [configurationDir / "kotlin"]) }),
        Profile({ writeProfile("new profile") }),
        NoProfile({ (configurationDir / "profile.iprof.gz").deleteExisting() }),
        GraalVm({ (graalVmHome / "release").appendText("BUILD=2\n") }),
        Options({ compiler = nativeImage(options = ["-H:+AddAllCharsets"]) }),
        PreservedPackages({ compiler = nativeImage(preservedPackages = ["org.example"]) }),
        ClassesInitializedAtBuildTime({ compiler = nativeImage(classesInitializedAtBuildTime = ["org.example"]) }),
        MainClass({ compiler = nativeImage(mainClass = "OtherKt") }),
    }

    @Test
    fun `a compiler is taken from the last version when nothing that goes into it changed`() {
        assertEquals("last", compilerOfNextVersion())
    }

    @ParameterizedTest
    @EnumSource
    fun `a compiler is built when something that goes into it changed`(change: Change) {
        change.apply(this)

        assertEquals("next", compilerOfNextVersion())
    }

    @Test
    fun `a compiler is built when there is no last version`() {
        assertEquals("next", compilerOfNextVersion(lastVersion = null))
        assertEquals("next", compilerOfNextVersion(lastVersion = tempDir / "not downloaded"))
    }

    @Test
    fun `a compiler is built when the last version doesn't say what went into its own`() {
        (lastVersion / "compilers" / name / "inputs.txt").deleteExisting()

        assertEquals("next", compilerOfNextVersion())
    }

    private fun compilerOfNextVersion(lastVersion: Path? = this.lastVersion): String {
        val compilers = createTempDirectory(tempDir, "next version")
        val variable = lastVersion?.let { mapOf("KOTLIN_TOOLCHAIN_LAST_VERSION_DIR" to it.pathString) }.orEmpty()
        compiler.takeFromLastVersionOrBuild(name, compilers, graalVmThatBuilds("next") + variable)
        return (compilers / name / name).readText()
    }

    private fun nativeImage(
        mainClass: String = "MainKt",
        classpath: List<Path> = [module, library],
        sharedMetadataDirs: List<Path> = [],
        preservedPackages: List<String> = [],
        classesInitializedAtBuildTime: List<String> = [],
        options: List<String> = [],
    ) = NativeImage(
        settings = NativeBuildSettings(BuildPurpose.Version),
        mainClass = mainClass,
        classpath = classpath,
        configurationDir = configurationDir,
        sharedMetadataDirs = sharedMetadataDirs,
        preservedPackages = preservedPackages,
        classesInitializedAtBuildTime = classesInitializedAtBuildTime,
        options = options,
    )

    private fun graalVmThatBuilds(content: String): Map<String, String> {
        val nativeImage = graalVmHome / "bin" / "native-image"
        nativeImage.writeText("#!/bin/sh\nwhile [ \"$1\" != -o ]; do shift; done\nprintf $content > \"$2\"\n")
        nativeImage.toFile().setExecutable(true)
        return mapOf("GRAALVM_HOME" to graalVmHome.pathString)
    }

    private fun writeMetadata(folder: String) {
        ((configurationDir / folder).createDirectories() / "reachability-metadata.json").writeText("{}")
    }

    private fun writeProfile(content: String) {
        GZIPOutputStream((configurationDir / "profile.iprof.gz").outputStream()).use { it.write(content.toByteArray()) }
    }
}
