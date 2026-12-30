import org.jetbrains.amper.frontend.schema.DefaultVersions
import org.jetbrains.amper.frontend.schema.DiscouragedDirectDefaultVersionAccess
import org.jetbrains.amper.plugins.Classpath
import org.jetbrains.amper.plugins.Input
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import org.jetbrains.amper.stdlib.io.path.clean
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.copyToRecursively
import kotlin.io.path.createDirectories
import kotlin.io.path.div

@OptIn(DiscouragedDirectDefaultVersionAccess::class)
@TaskAction
fun collectNativeNotices(
    @Input compilerClasspath: Classpath,
    @Input konanPluginsClasspath: Classpath,
    @Input ourLicenseFile: Path,
    @Output outputDir: Path,
) {
    outputDir.clean()
    copyGraalVmNotices(pinnedGraalVmHome(System.getenv()), outputDir)
    copyKotlinNotices(downloadKonanDistribution(DefaultVersions.kotlin).homeDir, outputDir)
    stageThirdPartyParts(
        listName = "THIRD-PARTY-COMPILERS.txt",
        parts = thirdPartyPartsOf(
            jars = compilerClasspath.resolvedFiles + konanPluginsClasspath.resolvedFiles,
            projectDir = ourLicenseFile.parent,
        ),
        targetDir = outputDir,
    )
}

private fun copyGraalVmNotices(graalVmHome: Path, targetDir: Path) {
    val graalVmDir = (targetDir / "licenses" / "graalvm").createDirectories()
    (graalVmHome / "LICENSE.txt").copyTo(targetDir / "licenses" / "GraalVM-GFTC.txt")
    (graalVmHome / "license-information-user-manual.zip").copyTo(graalVmDir / "license-information-user-manual.zip")
    (graalVmHome / "legal").copyToRecursively(graalVmDir / "legal", followLinks = true, overwrite = false)
}

private fun copyKotlinNotices(konanHome: Path, targetDir: Path) {
    (konanHome / "licenses").copyToRecursively(targetDir / "licenses" / "kotlin", followLinks = true, overwrite = false)
}
