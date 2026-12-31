private val releaseVersion = Regex("""\d+\.\d+\.\d+""")

internal fun versionGivenFromOutside(version: String?): String? {
    if (version.isNullOrEmpty()) return null
    require(releaseVersion.matches(version)) {
        "KOTLIN_TOOLCHAIN_VERSION must look like 100.0.0, but is '$version'"
    }
    return version
}
