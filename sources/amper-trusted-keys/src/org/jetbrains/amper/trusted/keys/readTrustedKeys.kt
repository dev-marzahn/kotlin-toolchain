package org.jetbrains.amper.trusted.keys

import org.jetbrains.amper.crypto.pgp.AsciiArmoredPgpKey
import org.jetbrains.amper.crypto.pgp.PgpKeyParsingException
import org.jetbrains.amper.crypto.pgp.PgpPublicKeys
import org.jetbrains.amper.dependency.resolution.trust.TrustCheck
import java.io.IOException
import java.nio.file.LinkOption
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.notExists
import kotlin.io.path.readText

private const val FOLDER_NAME = "trusted-keys"
private const val KEY_FILE_SUFFIX = ".asc"

sealed interface TrustedKeys {
    data class Usable(val trustCheck: TrustCheck?) : TrustedKeys
    data class Unusable(val errors: List<String>) : TrustedKeys
}

fun readTrustedKeys(projectRoot: Path): TrustedKeys {
    val folder = projectRoot / FOLDER_NAME
    if (folder.notExists(LinkOption.NOFOLLOW_LINKS)) return TrustedKeys.Usable(trustCheck = null)
    if (!folder.isDirectory()) return TrustedKeys.Unusable(["$FOLDER_NAME is not a folder. $FOLDER_RULE"])

    val entries = try {
        folder.listDirectoryEntries()
    } catch (e: IOException) {
        return TrustedKeys.Unusable(["$FOLDER_NAME can't be read: $e"])
    }
    val files = entries.filterNot { it.name.startsWith(".") }.sortedBy { it.name }.map(::readKeyFile)
    val errors = files.filterIsInstance<KeyFile.Unusable>().map { it.error }
    if (errors.isNotEmpty()) return TrustedKeys.Unusable(errors)

    return TrustedKeys.Usable(SignatureTrustCheck(files.filterIsInstance<KeyFile.Usable>().map { it.group }))
}

private const val FOLDER_RULE =
    "For each group whose files are checked, the folder $FOLDER_NAME holds a file <group>$KEY_FILE_SUFFIX " +
            "with the group's public keys as text"

private sealed interface KeyFile {
    data class Usable(val group: CheckedGroup) : KeyFile
    data class Unusable(val error: String) : KeyFile
}

private fun readKeyFile(file: Path): KeyFile {
    val displayName = "$FOLDER_NAME/${file.name}"
    val groupId = file.name.removeSuffix(KEY_FILE_SUFFIX)
    if (groupId == file.name) {
        return KeyFile.Unusable("$displayName is not named <group>$KEY_FILE_SUFFIX. $FOLDER_RULE")
    }
    if (!file.isRegularFile()) return KeyFile.Unusable("$displayName is not a file. $FOLDER_RULE")

    return try {
        KeyFile.Usable(CheckedGroup(groupId, displayName, PgpPublicKeys.parse(AsciiArmoredPgpKey(file.readText()))))
    } catch (e: PgpKeyParsingException) {
        KeyFile.Unusable("$displayName is not a public key: ${e.message}. $FOLDER_RULE")
    } catch (e: IOException) {
        KeyFile.Unusable("$displayName can't be read: $e")
    }
}
