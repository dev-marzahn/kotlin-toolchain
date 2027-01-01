package org.jetbrains.amper.dependency.resolution.trust

import org.jetbrains.amper.dependency.resolution.Cache
import org.jetbrains.amper.dependency.resolution.DependencyFileImpl
import org.jetbrains.amper.dependency.resolution.MavenRepository
import org.jetbrains.amper.dependency.resolution.Progress
import org.jetbrains.amper.dependency.resolution.SpanBuilderSource
import org.jetbrains.amper.dependency.resolution.UnexpectedHttpResponseCodeException
import org.jetbrains.amper.dependency.resolution.diagnostics.CollectingDiagnosticReporter
import org.jetbrains.amper.dependency.resolution.diagnostics.Message
import java.net.http.HttpResponse.BodyHandlers

internal sealed interface SignatureDownload {
    data class Found(val armoredSignature: String) : SignatureDownload
    data object NotPublished : SignatureDownload
    data class Failed(val causes: List<Message>) : SignatureDownload
}

internal class SignatureDownloader(
    private val file: DependencyFileImpl,
    val repositories: List<MavenRepository>,
    private val progress: Progress,
    private val cache: Cache,
    private val spanBuilderSource: SpanBuilderSource,
) {
    private val signatureFile by lazy {
        file.dependency.getDependencyFile(
            nameWithoutExtension = file.nameWithoutExtension,
            extension = "${file.extension}.$SIGNATURE_EXTENSION",
        )
    }

    suspend fun downloadFrom(repository: MavenRepository): SignatureDownload {
        val failures = CollectingDiagnosticReporter()
        return signatureFile.httpRequest<String, SignatureDownload>(
            repository, progress, cache, spanBuilderSource, failures,
            action = "download",
            bodyHandler = BodyHandlers.ofString(),
        ) { response, url ->
            when (val status = response.statusCode()) {
                200 -> SignatureDownload.Found(response.body())
                404 -> SignatureDownload.NotPublished
                else -> throw UnexpectedHttpResponseCodeException(status, url)
            }
        } ?: SignatureDownload.Failed(failures.getMessages())
    }

    suspend fun repositoryOfFile(): MavenRepository = repositories.singleOrNull()
        ?: repositories.firstOrNull { file.head(it, progress, cache, spanBuilderSource) == true }
        ?: repositories.first()
}
