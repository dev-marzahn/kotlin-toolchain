package org.jetbrains.amper.trusted.keys

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.amper.crypto.pgp.PgpKeyId
import org.jetbrains.amper.crypto.pgp.PgpPublicKeys
import org.jetbrains.amper.crypto.pgp.PgpSignatureCheck
import org.jetbrains.amper.dependency.resolution.trust.FileToCheck
import org.jetbrains.amper.dependency.resolution.trust.TrustCheck
import org.jetbrains.amper.dependency.resolution.trust.TrustDecision
import org.jetbrains.amper.stdlib.hashing.sha256String

internal class CheckedGroup(val groupId: String, val keyFile: String, val keys: PgpPublicKeys)

internal class SignatureTrustCheck(groups: List<CheckedGroup>) : TrustCheck {

    private val groupsById = groups.associateBy { it.groupId }

    override val keysFingerprint: String = groups
        .map { "${it.groupId} ${it.keys.fingerprints.map(PgpKeyId::toString).sorted().joinToString(" ")}" }
        .sorted()
        .joinToString("\n")
        .sha256String()

    override fun checksGroup(groupId: String): Boolean = groupId in groupsById

    override suspend fun check(file: FileToCheck): TrustDecision {
        val group = groupsById.getValue(file.coordinates.groupId)
        val signature = file.armoredSignature ?: return TrustDecision.Refused(missingSignatureMessage(file, group))

        return when (val result = withContext(Dispatchers.IO) { group.keys.check(file.path, signature) }) {
            PgpSignatureCheck.Valid -> TrustDecision.Trusted
            PgpSignatureCheck.FileChanged -> TrustDecision.Refused(changedFileMessage(file, group))
            PgpSignatureCheck.Unreadable -> TrustDecision.Refused(unreadableSignatureMessage(file, group))
            is PgpSignatureCheck.MadeByOtherKey ->
                TrustDecision.Refused(otherKeyMessage(file, group, result.signingKeys))
        }
    }
}
