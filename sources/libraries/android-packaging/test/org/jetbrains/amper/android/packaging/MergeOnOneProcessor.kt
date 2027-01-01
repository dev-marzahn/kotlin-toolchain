package org.jetbrains.amper.android.packaging

import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.pathString

internal object MergeOnOneProcessor {
    fun start(appManifest: Path, outputDirectory: Path): Process {
        val jvm = testJvm(
            mainClass = MergeOnOneProcessor::class,
            arguments = [appManifest.pathString, outputDirectory.pathString],
            jvmOptions = ["-XX:ActiveProcessorCount=1"],
        )
        jvm.environment().remove("JAVA_TOOL_OPTIONS")
        return jvm.start()
    }

    @JvmStatic
    fun main(arguments: Array<String>) {
        val [appManifest, outputDirectory] = arguments
        val _ = mergeTestApp(AppManifests(main = Path(appManifest), overlay = null), Path(outputDirectory))
    }
}
