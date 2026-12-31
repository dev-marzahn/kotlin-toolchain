package org.jetbrains.amper.published.files

import io.opentelemetry.api.GlobalOpenTelemetry
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.dependency.resolution.Context
import org.jetbrains.amper.dependency.resolution.MavenCoordinates
import org.jetbrains.amper.dependency.resolution.Repository
import org.jetbrains.amper.dependency.resolution.SingleFileDownload
import org.jetbrains.amper.dependency.resolution.downloadSingleFile
import org.jetbrains.amper.dependency.resolution.getDefaultFileCacheBuilder
import org.jetbrains.amper.dependency.resolution.trust.MustSetTrustCheck
import org.jetbrains.amper.dependency.resolution.trust.TrustCheck
import org.jetbrains.amper.published.files.PublishedFileResult.ChecksumNotConfirmed
import org.jetbrains.amper.published.files.PublishedFileResult.Fetched
import org.jetbrains.amper.published.files.PublishedFileResult.NotInRepository
import org.jetbrains.amper.published.files.PublishedFileResult.Refused
import org.jetbrains.amper.published.files.PublishedFileResult.RepositoryUnavailable

@OptIn(MustSetTrustCheck::class)
suspend fun fetchPublishedFile(
    coordinates: MavenCoordinates,
    extension: String,
    repository: Repository,
    userCacheRoot: AmperUserCacheRoot,
    trustCheck: TrustCheck?,
): PublishedFileResult {
    val context = Context {
        cache = getDefaultFileCacheBuilder(userCacheRoot.path)
        repositories = [repository]
        openTelemetry = GlobalOpenTelemetry.get()
        this.trustCheck = trustCheck
    }
    return when (val download = context.downloadSingleFile(coordinates, extension)) {
        is SingleFileDownload.Downloaded -> Fetched(download.path)
        is SingleFileDownload.NotPublished -> NotInRepository(coordinates, repository, download.reason)
        is SingleFileDownload.RepositoryUnavailable -> RepositoryUnavailable(coordinates, repository, download.reason)
        is SingleFileDownload.ChecksumNotConfirmed -> ChecksumNotConfirmed(coordinates, repository, download.reason)
        is SingleFileDownload.Refused -> Refused(coordinates, repository, download.reason)
    }
}
