package org.jetbrains.amper.dependency.resolution.diagnostics

import org.jetbrains.annotations.Nls

internal fun repositoryList(header: @Nls String, repositoryUrls: List<String>): @Nls String? =
    if (repositoryUrls.isEmpty()) {
        null
    } else {
        repositoryUrls.joinToString(separator = "\n", prefix = "$header\n") { "  - $it" }
    }
