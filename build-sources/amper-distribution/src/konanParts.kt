import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.core.AmperUserCacheInitializationFailure
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.core.downloader.Downloader
import org.jetbrains.amper.events.sink.NoopEventSink
import org.jetbrains.amper.frontend.schema.DefaultVersions
import org.jetbrains.amper.frontend.schema.DiscouragedDirectDefaultVersionAccess
import org.jetbrains.amper.kotlin.native.KonanDistribution
import org.jetbrains.amper.kotlin.native.downloadAndExtractKotlinNative
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import org.jetbrains.amper.stdlib.io.path.clean
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.copyToRecursively
import kotlin.io.path.div

private const val compilerJarName = "kotlin-native-compiler-embeddable.jar"

internal class KonanParts(dir: Path) {
    val compilerJar: Path = dir / compilerJarName
    val licensesDir: Path = dir / "licenses"
}

@OptIn(DiscouragedDirectDefaultVersionAccess::class)
@TaskAction
fun copyKonanParts(@Output konanPartsDir: Path) {
    konanPartsDir.clean()
    val konan = downloadKonanDistribution(DefaultVersions.kotlin)
    val parts = KonanParts(konanPartsDir)
    (konan.konanLibDir / compilerJarName).copyTo(parts.compilerJar)
    (konan.homeDir / "licenses").copyToRecursively(parts.licensesDir, followLinks = true, overwrite = false)
}

private fun downloadKonanDistribution(kotlinVersion: String): KonanDistribution = runBlocking {
    val distribution = context(NoopEventSink) {
        Downloader.downloadAndExtractKotlinNative(kotlinVersion, userCacheRoot())
    }
    checkNotNull(distribution) { "Kotlin/Native $kotlinVersion is not available for the current platform" }
}

private fun userCacheRoot(): AmperUserCacheRoot = when (val result = AmperUserCacheRoot.fromCurrentUserResult()) {
    is AmperUserCacheRoot -> result
    is AmperUserCacheInitializationFailure -> error(result.defaultMessage)
}
