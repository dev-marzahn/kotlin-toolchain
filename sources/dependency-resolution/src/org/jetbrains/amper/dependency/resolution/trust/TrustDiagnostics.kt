package org.jetbrains.amper.dependency.resolution.trust

import org.jetbrains.amper.dependency.resolution.DependencyFileImpl
import org.jetbrains.amper.dependency.resolution.DependencyResolutionBundle
import org.jetbrains.amper.dependency.resolution.Repository
import org.jetbrains.amper.dependency.resolution.diagnostics.Message
import org.jetbrains.amper.dependency.resolution.diagnostics.Severity
import org.jetbrains.amper.dependency.resolution.diagnostics.SimpleDiagnosticDescriptor
import org.jetbrains.amper.dependency.resolution.diagnostics.SimpleMessage
import org.jetbrains.amper.dependency.resolution.diagnostics.WithChildMessages
import org.jetbrains.amper.dependency.resolution.diagnostics.asMessage
import java.nio.file.Path

internal object TrustDiagnostics {
    private val FileRefused = SimpleDiagnosticDescriptor("file.refused", Severity.ERROR)
    private val SignatureNotInCache = SimpleDiagnosticDescriptor("signature.not.in.cache", Severity.ERROR)
    private val UnableToDownloadSignature =
        SimpleDiagnosticDescriptor("unable.to.download.signature", Severity.ERROR)

    fun fileRefused(reason: String): SimpleMessage =
        FileRefused.asMessage(reason, preventCaching = true, canBeSuppressed = false)

    fun withPathOfRefusedFile(failure: SimpleMessage, path: Path): SimpleMessage =
        if (failure.id == FileRefused.id) {
            failure.copy(extra = DependencyResolutionBundle.message("extra.refused.file", path))
        } else {
            failure
        }

    fun signatureNotInCache(file: DependencyFileImpl): SimpleMessage =
        SignatureNotInCache.asMessage(
            file.fileName,
            file.dependency,
            preventCaching = true,
            canBeSuppressed = false,
        )

    fun unableToDownloadSignature(
        file: DependencyFileImpl,
        repository: Repository,
        causes: List<Message>,
    ): SimpleMessage = UnableToDownloadSignature.asMessage(
        file.fileName,
        file.dependency,
        repository,
        childMessages = causes,
        preventCaching = true,
        canBeSuppressed = false,
    )

    fun isRefusal(message: Message): Boolean = message.id == FileRefused.id || message.id == SignatureNotInCache.id

    fun isTrustFailure(message: Message): Boolean = isRefusal(message) || message.id == UnableToDownloadSignature.id
}

fun Message.trustFailures(): List<Message> = when {
    TrustDiagnostics.isTrustFailure(this) -> [this]
    this is WithChildMessages -> childMessages.flatMap { it.trustFailures() }
    else -> []
}
