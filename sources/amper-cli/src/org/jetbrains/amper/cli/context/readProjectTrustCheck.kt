package org.jetbrains.amper.cli.context

import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.dependency.resolution.trust.TrustCheck
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.trusted.keys.TrustedKeys
import org.jetbrains.amper.trusted.keys.readTrustedKeys

internal fun AmperProjectContext.readTrustCheck(): TrustCheck? =
    when (val trustedKeys = readTrustedKeys(projectRoot.path)) {
        is TrustedKeys.Usable -> trustedKeys.trustCheck
        is TrustedKeys.Unusable -> userReadableError(trustedKeys.errors.joinToString("\n"))
    }
