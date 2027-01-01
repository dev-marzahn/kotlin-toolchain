package org.jetbrains.amper.frontend

import org.jetbrains.amper.util.BuildType
import java.nio.file.Path

class AndroidVariant(
    val name: String,
    val buildType: BuildType,
    val applicationId: String?,
    val dependencies: List<Notation>,
    val forbiddenDependencies: List<Notation>,
    val signing: AndroidSigning,
)

sealed interface AndroidSigning {
    data object DebugKey : AndroidSigning
    data class Keystore(val propertiesFile: Path) : AndroidSigning
    data class Environment(
        val storeFile: String,
        val storePassword: String,
        val keyAlias: String,
        val keyPassword: String,
    ) : AndroidSigning
    data object Unsigned : AndroidSigning
}
