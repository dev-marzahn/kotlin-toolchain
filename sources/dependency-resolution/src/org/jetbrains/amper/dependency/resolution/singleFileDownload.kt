package org.jetbrains.amper.dependency.resolution

import org.jetbrains.amper.dependency.resolution.diagnostics.CollectingDiagnosticReporter
import org.jetbrains.amper.dependency.resolution.diagnostics.DependencyResolutionDiagnostics.HashesMismatch
import org.jetbrains.amper.dependency.resolution.diagnostics.DependencyResolutionDiagnostics.UnableToReachURL
import org.jetbrains.amper.dependency.resolution.diagnostics.DiagnosticReporter
import org.jetbrains.amper.dependency.resolution.diagnostics.Message
import org.jetbrains.amper.dependency.resolution.diagnostics.Severity
import org.jetbrains.amper.dependency.resolution.diagnostics.WithChildMessages
import org.jetbrains.amper.dependency.resolution.diagnostics.detailedMessage
import org.jetbrains.amper.dependency.resolution.trust.TrustDiagnostics
import java.net.http.HttpResponse.BodyHandlers
import java.nio.file.Path

sealed interface SingleFileDownload {
    data class Downloaded(val path: Path) : SingleFileDownload

    sealed interface Failure : SingleFileDownload {
        val reason: String
    }

    data class NotPublished(override val reason: String) : Failure
    data class RepositoryUnavailable(override val reason: String) : Failure
    data class ChecksumNotConfirmed(override val reason: String) : Failure
    data class Refused(override val reason: String) : Failure
}

suspend fun Context.downloadSingleFile(coordinates: MavenCoordinates, extension: String): SingleFileDownload {
    requireNotNull(coordinates.version) { "A version is required to download a file of $coordinates" }
    require(coordinates.packagingType == null) {
        "The file type is '$extension', so $coordinates must not have a packaging type"
    }
    coordinates.invalidCoordinatesMessage()?.let { return SingleFileDownload.NotPublished(it.message) }

    val file = createOrReuseDependency(coordinates).getDependencyFile(extension = extension)
    val diagnostics = CollectingDiagnosticReporter()
    if (file.isDownloadedOrDownload(ResolutionLevel.NETWORK, context = this, diagnostics)) {
        val path = checkNotNull(file.getOrResolvePath()) { "$file is downloaded but has no path" }
        return SingleFileDownload.Downloaded(path)
    }

    val messages = diagnostics.getMessages()
    messages.find(TrustDiagnostics::isRefusal)?.let { return SingleFileDownload.Refused(it.message) }

    val downloadFailure = messages.filterIsInstance<WithChildMessages>().single { it.severity == Severity.ERROR }
    return downloadFailure.childMessages.toReportedFailure() ?: explainUnreportedFailure(file, downloadFailure)
}

private suspend fun Context.explainUnreportedFailure(
    file: DependencyFileImpl,
    downloadFailure: Message,
): SingleFileDownload.Failure {
    val diagnostics = CollectingDiagnosticReporter()
    if (isServed(file, diagnostics)) return SingleFileDownload.ChecksumNotConfirmed(downloadFailure.message)

    return diagnostics.getMessages().toReportedFailure()
        ?: SingleFileDownload.NotPublished("The repository has no file ${file.fileName}")
}

private fun List<Message>.toReportedFailure(): SingleFileDownload.Failure? {
    val errors = filter { it.severity == Severity.ERROR }
    val mismatch = errors.find { it.id == HashesMismatch.id }
    val unreachable = errors.find { it.id == UnableToReachURL.id }
    return when {
        errors.isEmpty() -> null
        mismatch != null -> SingleFileDownload.ChecksumNotConfirmed(mismatch.message)
        unreachable != null -> SingleFileDownload.RepositoryUnavailable(unreachable.message)
        else -> throw AmperDependencyResolutionException(errors.joinToString("\n") { it.detailedMessage })
    }
}

private suspend fun Context.isServed(file: DependencyFileImpl, diagnosticsReporter: DiagnosticReporter): Boolean =
    settings.repositories.filterIsInstance<MavenRepository>().any { repository ->
        file.isServedBy(repository, context = this, diagnosticsReporter)
    }

private suspend fun DependencyFileImpl.isServedBy(
    repository: MavenRepository,
    context: Context,
    diagnosticsReporter: DiagnosticReporter,
): Boolean = httpRequest(
    repository,
    context.settings.progress,
    context.resolutionCache,
    context.debugSpanBuilder,
    diagnosticsReporter,
    action = "find",
    bodyHandler = BodyHandlers.discarding(),
) { response, url ->
    when (val status = response.statusCode()) {
        200 -> true
        404 -> false
        else -> throw UnexpectedHttpResponseCodeException(status, url)
    }
} ?: false
