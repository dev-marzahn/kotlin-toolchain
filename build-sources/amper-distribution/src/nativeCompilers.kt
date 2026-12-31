import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.core.AmperUserCacheInitializationFailure
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.core.downloader.Downloader
import org.jetbrains.amper.events.sink.NoopEventSink
import org.jetbrains.amper.frontend.schema.DefaultVersions
import org.jetbrains.amper.frontend.schema.DiscouragedDirectDefaultVersionAccess
import org.jetbrains.amper.kotlin.native.KonanDistribution
import org.jetbrains.amper.kotlin.native.downloadAndExtractKotlinNative
import org.jetbrains.amper.plugins.Classpath
import org.jetbrains.amper.plugins.Input
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import org.jetbrains.amper.stdlib.io.path.clean
import java.nio.file.Path
import kotlin.io.path.copyToRecursively
import kotlin.io.path.createDirectories
import kotlin.io.path.div

internal const val kotlinCompilerName = "kotlin-compiler"
internal const val konanCompilerName = "konan-compiler"

private val preservedPsiPackages = listOf(
    "org.jetbrains.kotlin.com.intellij.lang.*",
    "org.jetbrains.kotlin.com.intellij.psi.*",
)

private val preservedInteropPackages = listOf(
    "clang",
    "llvm",
    "kotlinx.cinterop.*",
    "org.jetbrains.kotlin.backend.konan.llvm",
    "org.jetbrains.kotlin.native.interop.indexer",
)

private val classesInitializedAtBuildTime = listOf("sun.misc.Unsafe\$MemoryAccessOption")

private const val findJdkClassesWhenTheCompilerStarts = "--initialize-at-run-time=jdk.internal.jrtfs.SystemImage"

private val compilerOptions = listOf(
    "-H:+AddAllCharsets",
    "-H:+AllowJRTFileSystem",
    "--add-opens=java.base/java.lang=ALL-UNNAMED",
    "--add-opens=java.base/java.io=ALL-UNNAMED",
    "--add-opens=java.base/java.nio=ALL-UNNAMED",
    "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED",
)

@TaskAction
fun buildNativeCompiler(
    @Input classpath: Classpath,
    @Input configurationDir: Path,
    @Input finishedCompilersDir: Path,
    @Output compilersDir: Path,
) {
    compilersDir.clean()
    finishedCompilersDir.copyToRecursively(target = compilersDir, followLinks = false, overwrite = false)

    NativeImage(
        mainClass = "org.jetbrains.amper.nativecompiler.MainKt",
        classpath = classpath.resolvedFiles,
        configurationDir = configurationDir,
        preservedPackages = preservedPsiPackages,
        classesInitializedAtBuildTime = classesInitializedAtBuildTime,
        options = compilerOptions + listOf(
            "--add-modules=jdk.compiler",
            "--add-opens=java.desktop/javax.swing=ALL-UNNAMED",
            findJdkClassesWhenTheCompilerStarts,
        ),
    ).buildInOwnFolder(kotlinCompilerName, compilersDir)
}

@OptIn(DiscouragedDirectDefaultVersionAccess::class)
@TaskAction
fun buildKonanCompiler(
    @Input pluginsClasspath: Classpath,
    @Input configurationDir: Path,
    @Input sharedMetadataDir: Path,
    @Output compilersDir: Path,
) {
    compilersDir.clean()

    NativeImage(
        mainClass = "org.jetbrains.kotlin.cli.utilities.MainKt",
        classpath = konanCompilerClasspath(pluginsClasspath, DefaultVersions.kotlin),
        configurationDir = configurationDir,
        sharedMetadataDirs = listOf(sharedMetadataDir),
        preservedPackages = preservedPsiPackages + preservedInteropPackages +
                "org.jetbrains.kotlin.cli.common.arguments",
        classesInitializedAtBuildTime = classesInitializedAtBuildTime,
        options = compilerOptions,
    ).buildInOwnFolder(konanCompilerName, compilersDir)
}

internal fun NativeImage.buildInOwnFolder(
    name: String,
    parentDir: Path,
    environment: Map<String, String> = System.getenv(),
) {
    val folder = (parentDir / name).createDirectories()
    build(folder / name, environment)
}

private fun konanCompilerClasspath(plugins: Classpath, kotlinVersion: String): List<Path> {
    val konanDistribution = downloadKonanDistribution(kotlinVersion)
    val compilerJar = konanDistribution.konanLibDir / "kotlin-native-compiler-embeddable.jar"
    return listOf(compilerJar) + plugins.resolvedFiles
}

internal fun downloadKonanDistribution(kotlinVersion: String): KonanDistribution = runBlocking {
    val distribution = context(NoopEventSink) {
        Downloader.downloadAndExtractKotlinNative(kotlinVersion, userCacheRoot())
    }
    checkNotNull(distribution) { "Kotlin/Native $kotlinVersion is not available for the current platform" }
}

private fun userCacheRoot(): AmperUserCacheRoot = when (val result = AmperUserCacheRoot.fromCurrentUserResult()) {
    is AmperUserCacheRoot -> result
    is AmperUserCacheInitializationFailure -> error(result.defaultMessage)
}
