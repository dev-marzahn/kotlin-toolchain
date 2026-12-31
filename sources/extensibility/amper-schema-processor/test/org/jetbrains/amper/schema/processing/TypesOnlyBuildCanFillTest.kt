package org.jetbrains.amper.schema.processing

import org.jetbrains.amper.plugins.schema.model.PluginDeclarationsRequest
import org.jetbrains.amper.plugins.schema.model.SourceLocation
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class TypesOnlyBuildCanFillTest {
    @TempDir
    lateinit var sourceDir: Path

    @Test
    fun `a task parameter that only the build can fill is an error`() {
        assertEquals(
            ["@Input sources: CompilationSources" to MESSAGE],
            errorsIn("@TaskAction fun lint(@Input sources: CompilationSources, @Input requested: PlatformSources) {}"),
        )
    }

    @Test
    fun `a setting that only the build can fill is an error, also inside a collection`() {
        assertEquals(
            ["nested" to MESSAGE],
            errorsIn("@Configurable interface Settings { val nested: Map<String, List<CompilationSources>> }"),
        )
    }

    private fun errorsIn(declaration: String): List<Pair<String, String>> {
        (sourceDir / "plugin.kt").writeText("import org.jetbrains.amper.plugins.*\n$declaration")
        val request = PluginDeclarationsRequest.Request(moduleName = "test-plugin", sourceDir = sourceDir)
        return runSchemaProcessor(PluginDeclarationsRequest([request])).single().diagnostics.map { error ->
            val range = assertIs<SourceLocation>(error.source).range
            declaration.substring(range.start.column, range.end.column) to error.message
        }
    }
}

private const val MESSAGE = "`org.jetbrains.amper.plugins.CompilationSources` can't be used here, " +
        "because `plugin.yaml` and `module.yaml` can't set its properties"
