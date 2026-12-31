package org.jetbrains.amper.cli.test.dependencies

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.assertStderrContains
import org.jetbrains.amper.cli.test.utils.assertStdoutContains
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.test.AmperCliResult
import org.jetbrains.amper.test.Dirs
import org.jetbrains.amper.test.NeedsExecutables
import org.jetbrains.amper.test.server.Request
import org.jetbrains.amper.test.server.withFileServer
import org.junit.jupiter.api.Tag
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val CHANGED = "was changed after it was signed"
private const val OTHER_KEY = "is signed with another key than this project expects"

@Tag("cli-test-group-dependencies")
class TrustedKeysTest : CliTestBase() {

    private val version = versionNotYetInTestCache()
    private val key = generateSigningKey()

    private val published by lazy { (tempRoot / "published").createDirectories() }
    private val repository by lazy { SignedRepository(published, key) }
    private val cache by lazy { SignedRepository(Dirs.userCacheRoot / ".m2.cache", key) }

    @Test
    fun `a new version signed with the same key builds with an unchanged folder`() = runSlowTest {
        val newVersion = versionNotYetInTestCache()
        publish(version)
        publish(newVersion, greeting = "new greeting")

        val _ = withProject {
            trust(key.publicKeyText())
            run("run").assertStdoutContains("greeting and plugin-support")

            replaceInConfiguration(version, newVersion)
            run("run").assertStdoutContains("new greeting and plugin-support")
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["greeting", "plugin-support", "processor"])
    fun `a changed library of a module, a plugin or a tool is one error`(library: String) = runSlowTest {
        publish(version)
        repository.changeLibrary(library, version)

        val _ = withProject {
            trust(key.publicKeyText())
            runFailing("build").assertRefusedOnce(library, "jar")
        }
    }

    @Test
    fun `a library that was changed in the cache is refused until its folder is deleted`() = runSlowTest {
        publish(version)

        val _ = withProject {
            trust(key.publicKeyText())
            val _ = run("build")

            cache.changeLibrary("greeting", version)
            runFailing("build").assertRefusedOnce("greeting", "jar")

            cache.deleteFolderOfLibrary("greeting", version)
            run("run").assertStdoutContains("greeting and plugin-support")
        }
    }

    @Test
    fun `a changed catalog is refused`() = runSlowTest {
        publish(version)
        repository.changeCatalog(version, catalogOf(version) + "\n[bundles]\n")

        val _ = withProject {
            trust(key.publicKeyText())
            runFailing("build").assertRefusedOnce("company-catalog", "toml")
        }
    }

    @Test
    fun `a catalog that was changed in the cache is refused`() = runSlowTest {
        publish(version)

        val _ = withProject {
            trust(key.publicKeyText())
            val _ = run("show", "modules")

            cache.changeCatalog(version, catalogOf(version) + "\n[bundles]\n")
            runFailing("build").assertRefusedOnce("company-catalog", "toml")
        }
    }

    @Test
    fun `the dependencies of a changed library are not shown`() = runSlowTest {
        publish(version)
        repository.changePom("greeting", version)

        val _ = withProject {
            trust(key.publicKeyText())
            runFailing("show", "dependencies", "--all-modules").assertRefusedOnce("greeting", "pom")
        }
    }

    @Test
    fun `an error in the folder stops the build before a download`() = runSlowTest {
        publish(version)

        val requests = withProject {
            trust("not a key")
            runFailing("build")
                .assertStderrContains("trusted-keys/$SIGNED_GROUP.asc is not a public key: it contains no key.")
        }

        assertEquals([], requests)
    }

    @Test
    fun `an error in the folder doesn't stop a command that resolves nothing`() = runSlowTest {
        val _ = withProject {
            trust("not a key")
            val _ = run("clean")
        }
    }

    @Test
    fun `the next build checks again when a key was added, changed or removed`() = runSlowTest {
        publish(version)

        val _ = withProject {
            val _ = run("build")

            trust(generateSigningKey().publicKeyText())
            runFailing("build").assertStderrContains(OTHER_KEY)

            trust(key.publicKeyText())
            val _ = run("build")

            trust(generateSigningKey().publicKeyText())
            runFailing("build").assertStderrContains(OTHER_KEY)

            keyFile.deleteExisting()
            val _ = run("build")
        }
    }

    @Test
    fun `a project without the folder requests no signature`() = runSlowTest {
        publish(version)

        val requests = withProject { val _ = run("build") }

        assertEquals([], requests.filter { it.path.endsWith(".asc") })
    }

    @Test
    fun `a build with nothing to do sends no request and reads no signature of a library`() = runSlowTest {
        publish(version)
        lateinit var builtProject: SignedProject
        val _ = withProject {
            trust(key.publicKeyText())
            val _ = run("build")
            builtProject = this
        }

        cache.deleteSignature("greeting", version)
        val _ = builtProject.run("build")
    }

    @Test
    @NeedsExecutables
    fun `the native executables build the project and refuse a changed library`() = runSlowTest {
        val changedVersion = versionNotYetInTestCache()
        publish(version)
        publish(changedVersion)
        repository.changeLibrary("greeting", changedVersion)

        val _ = withProject {
            trust(key.publicKeyText())
            runWithoutJvm("run").assertStdoutContains("greeting and plugin-support")

            replaceInConfiguration(version, changedVersion)
            runWithoutJvm("build", expectedExitCode = 1).assertRefusedOnce("greeting", "jar", changedVersion)
        }
    }

    private suspend fun publish(version: String, greeting: String = "greeting") {
        repository.publishCatalog(version, catalogOf(version))
        repository.publishLibrary("greeting", version, text = greeting)
        repository.publishLibrary("plugin-support", version)
        repository.publishLibrary("processor", version)
    }

    private suspend fun withProject(block: suspend SignedProject.() -> Unit): List<Request> {
        val certificate = LocalhostCertificate.create(tempRoot / "certificate")
        val project = SignedProject(testProject("trusted-keys/project"), certificate.trustStore)
        return withFileServer(published, testReporter, tls = certificate.serverContext) { url ->
            project.replaceInConfiguration("CATALOG_VERSION", version)
            project.replaceInConfiguration("REPOSITORY_URL", url)
            project.block()
        }.requests
    }

    private inner class SignedProject(private val root: Path, private val trustStore: Path) {
        val keyFile: Path get() = (root / "trusted-keys").createDirectories() / "$SIGNED_GROUP.asc"

        fun trust(publicKeys: String) = keyFile.writeText(publicKeys)

        fun replaceInConfiguration(old: String, new: String) {
            for (file in ["project.yaml", "app/module.yaml", "core/module.yaml", "plugin/module.yaml"]) {
                (root / file).writeText((root / file).readText().replace(old, new))
            }
        }

        suspend fun run(vararg args: String): AmperCliResult =
            runCli(root, *args, amperJvmArgs = ["-Djavax.net.ssl.trustStore=\"$trustStore\""])

        suspend fun runFailing(vararg args: String): AmperCliResult = runCli(
            root,
            *args,
            expectedExitCode = 1,
            assertEmptyStdErr = false,
            amperJvmArgs = ["-Djavax.net.ssl.trustStore=\"$trustStore\""],
        )

        suspend fun runWithoutJvm(command: String, expectedExitCode: Int = 0): AmperCliResult = runCli(
            root,
            "-Djavax.net.ssl.trustStore=$trustStore",
            command,
            expectedExitCode = expectedExitCode,
            assertEmptyStdErr = expectedExitCode == 0,
            configureEnvironment = { put("KOTLIN_CLI_RUNTIME", "native") },
        )
    }

    private fun AmperCliResult.assertRefusedOnce(name: String, extension: String, version: String = this@TrustedKeysTest.version) {
        assertStderrContains("$name-$version.$extension of $SIGNED_GROUP:$name:$version")
        assertEquals(1, stderr.split(CHANGED).size - 1, "The refused file must be one error, but stderr was:\n$stderr")
    }

    private fun catalogOf(version: String): String =
        (Dirs.amperTestProjectsRoot / "trusted-keys/company-catalog.toml").readText().replace("LIBRARY_VERSION", version)

    @OptIn(ExperimentalUuidApi::class)
    private fun versionNotYetInTestCache(): String = "1.0.0-${Uuid.random()}"
}
