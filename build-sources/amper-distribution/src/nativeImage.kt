import java.io.File
import java.nio.file.Path
import java.util.zip.GZIPInputStream
import kotlin.io.path.createTempFile
import kotlin.io.path.deleteIfExists
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.inputStream
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.outputStream
import kotlin.io.path.pathString

internal class NativeImage(
    val settings: NativeBuildSettings,
    val mainClass: String,
    val classpath: List<Path>,
    val configurationDir: Path,
    val sharedMetadataDirs: List<Path> = emptyList(),
    val preservedPackages: List<String>,
    val classesInitializedAtBuildTime: List<String>,
    val options: List<String> = emptyList(),
) {
    val compressedProfile: Path?
        get() = when (settings.purpose) {
            BuildPurpose.Development -> null
            BuildPurpose.Version -> (configurationDir / "profile.iprof.gz").takeIf { it.exists() }
        }

    val metadataDirs: List<Path>
        get() = configurationDir.listDirectoryEntries().filter { it.isDirectory() }.sorted() + sharedMetadataDirs

    val everyOption: List<String> = [
        "--no-fallback",
        "-H:+UnlockExperimentalVMOptions",
        "-H:Preserve=${preservedPackages.joinToString(",") { "package=$it" }}",
        "--initialize-at-build-time=${classesInitializedAtBuildTime.joinToString(",")}",
        "--enable-native-access=ALL-UNNAMED",
        "--enable-url-protocols=http,https",
        "-J--sun-misc-unsafe-memory-access=allow",
    ] + memoryOptionsFor16GigabyteMachines + settings.purpose.optimizationOptions + options
}

private val BuildPurpose.optimizationOptions: List<String>
    get() = when (this) {
        BuildPurpose.Development -> ["-Ob", compileNativeImageWithC2, aimAt5PercentOfTheTimeForGc]
        BuildPurpose.Version -> []
    }

private const val compileNativeImageWithC2 = "-J-XX:-UseJVMCICompiler"
private const val aimAt5PercentOfTheTimeForGc = "-J-XX:GCTimeRatio=19"

internal fun NativeImage.build(executable: Path, environment: Map<String, String> = System.getenv()) {
    val compressedProfile = compressedProfile
    if (compressedProfile == null) {
        runNativeImage(command(executable, environment))
        return
    }
    val profile = createTempFile(suffix = ".iprof")
    try {
        GZIPInputStream(compressedProfile.inputStream()).use { input ->
            profile.outputStream().use { input.copyTo(it) }
        }
        runNativeImage(command(executable, environment, "--pgo=$profile"))
    } finally {
        profile.deleteIfExists()
    }
}

private val memoryOptionsFor16GigabyteMachines =
    listOf("-J-Xmx12g", "-J-XX:MaxNewSize=1g", "-J-XX:+UseCompactObjectHeaders")

private fun runNativeImage(command: List<String>) {
    val exitCode = ProcessBuilder(command).inheritIO().start().waitFor()
    check(exitCode == 0) { "native-image failed with exit code $exitCode" }
}

private fun NativeImage.command(
    executable: Path,
    environment: Map<String, String>,
    vararg profileOptions: String,
): List<String> = buildList {
    add((pinnedGraalVmHome(environment) / "bin" / "native-image").pathString)
    addAll(everyOption)
    add("-H:ConfigurationFileDirectories=${metadataDirs.joinToString(",") { it.pathString }}")
    environment["BUILD_SLOT_CPUS"]?.let { add("--parallelism=$it") }
    addAll(profileOptions)
    add("-cp")
    add(classpath.joinToString(File.pathSeparator))
    add("-o")
    add(executable.pathString)
    add(mainClass)
}
