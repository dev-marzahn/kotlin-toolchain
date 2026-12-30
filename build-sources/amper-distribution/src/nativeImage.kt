import java.io.File
import java.nio.file.Path
import java.util.zip.GZIPInputStream
import kotlin.io.path.Path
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
    val mainClass: String,
    val classpath: List<Path>,
    val configurationDir: Path,
    val sharedMetadataDirs: List<Path> = emptyList(),
    val preservedPackages: List<String>,
    val classesInitializedAtBuildTime: List<String>,
    val options: List<String> = emptyList(),
)

internal fun NativeImage.build(executable: Path, environment: Map<String, String> = System.getenv()) {
    val compressedProfile = configurationDir / "profile.iprof.gz"
    if (!compressedProfile.exists()) {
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
    val metadataDirs = configurationDir.listDirectoryEntries().filter { it.isDirectory() } + sharedMetadataDirs
    add((graalVmHome(environment) / "bin" / "native-image").pathString)
    add("--no-fallback")
    add("-H:+UnlockExperimentalVMOptions")
    add("-H:ConfigurationFileDirectories=${metadataDirs.joinToString(",") { it.pathString }}")
    add("-H:Preserve=${preservedPackages.joinToString(",") { "package=$it" }}")
    add("--initialize-at-build-time=${classesInitializedAtBuildTime.joinToString(",")}")
    add("--enable-native-access=ALL-UNNAMED")
    add("--enable-url-protocols=http,https")
    add("-J--sun-misc-unsafe-memory-access=allow")
    addAll(memoryOptionsFor16GigabyteMachines)
    environment["BUILD_SLOT_CPUS"]?.let { add("--parallelism=$it") }
    addAll(profileOptions)
    addAll(options)
    add("-cp")
    add(classpath.joinToString(File.pathSeparator))
    add("-o")
    add(executable.pathString)
    add(mainClass)
}

private fun graalVmHome(environment: Map<String, String>): Path = Path(checkNotNull(environment["GRAALVM_HOME"]) {
    "GRAALVM_HOME must point to GraalVM 25 or newer to build the native executables"
})
