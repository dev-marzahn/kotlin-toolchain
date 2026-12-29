import org.jetbrains.amper.plugins.Input
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import org.jetbrains.amper.stdlib.io.path.clean
import java.io.File
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.copyToRecursively
import kotlin.io.path.div
import kotlin.io.path.extension
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.pathString

private val reflectivelyUsedPackages = listOf(
    "com.intellij.*",
    "com.jetbrains.cidr.*",
    "org.jetbrains.amper.*",
    "org.jetbrains.yaml.*",
    "org.toml.*",
    "kotlinx.coroutines.*",
)

private val classesInitializedAtBuildTime =
    listOf("com.google.common", "org.xml.sax", "sun.misc.Unsafe\$MemoryAccessOption")

@TaskAction
fun addNativeCli(
    @Input jvmDistributionDir: Path,
    @Input metadataDir: Path,
    @Output outputDir: Path,
) {
    outputDir.clean()
    jvmDistributionDir.copyToRecursively(target = outputDir, followLinks = false, overwrite = false)

    val process = ProcessBuilder(nativeImageCommand(outputDir / "lib", metadataDir, outputDir / "bin" / "kotlin-cli"))
        .inheritIO()
        .start()
    val exitCode = process.waitFor()
    check(exitCode == 0) { "native-image failed with exit code $exitCode" }
}

private fun nativeImageCommand(librariesDir: Path, metadataDir: Path, executable: Path): List<String> {
    val graalVmHome = checkNotNull(System.getenv("GRAALVM_HOME")) {
        "GRAALVM_HOME must point to GraalVM 25 or newer to build the native CLI"
    }
    val classpath = librariesDir.listDirectoryEntries().filter { it.extension == "jar" }.sorted()
    return listOf(
        (Path(graalVmHome) / "bin" / "native-image").pathString,
        "-Ob",
        "--no-fallback",
        "-H:+UnlockExperimentalVMOptions",
        "-H:ConfigurationFileDirectories=${metadataDir.listDirectoryEntries().joinToString(",") { it.pathString }}",
        "-H:Preserve=${reflectivelyUsedPackages.joinToString(",") { "package=$it" }}",
        "--initialize-at-build-time=${classesInitializedAtBuildTime.joinToString(",")}",
        "--initialize-at-run-time=io.netty",
        "--enable-native-access=ALL-UNNAMED",
        "--enable-url-protocols=http,https",
        "-J--sun-misc-unsafe-memory-access=allow",
        "-cp", classpath.joinToString(File.pathSeparator),
        "-o", executable.pathString,
        "org.jetbrains.amper.cli.MainKt",
    )
}
