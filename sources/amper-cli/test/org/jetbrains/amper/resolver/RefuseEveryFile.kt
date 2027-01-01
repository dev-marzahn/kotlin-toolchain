package org.jetbrains.amper.resolver

import org.jetbrains.amper.dependency.resolution.trust.FileToCheck
import org.jetbrains.amper.dependency.resolution.trust.TrustCheck
import org.jetbrains.amper.dependency.resolution.trust.TrustDecision

internal object RefuseEveryFile : TrustCheck {
    override val keysFingerprint = "refuse every file"
    override fun checksGroup(groupId: String) = true
    override suspend fun check(file: FileToCheck) = TrustDecision.Refused("${file.name} is refused")
}
