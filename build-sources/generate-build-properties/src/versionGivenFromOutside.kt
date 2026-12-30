private val stableOrPrereleaseVersion = Regex("""\d+\.\d+\.\d+(\+\d+\.[0-9a-f]+)?""")

internal fun versionGivenFromOutside(version: String?): String? {
    if (version.isNullOrEmpty()) return null
    require(stableOrPrereleaseVersion.matches(version)) {
        "KOTLIN_TOOLCHAIN_VERSION must look like 100.0.0 or 100.0.0+5.abc1234, but is '$version'"
    }
    return version
}
