import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.readText

private const val listOfParts = "licenses/THIRD-PARTY.txt"
private const val listOfCompilerParts = "licenses/THIRD-PARTY-COMPILERS.txt"

internal val noticesOfEveryArchive = [
    "CHANGES.txt",
    "NOTICE.txt",
    "licenses/Apache-2.0.txt",
    "licenses/GPL-2.0.txt",
    listOfParts,
    "third-party-sources",
]

internal val noticesOfNativeArchives = noticesOfEveryArchive + listOf(
    "licenses/GraalVM-GFTC.txt",
    listOfCompilerParts,
    "licenses/graalvm/legal/java.base",
    "licenses/graalvm/legal/jdk.compiler",
    "licenses/graalvm/license-information-user-manual.zip",
    "licenses/kotlin/NOTICE.txt",
    "licenses/kotlin/third_party",
)

internal fun checkNotices(distributionDir: Path, requiredNotices: List<String>) {
    val licensesOfParts = [listOfParts, listOfCompilerParts]
        .map { distributionDir / it }
        .filter { it.exists() }
        .flatMap { licensesNamedIn(it) }
    val missing = (requiredNotices + licensesOfParts).distinct().filterNot { (distributionDir / it).exists() }
    check(missing.isEmpty()) {
        "The archive must not be handed out without these files, which are missing in $distributionDir:\n" +
                missing.joinToString("\n")
    }
}

private val licenseReference = Regex("""see (licenses/\S+\.txt)""")

private fun licensesNamedIn(listOfParts: Path): List<String> =
    licenseReference.findAll(listOfParts.readText()).map { it.groupValues[1] }.toList()
