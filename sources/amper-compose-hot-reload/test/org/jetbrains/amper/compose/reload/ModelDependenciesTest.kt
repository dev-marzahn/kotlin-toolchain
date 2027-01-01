package org.jetbrains.amper.compose.reload

import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.frontend.MavenCoordinates
import org.jetbrains.amper.frontend.Model
import org.jetbrains.amper.frontend.PublishedPluginJar
import org.jetbrains.amper.frontend.ResolutionRepository
import org.jetbrains.amper.frontend.aomBuilder.readProjectModel
import org.jetbrains.amper.frontend.api.DefaultTrace
import org.jetbrains.amper.frontend.api.TraceableString
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.frontend.project.FetchedPlugin
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.problems.reporting.NoopProblemReporter
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectory
import kotlin.io.path.createFile
import kotlin.io.path.div
import kotlin.io.path.name
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class ModelDependenciesTest {

    @Test
    fun `the plugin files of local and published plugins are watched`(@TempDir tempDir: Path) {
        val project = tempDir.toRealPath()
        (project / "project.yaml").writeText("modules: [local-check]\nplugins: [./local-check]")
        val moduleDir = (project / "local-check").createDirectory()
        (moduleDir / "module.yaml").writeText("product: jvm/amper-plugin")
        val localPluginYaml = (moduleDir / "plugin.yaml").createFile()
        val publishedPluginYaml = (project / "published-check.plugin.yaml").createFile()

        val model = readModel(project, localPlugin = moduleDir, publishedPluginYaml)

        assertEquals(
            setOf(project / "project.yaml", moduleDir / "module.yaml", localPluginYaml, publishedPluginYaml),
            model.modelDependencies(),
        )
    }

    private fun readModel(projectRoot: Path, localPlugin: Path, publishedPluginYaml: Path): Model =
        context(NoopProblemReporter) {
            val projectContext = checkNotNull(AmperProjectContext.create(projectRoot, buildDir = null))
            runBlocking {
                projectContext.readProjectModel(
                    pluginData = [pluginData(localPlugin.name, PluginData.Source.Local(localPlugin))],
                    mavenPluginXmls = [],
                    fetchedPlugins = [publishedPlugin(publishedPluginYaml)],
                )
            }
        }

    private fun publishedPlugin(pluginYaml: Path): FetchedPlugin {
        val coordinates = MavenCoordinates(
            groupId = "com.example",
            artifactId = "published-check",
            version = TraceableString("1.2.0", DefaultTrace),
            trace = DefaultTrace,
        )
        return FetchedPlugin(
            source = PublishedPluginJar(
                coordinates = coordinates,
                repository = ResolutionRepository(id = "team", url = "https://repo.example.com/maven"),
                pluginYaml = pluginYaml,
            ),
            data = pluginData(coordinates.artifactId, PluginData.Source.Published(coordinates.toString())),
            moduleTemplate = null,
        )
    }

    private fun pluginData(id: String, source: PluginData.Source) =
        PluginData(id = PluginData.Id(id), source = source, declarations = PluginData.Declarations())
}
