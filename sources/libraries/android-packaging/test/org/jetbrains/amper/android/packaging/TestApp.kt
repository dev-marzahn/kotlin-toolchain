package org.jetbrains.amper.android.packaging

import java.nio.file.Path
import kotlin.io.path.div

internal fun mergeTestApp(manifests: AppManifests, outputDirectory: Path): Path {
    val output = outputDirectory / "merged.xml"
    mergeManifests(
        app = AndroidAppIdentity(
            namespace = "com.example",
            applicationId = "com.example.app",
            minSdk = 26,
            targetSdk = 36,
            debuggable = false,
        ),
        version = AndroidAppVersion(code = 1, name = "1.0"),
        appManifests = manifests,
        libraryManifests = [],
        output = output,
        originsOfOutput = outputDirectory / "origins.txt",
    )
    return output
}
