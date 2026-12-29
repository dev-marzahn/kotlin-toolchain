package org.koin.compiler.plugin.ir

import java.security.MessageDigest

private const val maxReadableLength = 48
private const val hashLength = 16

internal object HintFileNaming {

    fun fileName(tag: String, vararg identityParts: String?, extension: String = ".kt"): String {
        val identity = withoutFragmentName(identityParts.toList()).filterNot { it.isNullOrEmpty() }.joinToString("_")
        val readable = identity.take(maxReadableLength).map { if (it.isLetterOrDigit()) it else '_' }.joinToString("")
        return "$tag${readable}_${hashOf(identity)}$extension"
    }

    private fun withoutFragmentName(identityParts: List<String?>): List<String?> =
        if (identityParts.size == 3) [identityParts.first(), identityParts.last()] else identityParts

    private fun hashOf(identity: String): String =
        MessageDigest.getInstance("SHA-256").digest(identity.toByteArray()).toHexString().take(hashLength)
}
