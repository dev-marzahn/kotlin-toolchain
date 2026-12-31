package org.jetbrains.amper.dependency.resolution.trust

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import org.jetbrains.amper.dependency.resolution.Context
import org.jetbrains.amper.dependency.resolution.DependencyNode
import org.jetbrains.amper.dependency.resolution.GradleLocalRepository
import org.jetbrains.amper.dependency.resolution.LocalRepository
import org.jetbrains.amper.dependency.resolution.MavenDependencyNode
import org.jetbrains.amper.dependency.resolution.MavenLocal
import org.jetbrains.amper.dependency.resolution.MavenLocalRepository
import org.jetbrains.amper.dependency.resolution.MavenRepository
import org.jetbrains.amper.dependency.resolution.Repository
import org.jetbrains.amper.dependency.resolution.ResolutionLevel
import org.jetbrains.amper.dependency.resolution.ResolutionPlatform
import org.jetbrains.amper.dependency.resolution.ResolutionPlatform.IOS_ARM64
import org.jetbrains.amper.dependency.resolution.ResolutionPlatform.IOS_SIMULATOR_ARM64
import org.jetbrains.amper.dependency.resolution.Resolver
import org.jetbrains.amper.dependency.resolution.RootCacheEntryKey
import org.jetbrains.amper.dependency.resolution.RootDependencyNodeWithContext
import org.jetbrains.amper.dependency.resolution.dependencyPaths
import org.jetbrains.amper.dependency.resolution.diagnostics.Severity
import org.jetbrains.amper.dependency.resolution.diagnostics.detailedMessage
import org.jetbrains.amper.dependency.resolution.distinctBfsSequence
import org.jetbrains.amper.dependency.resolution.getDefaultFileCacheBuilder
import org.jetbrains.amper.dependency.resolution.swiftpm.SwiftPMDependenciesMetadataNode
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.stdlib.hashing.hash
import org.jetbrains.amper.test.dr.toMavenNode
import org.jetbrains.amper.test.runTestRespectingDelays
import org.jetbrains.amper.test.server.withFileServer
import org.junit.jupiter.api.TestReporter
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.OutputStream
import java.nio.file.Path
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.name
import kotlin.io.path.outputStream
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.relativeTo
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class TrustCheckTest(private val testReporter: TestReporter) {

    @TempDir
    lateinit var tempDir: Path

    private val published by lazy { (tempDir / "published").createDirectories().toRealPath() }
    private val mavenLocal by lazy { (tempDir / "mavenLocal").createDirectories() }
    private val check = SignedContentCheck("first keys")

    @Test
    fun `signed files are used, and the next resolution needs no request`() = runTestRespectingDelays {
        publishLibrary()
        val _ = serve { repository -> assertFiles(["lib-1.0.jar", "other-1.0.jar"], resolve(repository, check)) }

        val history = serve { repository ->
            assertFiles(["lib-1.0.jar", "other-1.0.jar"], resolve(repository, check))
        }

        assertEquals([], history)
    }

    @ParameterizedTest
    @ValueSource(strings = ["lib-1.0.jar", "lib-1.0.pom", "lib-1.0.module"])
    fun `a changed file is refused when it is downloaded`(changed: String) = runTestRespectingDelays {
        publishLibraryWithModule()
        change(changed)

        val _ = serve { repository -> assertRefused(changed, resolve(repository, check)) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["lib-1.0.jar", "lib-1.0.pom", "lib-1.0.module"])
    fun `a changed file that is in the cache is refused`(changed: String) = runTestRespectingDelays {
        publishLibraryWithModule()
        change(changed)

        val _ = serve { repository ->
            assertNoErrors(resolve(repository, trustCheck = null))
            val cachedFile = cached(libFolder / changed).toString()
            assertRefused(changed, resolve(repository, check), cachedFile)
            assertRefused(changed, resolve(repository, check, verifyChecksumsLocally = false), cachedFile)
        }
    }

    @Test
    fun `a refused pom beside a good module file is reported once`() = runTestRespectingDelays {
        publishLibraryWithModule()
        change("lib-1.0.pom")

        val _ = serve { repository ->
            val graph = resolve(repository, check)
            assertEquals(1, graph.errors().size)
            assertEquals([], graph.messages(Severity.WARNING))
        }
    }

    @Test
    fun `a library that two resolutions refuse at the same time is an error in both`() = runTestRespectingDelays {
        publishLibrary()
        change("lib-1.0.jar")
        val cachedJar = cached(libFolder / "lib-1.0.jar")
        val firstAsked = CompletableDeferred<Unit>()
        val secondAsked = CompletableDeferred<Unit>()

        val _ = serve { repository ->
            val first = async {
                resolve(repository, check.after("lib-1.0.jar") { path ->
                    firstAsked.complete(Unit)
                    if (path == cachedJar) secondAsked.await()
                })
            }
            firstAsked.await()
            val second = async {
                resolve(repository, check.after("lib-1.0.jar") { path ->
                    secondAsked.complete(Unit)
                    if (path == cachedJar) first.join()
                })
            }
            assertRefused("lib-1.0.jar", first.await())
            assertRefused("lib-1.0.jar", second.await())
        }
    }

    @Test
    fun `a refusal is not hidden by a repository that does not answer`() = runTestRespectingDelays {
        publishLibrary()
        change("lib-1.0.jar")
        lateinit var stopped: MavenRepository
        val _ = serve { stopped = it }

        val _ = serve { repository ->
            assertNoErrors(resolve(repository, trustCheck = null))
            assertRefused("lib-1.0.jar", resolve(stopped, check, otherRepositories = [repository]))
        }
    }

    @Test
    fun `without the network a refusal names the repository of the signature`() = runTestRespectingDelays {
        publishLibrary()
        val _ = serve { repository ->
            assertNoErrors(resolve(repository, check))
            cached(libFolder / "lib-1.0.jar").writeText("changed")

            val graph = resolve(
                MavenRepository("http://localhost/other"),
                check,
                otherRepositories = [repository],
                verifyChecksumsLocally = false,
                level = ResolutionLevel.LOCAL,
            )
            assertRefused("lib-1.0.jar", graph, "is refused from $repository")
        }
    }

    @Test
    fun `a refused pom adds no dependencies`() = runTestRespectingDelays {
        publishLibrary()
        change("lib-1.0.pom")

        val _ = serve { repository -> assertFiles([], resolve(repository, check)) }
    }

    @Test
    fun `a file that was refused is downloaded again once the repository has the right one`() =
        runTestRespectingDelays {
            publishLibrary()
            val signedContent = (libFolder / "lib-1.0.jar").readText()
            change("lib-1.0.jar")

            val _ = serve { repository ->
                assertRefused("lib-1.0.jar", resolve(repository, check))
                publish(libFolder / "lib-1.0.jar", signedContent)
                assertFiles(["lib-1.0.jar", "other-1.0.jar"], resolve(repository, check))
            }
        }

    @Test
    fun `changed sources are refused`() = runTestRespectingDelays {
        publishLibrary()
        publish(libFolder / "lib-1.0-sources.jar", "sources")
        change("lib-1.0-sources.jar")

        val _ = serve { repository ->
            assertRefused("lib-1.0-sources.jar", resolve(repository, check, downloadSources = true))
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `a changed file from the cache of another build tool is refused`(isGradle: Boolean) = runTestRespectingDelays {
        publishLibrary()
        change("lib-1.0.jar")
        val changed = libFolder / "lib-1.0.jar"
        val toolCache = tempDir / "toolCache"
        val copied = if (isGradle) {
            toolCache / "com.example.company/lib/1.0" / changed.readBytes().hash("sha1").toHexString() / changed.name
        } else {
            toolCache / "com/example/company/lib/1.0" / changed.name
        }
        changed.copyTo(copied.createParentDirectories())
        changed.deleteExisting()

        val _ = serve { repository ->
            val externalCache = if (isGradle) GradleLocalRepository(toolCache) else MavenLocalRepository(toolCache)
            assertRefused("lib-1.0.jar", resolve(repository, check, externalCaches = [externalCache]))
        }
    }

    @Test
    fun `a file of the local Maven repository needs its signature beside it`() = runTestRespectingDelays {
        val folder = mavenLocal / "com/example/company/lib/1.0"
        publish(folder / "lib-1.0.pom", pom("lib"))
        publish(folder / "lib-1.0.jar", "classes of lib")
        assertFiles(["lib-1.0.jar"], resolve(MavenLocal, check))

        (folder / "lib-1.0.jar.asc").deleteExisting()

        assertRefused("lib-1.0.jar", resolve(MavenLocal, check), "mavenLocal has no signature")
    }

    @Test
    fun `a changed file of the local Maven repository is refused`() = runTestRespectingDelays {
        val folder = mavenLocal / "com/example/company/lib/1.0"
        publish(folder / "lib-1.0.pom", pom("lib"))
        publish(folder / "lib-1.0.jar", "classes of lib")
        (folder / "lib-1.0.jar").writeText("changed")

        assertRefused("lib-1.0.jar", resolve(MavenLocal, check), "is refused from mavenLocal")
    }

    @Test
    fun `a missing signature is told apart from a repository that does not answer`() = runTestRespectingDelays {
        publishLibrary()
        (libFolder / "lib-1.0.jar.asc").deleteExisting()
        lateinit var stopped: MavenRepository

        val _ = serve { repository ->
            stopped = repository
            assertRefused("lib-1.0.jar", resolve(repository, check), "$repository has no signature")
            assertNoErrors(resolve(repository, trustCheck = null))
        }

        val graph = resolve(stopped, check)
        assertFiles(["other-1.0.jar"], graph)
        assertContains(graph.errors().joinToString("\n"), "signature of file lib-1.0.jar")
        assertContains(graph.errors().joinToString("\n"), "Unable to reach URL")
    }

    @Test
    fun `without the network a file needs a signature in the cache`() = runTestRespectingDelays {
        publishLibrary()
        val _ = serve { repository ->
            assertNoErrors(resolve(repository, trustCheck = null))
            assertFiles([], resolve(repository, check, level = ResolutionLevel.LOCAL))

            assertNoErrors(resolve(repository, check))
            assertFiles(
                ["lib-1.0.jar", "other-1.0.jar"],
                resolve(repository, check, level = ResolutionLevel.LOCAL),
            )
        }
    }

    @Test
    fun `a cached resolution counts only for the same keys`() = runTestRespectingDelays {
        publishLibrary()
        val cachedResolutions = tempDir / "incremental"

        val _ = serve { repository ->
            assertNoErrors(resolve(repository, check, cachedResolutions = cachedResolutions))
            check.asked.clear()
            assertNoErrors(resolve(repository, check, cachedResolutions = cachedResolutions))
            assertEquals([], check.asked.toList())

            val otherKeys = SignedContentCheck("other keys")
            assertRefused("lib-1.0.pom", resolve(repository, otherKeys, cachedResolutions = cachedResolutions))
        }
    }

    @Test
    fun `nothing changes for a group that is not checked`() = runTestRespectingDelays {
        publishLibrary()
        listOf("lib-1.0.jar", "lib-1.0.pom").forEach { (libFolder / "$it.asc").deleteExisting() }
        val otherGroup = SignedContentCheck("first keys", group = "com.example.other")

        val withoutCheck = serve { assertNoErrors(resolve(it, trustCheck = null, cache = tempDir / "cache1")) }
        val withCheck = serve { assertNoErrors(resolve(it, otherGroup, cache = tempDir / "cache2")) }

        assertEquals(withoutCheck.sorted(), withCheck.sorted())
        assertEquals([], otherGroup.asked.toList())
    }

    @Test
    fun `klibs extracted from a changed Kotlin Archive are not used for the signed one`() = runTestRespectingDelays {
        val signedArchive = tempDir / "signed.kar.xz"
        writeKotlinArchive(signedArchive, "signed")
        val archive = libFolder / "lib-1.0.kar.xz"
        publishIosModule(iosVariant("kotlin-api", archive.name, signedArchive.readBytes().hash("sha1").toHexString()))
        writeKotlinArchive(archive, "changed")
        writeChecksum(archive)

        val _ = serve { repository ->
            val changedGraph = resolve(repository, trustCheck = null, platforms = [IOS_ARM64])
            assertEquals("changed", changedGraph.manifestOf("lib-1.0-iosArm64.klib"))

            signedArchive.copyTo(archive, overwrite = true)
            writeChecksum(archive)
            sign(archive)
            cached(archive).deleteExisting()
            cached(archive.resolveSibling("${archive.name}.sha256")).deleteExisting()

            val signedGraph = resolve(repository, check, platforms = [IOS_ARM64])
            assertEquals("signed", signedGraph.manifestOf("lib-1.0-iosArm64.klib"))
        }
    }

    @ParameterizedTest
    @CsvSource(
        "lib/1.0/lib-1.0.jar, lib-commonMain-1.0.klib, sha1",
        "lib/1.0/lib-1.0.jar, lib-commonMain-1.0.klib, sha256",
        "lib/1.0/lib-1.0-sources.jar, lib-commonMain-1.0-sources.jar, sha1",
        "lib-ios/1.0/lib-ios-1.0.jar, lib-iosMain-1.0.klib, sha1",
    )
    fun `source sets extracted from a changed jar are not used for the signed one`(
        changed: String,
        extracted: String,
        hashClaimedAsSha1: String,
    ) =
        runTestRespectingDelays {
            publishMultiplatformLibrary()
            val signedJar = published / "com/example/company" / changed
            val cachedJar = cached(signedJar).createParentDirectories()
            val cachedSha1 = cachedJar.resolveSibling("${cachedJar.name}.sha1")
            cachedSha1.writeText(signedJar.readBytes().hash(hashClaimedAsSha1).toHexString())
            cachedJar.outputStream().use { output ->
                writeZip(output, signedJar.zipEntries().mapValues { [name, content] ->
                    if (name.endsWith("/manifest")) "changed" else content
                })
            }

            val _ = serve { repository ->
                val changedGraph = resolve(
                    repository,
                    trustCheck = null,
                    verifyChecksumsLocally = false,
                    downloadSources = true,
                    platforms = iosPlatforms,
                )
                assertEquals("changed", changedGraph.manifestOf(extracted))

                cachedJar.deleteExisting()
                cachedSha1.deleteExisting()

                val signedGraph = resolve(repository, check, downloadSources = true, platforms = iosPlatforms)
                assertEquals("signed", signedGraph.manifestOf(extracted))
            }
        }

    @Test
    fun `without the network a refused Kotlin Archive is an error`() = runTestRespectingDelays {
        val archive = libFolder / "lib-1.0.kar.xz"
        writeKotlinArchive(archive, "signed")
        writeChecksum(archive)
        sign(archive)
        publishIosModule(iosVariant("kotlin-api", archive.name))

        val _ = serve { repository ->
            assertNoErrors(resolve(repository, check, platforms = [IOS_ARM64]))
            writeKotlinArchive(cached(archive), "changed")

            val graph = resolve(repository, check, level = ResolutionLevel.LOCAL, platforms = [IOS_ARM64])
            assertRefused(archive.name, graph)
        }
    }

    @Test
    fun `without the network a refused metadata jar is an error`() = runTestRespectingDelays {
        publishMultiplatformLibrary()

        val _ = serve { repository ->
            assertNoErrors(resolve(repository, check, platforms = iosPlatforms))
            cached(libFolder / "lib-1.0.jar").writeText("changed")

            val graph = resolve(
                repository,
                check,
                verifyChecksumsLocally = false,
                level = ResolutionLevel.LOCAL,
                platforms = iosPlatforms,
            )
            assertRefused("lib-1.0.jar", graph)
        }
    }

    @Test
    fun `changed SwiftPM metadata is refused`() = runTestRespectingDelays {
        publish(libFolder / "lib-1.0.klib", "klib")
        publish(libFolder / "swiftpm.json", "{}")
        publishIosModule(
            iosVariant("kotlin-api", "lib-1.0.klib"),
            iosVariant("swiftPMDependenciesMetadata", "swiftpm.json"),
        )
        change("swiftpm.json")

        val _ = serve { repository ->
            val graph = resolve(repository, check, platforms = [IOS_ARM64])
            assertRefused("swiftpm.json", graph)
            assertEquals([], graph.distinctBfsSequence().filterIsInstance<SwiftPMDependenciesMetadataNode>().toList())
        }
    }

    private fun publishIosModule(vararg variants: String) {
        publish(libFolder / "lib-1.0.pom", "do_not_remove: published-with-gradle-metadata")
        publish(libFolder / "lib-1.0.module", module(*variants))
    }

    private fun publishMultiplatformLibrary() {
        val metadataJar = libFolder / "lib-1.0.jar"
        val sourcesJar = libFolder / "lib-1.0-sources.jar"
        publishZip(
            metadataJar,
            mapOf(
                "META-INF/kotlin-project-structure-metadata.json" to projectStructure,
                "commonMain/" to "",
                "commonMain/manifest" to "signed",
            ),
        )
        publishZip(sourcesJar, mapOf("commonMain/" to "", "commonMain/manifest" to "signed"))
        publishIosModule(
            jarVariant("kotlin-metadata", "library", platformType = "common", metadataJar),
            jarVariant("kotlin-runtime", "documentation", platformType = "common", sourcesJar),
            iosVariantOfOtherModule("iosArm64ApiElements", "ios_arm64"),
            iosVariantOfOtherModule("iosSimulatorArm64ApiElements", "ios_simulator_arm64"),
        )

        val iosJar = published / "com/example/company/lib-ios/1.0/lib-ios-1.0.jar"
        publishZip(iosJar, mapOf("iosMain/" to "", "iosMain/manifest" to "signed"))
        publish(iosJar.resolveSibling("lib-ios-1.0.pom"), "do_not_remove: published-with-gradle-metadata")
        publish(
            iosJar.resolveSibling("lib-ios-1.0.module"),
            module(jarVariant("kotlin-metadata", "library", platformType = "native", iosJar), name = "lib-ios"),
        )
    }

    private fun publishZip(file: Path, entries: Map<String, String>) {
        file.createParentDirectories().outputStream().use { writeZip(it, entries) }
        writeChecksum(file)
        sign(file)
    }

    private fun cached(file: Path): Path = tempDir / "cache/.m2.cache" / file.relativeTo(published)

    private val libFolder get() = published / "com/example/company/lib/1.0"

    private fun publishLibrary() {
        publish(libFolder / "lib-1.0.pom", pom("lib", dependency = "other"))
        publish(libFolder / "lib-1.0.jar", "classes of lib")
        val otherFolder = published / "com/example/company/other/1.0"
        publish(otherFolder / "other-1.0.pom", pom("other"))
        publish(otherFolder / "other-1.0.jar", "classes of other")
    }

    private fun publishLibraryWithModule() {
        publishLibrary()
        publish(
            libFolder / "lib-1.0.pom",
            "<!-- do_not_remove: published-with-gradle-metadata -->\n" + pom("lib", dependency = "other"),
        )
        publish(libFolder / "lib-1.0.module", module(jvmVariant))
    }

    private fun publish(file: Path, content: String) {
        file.createParentDirectories().writeText(content)
        writeChecksum(file)
        sign(file)
    }

    private fun change(name: String) {
        val file = libFolder / name
        file.writeText(file.readText() + "\n")
        writeChecksum(file)
    }

    private fun writeChecksum(file: Path) {
        file.resolveSibling("${file.name}.sha256").writeText(file.readBytes().hash("sha256").toHexString())
    }

    private fun sign(file: Path) {
        file.resolveSibling("${file.name}.asc").writeText(signatureOf(file, "first keys"))
    }

    private suspend fun serve(block: suspend (MavenRepository) -> Unit): List<String> =
        withFileServer(published, testReporter) { url -> block(MavenRepository(url)) }
            .requests
            .filter { it.method == "GET" }
            .map { it.path }

    private suspend fun resolve(
        repository: Repository,
        trustCheck: TrustCheck?,
        cache: Path = tempDir / "cache",
        verifyChecksumsLocally: Boolean = true,
        externalCaches: List<LocalRepository> = [],
        cachedResolutions: Path? = null,
        downloadSources: Boolean = false,
        level: ResolutionLevel = ResolutionLevel.NETWORK,
        platforms: Set<ResolutionPlatform> = [ResolutionPlatform.JVM],
        otherRepositories: List<Repository> = [],
    ): DependencyNode {
        val context = Context {
            this.platforms = platforms
            this.repositories = [repository] + otherRepositories
            this.cache = {
                getDefaultFileCacheBuilder(cache)()
                readOnlyExternalRepositories = externalCaches
                mavenLocalRepository = MavenLocalRepository(mavenLocal)
            }
            this.incrementalCache = cachedResolutions?.let { IncrementalCache(stateRoot = it, codeVersion = "1") }
            this.verifyChecksumsLocally = verifyChecksumsLocally
            this.trustCheck = trustCheck
        }
        val root = RootDependencyNodeWithContext(
            rootCacheEntryKey = RootCacheEntryKey.FromChildren,
            children = [LIBRARY.toMavenNode(context)],
            templateContext = context,
        )
        return Resolver().resolveDependencies(root, level, downloadSources).root
    }

    private fun assertRefused(name: String, graph: DependencyNode, reason: String = "is refused") {
        val errors = graph.errors()
        assertContains(errors.joinToString("\n"), "$name: ")
        assertContains(errors.joinToString("\n"), reason)
        assertEquals([], graph.allPaths().filter { it.name == name })
    }

    private fun assertNoErrors(graph: DependencyNode) = assertEquals([], graph.errors())

    private fun assertFiles(expected: List<String>, graph: DependencyNode) =
        assertEquals(expected, graph.dependencyPaths().map { it.name }.sorted())

    private fun DependencyNode.errors(): List<String> = messages(Severity.ERROR)

    private fun DependencyNode.messages(severity: Severity): List<String> = distinctBfsSequence()
        .flatMap { it.messages }
        .filter { it.severity == severity }
        .map { it.detailedMessage }
        .toList()

    private fun DependencyNode.allPaths(): List<Path> = distinctBfsSequence()
        .filterIsInstance<MavenDependencyNode>()
        .flatMap { node -> node.dependency.files(withSources = true).map { it.resolvedPath } + node.dependency.pomPath }
        .filterNotNull()
        .toList()

    private fun DependencyNode.manifestOf(extractedFile: String): String {
        assertNoErrors(this)
        val paths = allPaths().associateBy { it.name }
        assertContains(paths.keys, extractedFile)
        return paths.getValue(extractedFile).zipEntries().getValue("manifest")
    }

    private fun TrustCheck.after(fileName: String, action: suspend (Path) -> Unit): TrustCheck {
        val delegate = this
        return object : TrustCheck by delegate {
            override suspend fun check(file: FileToCheck): TrustDecision {
                if (file.name == fileName) action(file.path)
                return delegate.check(file)
            }
        }
    }

    private class SignedContentCheck(
        override val keysFingerprint: String,
        private val group: String = "com.example.company",
    ) : TrustCheck {
        val asked = ConcurrentLinkedQueue<String>()

        override fun checksGroup(groupId: String) = groupId == group

        override suspend fun check(file: FileToCheck): TrustDecision {
            asked += file.name
            return when (file.armoredSignature) {
                null -> TrustDecision.Refused("${file.name}: ${file.repository} has no signature")
                signatureOf(file.path, keysFingerprint) -> TrustDecision.Trusted
                else -> TrustDecision.Refused("${file.name}: is refused from ${file.repository}")
            }
        }
    }

    companion object {
        private const val LIBRARY = "com.example.company:lib:1.0"
        private val iosPlatforms: Set<ResolutionPlatform> = [IOS_ARM64, IOS_SIMULATOR_ARM64]

        private fun signatureOf(file: Path, keys: String) =
            "$keys signed ${file.readBytes().hash("sha256").toHexString()}"

        private fun pom(name: String, dependency: String? = null) = """
            <project>
              <modelVersion>4.0.0</modelVersion>
              <groupId>com.example.company</groupId>
              <artifactId>$name</artifactId>
              <version>1.0</version>
              ${dependency?.let(::pomDependencies).orEmpty()}
            </project>
        """.trimIndent()

        private fun pomDependencies(name: String) =
            "<dependencies><dependency><groupId>com.example.company</groupId><artifactId>$name</artifactId>" +
                    "<version>1.0</version><scope>compile</scope></dependency></dependencies>"

        private fun module(vararg variants: String, name: String = "lib") = """
            {
              "formatVersion": "1.1",
              "component": { "group": "com.example.company", "module": "$name", "version": "1.0" },
              "variants": [ ${variants.joinToString()} ]
            }
        """.trimIndent()

        private val jvmVariant = """
            {
              "name": "apiElements",
              "attributes": { "org.gradle.category": "library", "org.gradle.usage": "java-api" },
              "files": [ { "name": "lib-1.0.jar", "url": "lib-1.0.jar" } ]
            }
        """.trimIndent()

        private fun iosVariant(usage: String, fileName: String, sha1: String? = null) = """
            {
              "name": "$usage",
              "attributes": {
                "org.gradle.category": "library",
                "org.gradle.jvm.environment": "non-jvm",
                "org.gradle.usage": "$usage",
                "org.jetbrains.kotlin.kar.compression.method": "xz",
                "org.jetbrains.kotlin.native.target": "ios_arm64",
                "org.jetbrains.kotlin.platform.type": "native"
              },
              "files": [ { "name": "$fileName", "url": "$fileName" ${sha1?.let { ", \"sha1\": \"$it\"" }.orEmpty()} } ]
            }
        """.trimIndent()

        private fun jarVariant(usage: String, category: String, platformType: String, jar: Path) = """
            {
              "name": "$platformType-$category",
              "attributes": {
                "org.gradle.category": "$category",
                "org.gradle.docstype": "sources",
                "org.gradle.jvm.environment": "non-jvm",
                "org.gradle.usage": "$usage",
                "org.jetbrains.kotlin.platform.type": "$platformType"
              },
              "files": [ { "name": "${jar.name}", "url": "${jar.name}" } ]
            }
        """.trimIndent()

        private fun iosVariantOfOtherModule(name: String, target: String) = """
            {
              "name": "$name-published",
              "attributes": {
                "org.gradle.category": "library",
                "org.gradle.jvm.environment": "non-jvm",
                "org.gradle.usage": "kotlin-api",
                "org.jetbrains.kotlin.native.target": "$target",
                "org.jetbrains.kotlin.platform.type": "native"
              },
              "available-at": {
                "url": "../../lib-ios/1.0/lib-ios-1.0.module",
                "group": "com.example.company",
                "module": "lib-ios",
                "version": "1.0"
              }
            }
        """.trimIndent()

        private val projectStructure = """
            {
              "projectStructure": {
                "formatVersion": "0.3.3",
                "isPublishedAsRoot": "true",
                "variants": [
                  { "name": "iosArm64ApiElements", "sourceSet": [ "iosMain", "commonMain" ] },
                  { "name": "iosSimulatorArm64ApiElements", "sourceSet": [ "iosMain", "commonMain" ] }
                ],
                "sourceSets": [
                  { "name": "commonMain", "dependsOn": [], "moduleDependency": [], "binaryLayout": "klib" },
                  { "name": "iosMain", "dependsOn": [ "commonMain" ], "moduleDependency": [], "binaryLayout": "klib" }
                ]
              }
            }
        """.trimIndent()

        private fun writeKotlinArchive(target: Path, manifest: String) {
            target.createParentDirectories()
            XZOutputStream(target.outputStream(), LZMA2Options()).use { output ->
                writeZip(output, mapOf("platform/iosArm64/manifest" to manifest))
            }
        }

        private fun writeZip(output: OutputStream, entries: Map<String, String>) {
            val zip = ZipOutputStream(output)
            entries.forEach { [name, content] ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
            zip.finish()
        }

        private fun Path.zipEntries(): Map<String, String> = ZipFile(toFile()).use { zip ->
            zip.entries().asSequence().associate { entry ->
                entry.name to zip.getInputStream(entry).use { it.readBytes().decodeToString() }
            }
        }
    }
}
