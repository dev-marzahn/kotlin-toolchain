package org.jetbrains.amper.android.packaging

import java.nio.file.Path
import java.util.Properties
import kotlin.io.path.inputStream

data class AarMetadata(
    val libraryName: String,
    val minCompileSdk: Int?,
    val requiresDesugaring: Boolean,
) {
    companion object {
        fun read(libraryName: String, file: Path): AarMetadata {
            val properties = Properties().apply { file.inputStream().use(::load) }
            return AarMetadata(
                libraryName = libraryName,
                minCompileSdk = properties.getProperty("minCompileSdk")?.toIntOrNull(),
                requiresDesugaring = properties.getProperty("coreLibraryDesugaringEnabled").toBoolean(),
            )
        }
    }
}

fun checkAarMetadata(libraries: List<AarMetadata>, compileSdk: Int, desugaringEnabled: Boolean) {
    val problems = libraries.flatMap { library -> library.unmetRequirements(compileSdk, desugaringEnabled) }
    if (problems.isNotEmpty()) throw AndroidPackagingException(problems.joinToString("\n"))
}

private fun AarMetadata.unmetRequirements(compileSdk: Int, desugaringEnabled: Boolean): List<String> = buildList {
    if (minCompileSdk != null && minCompileSdk > compileSdk) {
        add("Dependency '$libraryName' requires compileSdk $minCompileSdk or later, but the module uses $compileSdk.")
    }
    if (requiresDesugaring && !desugaringEnabled) {
        add(
            "Dependency '$libraryName' requires core library desugaring to be enabled. " +
                    "Set 'settings.android.desugaring: enabled' in the application module."
        )
    }
}
