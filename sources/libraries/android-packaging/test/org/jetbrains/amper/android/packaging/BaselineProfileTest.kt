package org.jetbrains.amper.android.packaging

import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import java.util.zip.InflaterOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.io.encoding.Base64
import kotlin.io.path.createDirectory
import kotlin.io.path.div
import kotlin.io.path.outputStream
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

private const val PROFILE_HEADER_SIZE = 17
private const val METADATA_HEADER_SIZE = 18
private const val COMPRESSED_LENGTH_SIZE = 4

class BaselineProfileTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `an APK with two dex files has the same profile as profgen writes for it, uncompressed`() {
        val rules = (directory / "rules.txt").apply { writeBytes(profgenResource("rules.txt")) }

        val apk = packageApkWith(rules)

        ZipFile(apk.toFile()).use { zip ->
            val profile = zip.getEntry("assets/dexopt/baseline.prof")
            val metadata = zip.getEntry("assets/dexopt/baseline.profm")
            assertEquals([ZipEntry.STORED, ZipEntry.STORED], [profile.method, metadata.method])
            assertEquals(
                inflateBody(binaryProfgenResource("baseline.prof"), PROFILE_HEADER_SIZE),
                inflateBody(zip.getInputStream(profile).readBytes(), PROFILE_HEADER_SIZE),
            )
            assertEquals(
                inflateBody(binaryProfgenResource("baseline.profm"), METADATA_HEADER_SIZE),
                inflateBody(zip.getInputStream(metadata).readBytes(), METADATA_HEADER_SIZE),
            )
        }
    }

    @Test
    fun `rules that can't be read are refused with their file and line`() {
        val rules = directory / "startup.txt"
        rules.writeText(
            """
            Lfirst/Main;
            Lfirst/Main
            HLfirst/Main;
            Lfirst/Main;->start()V
            HLfirst/Main;->start(I)
            HLfirst/Main;->start(Main)V
            HLfirst/Main;->start(**)V
            """.trimIndent()
        )

        val error = assertThrows<AndroidPackagingException> { shrinkWith(BaselineProfileFiles([rules], [])) }

        assertEquals(
            """
            These rules of a baseline profile can't be read:
              - $rules:2: Lfirst/Main
              - $rules:3: HLfirst/Main;
              - $rules:4: Lfirst/Main;->start()V
              - $rules:5: HLfirst/Main;->start(I)
              - $rules:6: HLfirst/Main;->start(Main)V
            A rule names a class, such as 'Lcom/example/Main;', or a method after one or more of the letters H, S and P, such as 'HSPLcom/example/Main;->start()V'.
            """.trimIndent(),
            error.message,
        )
    }

    @Test
    fun `a rule of a library that can't be read is refused with the library's file and the line`() {
        val rulesOfApp = (directory / "startup.txt").apply { writeText("Lfirst/Main;") }
        val library = ExtractedAar("lib-1.0", archive = directory / "lib-1.0.aar", directory = directory / "lib-1.0")
        val rulesOfLibrary = library.directory.createDirectory() / "baseline-prof.txt"
        rulesOfLibrary.writeText("Llibrary/Widget;\nlibrary.Widget")

        val error = assertThrows<AndroidPackagingException> {
            shrinkWith(BaselineProfileFiles([rulesOfApp], listOfNotNull(library.baselineProfile)))
        }

        assertContains(error.message.orEmpty(), "can't be read:\n  - $rulesOfLibrary:2: library.Widget\n")
    }

    private fun shrinkWith(baselineProfiles: BaselineProfileFiles) {
        val target = DexTarget(directory / "android.jar", minSdk = 26, debuggable = false, desugaredLibrary = null)
        shrink(
            ShrinkRequest(
                projectClasses = [],
                otherClasses = [],
                baselineProfiles = baselineProfiles,
                keepRules = [],
                javaResourceRules = JavaResourceRules(excludes = [], merges = [], pickFirsts = []),
                protoResources = directory / "resources.ap_",
                outputs = ShrunkApp(directory / "shrunk", target),
            )
        )
    }

    private fun packageApkWith(rules: Path): Path {
        val empty = archive("empty.zip")
        val contents = AppContents(
            linkedResources = empty,
            dexArchives = [
                archive("app.zip", "classes.dex" to "classes.dex"),
                archive("library.zip", "classes.dex" to "classes2.dex"),
            ],
            staticContent = empty,
            javaResources = empty,
        )
        val classes = packagedDexFiles(contents.dexArchives).flatMap { it.read().classes }.asSequence()
        val expandedRules = directory / "expanded-rules.txt"
        expandedRules.writeText(BaselineProfileRules.read([rules]).withWildcardsExpandedFor(classes).toText())
        val apk = directory / "app.apk"
        packageApk(contents, expandedRules,minSdk = 26, signingKey = null, apk)
        return apk
    }

    private fun archive(name: String, vararg resourcesByEntry: Pair<String, String>): Path {
        val archive = directory / name
        ZipOutputStream(archive.outputStream()).use { zip ->
            resourcesByEntry.forEach { [entryName, resource] ->
                zip.putNextEntry(ZipEntry(entryName))
                zip.write(binaryProfgenResource(resource))
            }
        }
        return archive
    }

    private fun profgenResource(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/profgen/$name")).use { it.readBytes() }

    private fun binaryProfgenResource(name: String): ByteArray = Base64.Mime.decode(profgenResource("$name.base64"))

    private fun inflateBody(file: ByteArray, headerSize: Int): String {
        val body = ByteArrayOutputStream()
        InflaterOutputStream(body).use { it.write(file, headerSize, file.size - headerSize) }
        return (file.copyOf(headerSize - COMPRESSED_LENGTH_SIZE) + body.toByteArray()).toHexString()
    }
}
