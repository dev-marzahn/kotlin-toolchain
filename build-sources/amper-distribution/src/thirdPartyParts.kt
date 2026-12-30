import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.name
import kotlin.io.path.writeText

internal enum class License(
    val id: String,
    val asksForCopyrightNotice: Boolean = false,
    val asksForSourceAddress: Boolean = false,
) {
    Apache1("Apache-1.1", asksForCopyrightNotice = true),
    Apache2("Apache-2.0"),
    Bsd2("BSD-2-Clause", asksForCopyrightNotice = true),
    Bsd3("BSD-3-Clause", asksForCopyrightNotice = true),
    CcBy25("CC-BY-2.5", asksForCopyrightNotice = true),
    CcBy40("CC-BY-4.0", asksForCopyrightNotice = true),
    Cddl10("CDDL-1.0", asksForSourceAddress = true),
    Cddl11("CDDL-1.1", asksForSourceAddress = true),
    Epl2("EPL-2.0", asksForSourceAddress = true),
    IndianaExtreme("Indiana-Extreme-1.1.1", asksForCopyrightNotice = true),
    Jdom("JDOM", asksForCopyrightNotice = true),
    JetBrainsProprietary("JetBrains-proprietary"),
    Mit("MIT", asksForCopyrightNotice = true),
    Mpl2("MPL-2.0", asksForSourceAddress = true),
    Netscape("NPL-1.1", asksForCopyrightNotice = true, asksForSourceAddress = true),
    PublicDomain("Public-Domain"),
    ZeroClauseBsd("0BSD");

    val textFile: String = "licenses/$id.txt"
}

internal data class LicensedModules(
    val licenses: List<License>,
    val modules: List<String>,
    val notices: List<String> = [],
) {
    init {
        require(notices.isNotEmpty() || licenses.none { it.asksForCopyrightNotice }) {
            "The copyright notice of $modules is missing"
        }
    }
}

internal data class ThirdPartyPart(
    val group: String,
    val artifact: String,
    val version: String,
    val licenses: List<License>,
    val notices: List<String>,
)

internal fun thirdPartyPartsOf(jars: List<Path>, projectDir: Path): List<ThirdPartyPart> {
    val partsByJar = jars.filterNot { it.startsWith(projectDir / "build") }.associateWith { findPart(it) }
    val unknownJars = partsByJar.filterValues { it == null }.keys
    check(unknownJars.isEmpty()) {
        "These parts of the distribution have no known license. Find it out, look for code of " +
                "other projects in the jar, and add it to knownLicenses.kt or apacheLicensedModules.kt:\n" +
                unknownJars.joinToString("\n")
    }
    return partsByJar.values.filterNotNull().distinct()
        .sortedWith(compareBy({ it.group }, { it.artifact }, { it.version }))
}

private fun findPart(jar: Path): ThirdPartyPart? = knownLicenses.firstNotNullOfOrNull { licensed ->
    licensed.modules.find { jar.belongsTo(it) }?.let { module ->
        ThirdPartyPart(
            group = module.substringBefore(':'),
            artifact = jar.artifactDir.name,
            version = jar.parent.name,
            licenses = licensed.licenses,
            notices = licensed.notices,
        )
    }
}

private fun Path.belongsTo(module: String): Boolean {
    val [group, artifact] = module.split(':')
    return artifactDir.endsWith(Path(group.replace('.', '/'), artifact))
}

private val Path.artifactDir: Path
    get() = parent.parent

internal fun stageThirdPartyParts(listName: String, parts: List<ThirdPartyPart>, targetDir: Path) {
    (targetDir / "licenses").createDirectories()
    (targetDir / "licenses" / listName).writeText(parts.joinToString("\n") { it.describe() })
    val licensesBesidesOurOwn = parts.flatMap { it.licenses }.toSet() - License.Apache2
    licensesBesidesOurOwn.forEach { (targetDir / it.textFile).writeText(it.readText()) }
}

private fun License.readText(): String {
    val resource = checkNotNull(License::class.java.classLoader.getResourceAsStream(textFile)) {
        "The text of the license $id is missing in the resources: $textFile"
    }
    return resource.use { it.readAllBytes().decodeToString() }
}

private fun ThirdPartyPart.describe(): String = buildString {
    appendLine("$group:$artifact $version")
    appendLine("    License: ${licenses.joinToString(" and ") { "${it.id}, see ${it.textFile}" }}")
    notices.forEach { appendLine("    $it") }
    if (licenses.any { it.asksForSourceAddress }) appendLine("    Source: $sourceAddress")
}

private val ThirdPartyPart.sourceAddress: String
    get() = "https://repo1.maven.org/maven2/${group.replace('.', '/')}/$artifact/$version/$artifact-$version-sources.jar"
