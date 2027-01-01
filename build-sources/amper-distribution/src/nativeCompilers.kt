import org.jetbrains.amper.plugins.Classpath
import org.jetbrains.amper.plugins.Input
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import org.jetbrains.amper.stdlib.io.path.clean
import java.nio.file.Path
import kotlin.io.path.copyToRecursively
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
    @Input purposeFile: Path,
    @Input classpath: Classpath,
    @Input configurationDir: Path,
    @Input finishedCompilersDir: Path,
    @Output compilersDir: Path,
) {
    compilersDir.clean()
    finishedCompilersDir.copyToRecursively(target = compilersDir, followLinks = false, overwrite = false)

    NativeImage(
        purpose = readBuildPurpose(purposeFile),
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
    ).addCompilerTo(compilersDir, kotlinCompilerName)
}

@TaskAction
fun buildKonanCompiler(
    @Input purposeFile: Path,
    @Input konanPartsDir: Path,
    @Input pluginsClasspath: Classpath,
    @Input configurationDir: Path,
    @Input sharedMetadataDir: Path,
    @Output compilersDir: Path,
) {
    compilersDir.clean()

    NativeImage(
        purpose = readBuildPurpose(purposeFile),
        mainClass = "org.jetbrains.kotlin.cli.utilities.MainKt",
        classpath = listOf(KonanParts(konanPartsDir).compilerJar) + pluginsClasspath.resolvedFiles,
        configurationDir = configurationDir,
        sharedMetadataDirs = listOf(sharedMetadataDir),
        preservedPackages = preservedPsiPackages + preservedInteropPackages +
                "org.jetbrains.kotlin.cli.common.arguments",
        classesInitializedAtBuildTime = classesInitializedAtBuildTime,
        options = compilerOptions,
    ).addCompilerTo(compilersDir, konanCompilerName)
}

private fun NativeImage.addCompilerTo(compilersDir: Path, name: String) = when (purpose) {
    BuildPurpose.Development -> takeFromSharedFolderOrBuild(name, targetDir = compilersDir / name)
    BuildPurpose.Version -> takeFromLastVersionOrBuild(name, compilersDir)
}
