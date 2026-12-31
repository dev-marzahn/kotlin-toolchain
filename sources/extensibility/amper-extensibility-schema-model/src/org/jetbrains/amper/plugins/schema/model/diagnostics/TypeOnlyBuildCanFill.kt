package org.jetbrains.amper.plugins.schema.model.diagnostics

import kotlinx.serialization.Serializable
import org.jetbrains.amper.plugins.schema.model.SourceLocation

@Serializable
class TypeOnlyBuildCanFill(
    override val source: SourceLocation,
    val typeName: String,
) : KotlinSchemaBuildProblem() {
    override val messageKey get() = "schema.type.only.build.can.fill"
    override val args get() = arrayOf(typeName)
}
