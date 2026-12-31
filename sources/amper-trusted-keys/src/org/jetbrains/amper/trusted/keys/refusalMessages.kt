package org.jetbrains.amper.trusted.keys

import org.jetbrains.amper.crypto.pgp.PgpKeyId
import org.jetbrains.amper.dependency.resolution.MavenLocal
import org.jetbrains.amper.dependency.resolution.MavenRepository
import org.jetbrains.amper.dependency.resolution.trust.FileToCheck

internal fun changedFileMessage(file: FileToCheck, group: CheckedGroup): String = """
    |${file.description} was changed after it was signed.
    |Its signature names a key in ${group.keyFile}, but doesn't match the file. This can be an attack.
    |Don't use the file. Ask the publisher of ${group.groupId} for the right one, or use another version.
""".trimMargin()

internal fun otherKeyMessage(file: FileToCheck, group: CheckedGroup, signingKeys: List<PgpKeyId>): String = """
    |${file.description} is signed with another key than this project expects. This can be an attack.
    |Expected: ${group.keys.fingerprints.joinToString(" or ")} (${group.keyFile})
    |Found: ${signingKeys.joinToString().ifEmpty { "a signature that doesn't name its key" }}
    |Don't use the file until the publisher of ${group.groupId} confirms the new key somewhere other than in this repository. Then add the key to ${group.keyFile}.
""".trimMargin()

internal fun missingSignatureMessage(file: FileToCheck, group: CheckedGroup): String = """
    |${file.description} has no signature.
    |This project expects every file of ${group.groupId} to be signed with a key in ${group.keyFile}.
    |Publish the file with its signature (${file.name}.asc), ask its publisher to do so, or use a version that is signed.
""".trimMargin()

internal fun unreadableSignatureMessage(file: FileToCheck, group: CheckedGroup): String = """
    |${file.description} has a signature that can't be read.
    |This project expects every file of ${group.groupId} to be signed with a key in ${group.keyFile}.
    |Ask the publisher for a valid signature (${file.name}.asc) as text, or use another version.
""".trimMargin()

private val FileToCheck.description: String
    get() = "$name of $coordinates from $origin"

private val FileToCheck.origin: String
    get() = when (val repository = repository) {
        is MavenRepository -> repository.url
        MavenLocal -> "the local Maven repository (${path.parent})"
    }
