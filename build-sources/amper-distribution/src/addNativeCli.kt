import org.jetbrains.amper.plugins.Input
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import org.jetbrains.amper.stdlib.io.path.clean
import java.nio.file.Path
import kotlin.io.path.copyToRecursively
import kotlin.io.path.div
import kotlin.io.path.extension
import kotlin.io.path.listDirectoryEntries

private const val cliName = "kotlin-cli"

@TaskAction
fun addNativeCli(
    @Input settingsFile: Path,
    @Input jvmDistributionDir: Path,
    @Input compilersDir: Path,
    @Input nativeNoticesDir: Path,
    @Input configurationDir: Path,
    @Input serializerMetadataDir: Path,
    @Output outputDir: Path,
) {
    outputDir.clean()
    jvmDistributionDir.copyToRecursively(target = outputDir, followLinks = false, overwrite = false)
    nativeNoticesDir.copyToRecursively(target = outputDir, followLinks = false, overwrite = true)
    compilersDir.copyToRecursively(target = outputDir / "compilers", followLinks = false, overwrite = false)

    NativeImage(
        settings = readNativeBuildSettings(settingsFile),
        mainClass = "org.jetbrains.amper.cli.MainKt",
        classpath = (outputDir / "lib").listDirectoryEntries().filter { it.extension == "jar" }.sorted(),
        configurationDir = configurationDir,
        sharedMetadataDirs = [serializerMetadataDir],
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
            "jetbrains.buildServer.messages.*",
            "kotlinx.coroutines.*",
            "org.eclipse.jgit.*",
        ),
        classesInitializedAtBuildTime =
            listOf("com.google.common", "org.xml.sax", "sun.misc.Unsafe\$MemoryAccessOption"),
    ).addCliTo(outputDir / "bin")
}

private fun NativeImage.addCliTo(binDir: Path) = when (settings.purpose) {
    BuildPurpose.Development -> takeFromSharedFolderOrBuild(cliName, targetDir = binDir)
    BuildPurpose.Version -> build(binDir / cliName)
}
