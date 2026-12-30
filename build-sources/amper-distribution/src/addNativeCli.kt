import org.jetbrains.amper.plugins.Input
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import org.jetbrains.amper.stdlib.io.path.clean
import java.nio.file.Path
import kotlin.io.path.copyToRecursively
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.extension
import kotlin.io.path.listDirectoryEntries

@TaskAction
fun addNativeCli(
    @Input jvmDistributionDir: Path,
    @Input nativeCompilerDir: Path,
    @Input konanCompilerDir: Path,
    @Input nativeNoticesDir: Path,
    @Input configurationDir: Path,
    @Output outputDir: Path,
) {
    outputDir.clean()
    jvmDistributionDir.copyToRecursively(target = outputDir, followLinks = false, overwrite = false)
    nativeNoticesDir.copyToRecursively(target = outputDir, followLinks = false, overwrite = true)
    addCompiler(kotlinCompilerName, nativeCompilerDir, outputDir)
    addCompiler(konanCompilerName, konanCompilerDir, outputDir)

    NativeImage(
        mainClass = "org.jetbrains.amper.cli.MainKt",
        classpath = (outputDir / "lib").listDirectoryEntries().filter { it.extension == "jar" }.sorted(),
        configurationDir = configurationDir,
        preservedPackages = listOf(
            "com.android.repository.api",
            "com.android.repository.impl.generated.*",
            "com.android.repository.impl.meta",
            "com.android.repository.impl.sources.generated.*",
            "com.android.sdklib.repository",
            "com.android.sdklib.repository.generated.*",
            "com.android.sdklib.repository.meta",
            "com.android.sdklib.repository.sources.generated.*",
            "com.intellij.*",
            "com.jetbrains.cidr.*",
            "jetbrains.buildServer.messages.*",
            "kotlinx.coroutines.*",
            "org.eclipse.jgit.*",
            "org.jetbrains.amper.*",
            "org.jetbrains.yaml.*",
            "org.toml.*",
        ),
        classesInitializedAtBuildTime =
            listOf("com.google.common", "org.xml.sax", "sun.misc.Unsafe\$MemoryAccessOption"),
    ).build(outputDir / "bin" / "kotlin-cli")
}

internal fun addCompiler(name: String, compilerDir: Path, distributionDir: Path) {
    val folderOfItsOwn = distributionDir / "compilers" / name
    folderOfItsOwn.createParentDirectories()
    compilerDir.copyToRecursively(target = folderOfItsOwn, followLinks = false, overwrite = false)
}
