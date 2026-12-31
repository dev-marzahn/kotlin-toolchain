package org.jetbrains.amper.frontend.dr.resolver

import org.slf4j.Logger

@Suppress("HttpUrlsUsage")
fun isInsecureRepositoryUrl(url: String): Boolean = url.startsWith("http://")

fun Logger.warnAboutInsecureRepository(url: String) {
    warn("http:// repositories are not secure and should not be used: $url")
}
