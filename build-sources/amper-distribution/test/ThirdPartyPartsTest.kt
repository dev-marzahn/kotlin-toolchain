import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThirdPartyPartsTest {

    @TempDir
    private lateinit var distribution: Path

    private val project = Path("/project")
    private val repository = Path("/home/.m2.cache")

    @Test
    fun `parts without a known license are named, and the project's own jars need none`() {
        val failure = assertFailsWith<IllegalStateException> {
            thirdPartyPartsOf(
                [
                    project / "build/tasks/_core_jarJvm/core-jvm.jar",
                    repository / "io/ktor/ktor-io-jvm/3.4.1/ktor-io-jvm-3.4.1.jar",
                    repository / "com/example/ktor-io-jvm/1.0/ktor-io-jvm-1.0.jar",
                    repository / "org/slf4j/slf4j-new/1.0/slf4j-new-1.0.jar",
                    repository / "com/microsoft/playwright/driver-bundle/1.61.0/driver-bundle-1.61.0.jar",
                ],
                project,
            )
        }

        val named = failure.message.orEmpty().lines().filter { it.endsWith(".jar") }
        assertEquals(
            [
                "$repository/com/example/ktor-io-jvm/1.0/ktor-io-jvm-1.0.jar",
                "$repository/org/slf4j/slf4j-new/1.0/slf4j-new-1.0.jar",
                "$repository/com/microsoft/playwright/driver-bundle/1.61.0/driver-bundle-1.61.0.jar",
            ],
            named,
        )
    }

    @Test
    fun `the list has what each license asks for, and the licenses are next to it`() {
        val parts = thirdPartyPartsOf(
            [
                repository / "org/jsoup/jsoup/1.22.1/jsoup-1.22.1.jar",
                repository / "org/eclipse/sisu/org.eclipse.sisu.inject/1.0.0/org.eclipse.sisu.inject-1.0.0.jar",
            ],
            project,
        )

        stageThirdPartyParts("THIRD-PARTY.txt", parts, distribution)

        assertEquals(
            """
            org.eclipse.sisu:org.eclipse.sisu.inject 1.0.0
                License: EPL-2.0, see licenses/EPL-2.0.txt
                Source: https://repo1.maven.org/maven2/org/eclipse/sisu/org.eclipse.sisu.inject/1.0.0/org.eclipse.sisu.inject-1.0.0-sources.jar

            org.jsoup:jsoup 1.22.1
                License: MIT, see licenses/MIT.txt
                Copyright (c) 2009-2025 Jonathan Hedley <https://jsoup.org/>

            """.trimIndent(),
            (distribution / "licenses/THIRD-PARTY.txt").readText(),
        )
        assertContains((distribution / "licenses/EPL-2.0.txt").readText(), "Eclipse Public License")
        assertTrue((distribution / "licenses/MIT.txt").exists())
        assertFalse((distribution / "licenses/MPL-2.0.txt").exists())
    }

    @Test
    fun `a jar that contains another project is also listed under the license of that project`() {
        val builder = repository / "com/android/tools/build/builder/9.3.1/builder-9.3.1.jar"

        stageThirdPartyParts("THIRD-PARTY.txt", thirdPartyPartsOf([builder], project), distribution)

        val list = (distribution / "licenses/THIRD-PARTY.txt").readText()
        assertContains(list, "BSD-3-Clause, see licenses/BSD-3-Clause.txt")
        assertContains(list, "Copyright (c) 2016, the R8 project authors")
        assertTrue((distribution / "licenses/BSD-3-Clause.txt").exists())
    }

    @Test
    fun `there is a text for every license`() {
        val onePartPerLicense = License.entries.map { ThirdPartyPart("group", it.id, "1.0", [it], []) }

        stageThirdPartyParts("THIRD-PARTY.txt", onePartPerLicense, distribution)
    }

    @Test
    fun `an archive without one of its notices is refused`() {
        stageThirdPartyParts("THIRD-PARTY.txt", [], distribution)

        val failure = assertFailsWith<IllegalStateException> {
            checkNotices(distribution, ["licenses/THIRD-PARTY.txt", "CHANGES.txt"])
        }

        assertEquals(["CHANGES.txt"], failure.message.orEmpty().lines().drop(1))
    }

    @Test
    fun `an archive without a license that its list of parts names is refused`() {
        val jsoup = repository / "org/jsoup/jsoup/1.22.1/jsoup-1.22.1.jar"
        stageThirdPartyParts("THIRD-PARTY.txt", thirdPartyPartsOf([jsoup], project), distribution)
        (distribution / "licenses/MIT.txt").deleteExisting()

        val failure = assertFailsWith<IllegalStateException> {
            checkNotices(distribution, ["licenses/THIRD-PARTY.txt"])
        }

        assertEquals(["licenses/MIT.txt"], failure.message.orEmpty().lines().drop(1))
    }
}
