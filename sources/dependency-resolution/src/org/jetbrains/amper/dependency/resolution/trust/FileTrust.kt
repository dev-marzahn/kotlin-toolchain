package org.jetbrains.amper.dependency.resolution.trust

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.amper.dependency.resolution.DependencyFileImpl
import org.jetbrains.amper.dependency.resolution.HashAlgorithm
import org.jetbrains.amper.dependency.resolution.MavenLocal
import org.jetbrains.amper.dependency.resolution.Repository
import org.jetbrains.amper.dependency.resolution.computeHash
import org.jetbrains.amper.dependency.resolution.diagnostics.DiagnosticReporter
import org.jetbrains.amper.dependency.resolution.diagnostics.SimpleMessage
import org.jetbrains.amper.dependency.resolution.files.KotlinArchiveExtraction
import org.jetbrains.amper.dependency.resolution.group
import java.nio.file.Path
import kotlin.io.path.exists

internal sealed interface TrustVerdict {
    class Trusted(val signatureToStore: RepositorySignature?) : TrustVerdict
    class NotTrusted(val failure: SimpleMessage) : TrustVerdict
}

internal class FileTrust(private val file: DependencyFileImpl) {

    private val check: TrustCheck? = file.dependency.settings.trustCheck
        ?.takeIf { it.checksGroup(file.dependency.group) && !file.isPublishedWithoutSignature() }

    @Volatile
    private var trustedPath: Path? = null

    private val checkedFolderNamesMutex = Mutex()
    private val checkedFolderNames = mutableMapOf<Path, String>()

    val isChecked: Boolean get() = check != null

    fun isTrusted(path: Path): Boolean = check == null || path == trustedPath

    fun onExtractedFromTrustedFile(path: Path) {
        trustedPath = path
    }

    suspend fun markTrusted(path: Path, verdict: TrustVerdict.Trusted) {
        verdict.signatureToStore?.storeBeside(path)
        trustedPath = path
    }

    fun existingMavenLocalPath(): Path? = file.mavenLocalPath?.takeIf { isChecked && it.exists() }

    suspend fun isMissingOrTrusted(path: Path, diagnosticsReporter: DiagnosticReporter?): Boolean =
        isTrusted(path) || !path.exists() || isTrustedOffline(path, diagnosticsReporter)

    suspend fun isTrustedOffline(path: Path, diagnosticsReporter: DiagnosticReporter?): Boolean {
        if (check == null || isTrusted(path)) return true
        return applyVerdict(path, check.askWithStoredSignature(path), diagnosticsReporter)
    }

    suspend fun isTrustedOnline(
        path: Path,
        signatures: SignatureDownloader,
        diagnosticsReporter: DiagnosticReporter,
    ): Boolean {
        if (check == null || isTrusted(path)) return true
        val offlineVerdict = check.askWithStoredSignature(path)
        val needsPublishedSignature = offlineVerdict is TrustVerdict.NotTrusted
                && !isFromMavenLocal(path)
                && signatures.repositories.isNotEmpty()
        val verdict = if (needsPublishedSignature) check.askWithPublishedSignature(path, signatures) else offlineVerdict
        return applyVerdict(path, verdict, diagnosticsReporter)
    }

    suspend fun askBeforeStoring(
        download: Path,
        signatures: SignatureDownloader,
        diagnosticsReporter: DiagnosticReporter,
    ): TrustVerdict.Trusted? {
        if (check == null) return TrustVerdict.Trusted(signatureToStore = null)
        return when (val verdict = check.askWithPublishedSignature(download, signatures)) {
            is TrustVerdict.Trusted -> verdict
            is TrustVerdict.NotTrusted -> {
                diagnosticsReporter.addMessage(verdict.failure)
                null
            }
        }
    }

    suspend fun extractionFolderName(source: Path, claimedHash: suspend () -> String): String =
        if (isChecked) checkedFolderName(source) else claimedHash()

    suspend fun decompressKotlinArchive(karXz: Path): Path {
        val directory = if (isChecked) karXz.resolveSibling(checkedFolderName(karXz)) else karXz.parent
        return KotlinArchiveExtraction.decompressedArchive(karXz, directory)
    }

    private suspend fun checkedFolderName(source: Path): String = checkedFolderNamesMutex.withLock {
        checkedFolderNames.getOrPut(source) { "sha256-${computeHash(source, HashAlgorithm("sha256")).hash}" }
    }

    private suspend fun applyVerdict(
        path: Path,
        verdict: TrustVerdict,
        diagnosticsReporter: DiagnosticReporter?,
    ): Boolean = when (verdict) {
        is TrustVerdict.Trusted -> {
            markTrusted(path, verdict)
            true
        }
        is TrustVerdict.NotTrusted -> {
            diagnosticsReporter?.addMessage(TrustDiagnostics.withPathOfRefusedFile(verdict.failure, path))
            false
        }
    }

    private suspend fun TrustCheck.askWithStoredSignature(path: Path): TrustVerdict {
        if (isFromMavenLocal(path)) return ask(path, MavenLocal, readArmoredSignatureBeside(path))

        val signature = RepositorySignature.readBeside(path)
            ?: return TrustVerdict.NotTrusted(TrustDiagnostics.signatureNotInCache(file))
        return ask(path, signature.repository, signature.armored)
    }

    private suspend fun TrustCheck.askWithPublishedSignature(
        path: Path,
        signatures: SignatureDownloader,
    ): TrustVerdict {
        if (signatures.repositories.isEmpty()) {
            return TrustVerdict.NotTrusted(TrustDiagnostics.signatureNotInCache(file))
        }
        val failures = mutableListOf<TrustVerdict.NotTrusted>()
        for (repository in signatures.repositories) {
            when (val download = signatures.downloadFrom(repository)) {
                is SignatureDownload.Found ->
                    when (val verdict = ask(path, repository, download.armoredSignature)) {
                        is TrustVerdict.Trusted ->
                            return TrustVerdict.Trusted(RepositorySignature(download.armoredSignature, repository))
                        is TrustVerdict.NotTrusted -> failures += verdict
                    }
                is SignatureDownload.Failed -> failures += TrustVerdict.NotTrusted(
                    TrustDiagnostics.unableToDownloadSignature(file, repository, download.causes)
                )
                SignatureDownload.NotPublished -> {}
            }
        }
        return failures.firstOrNull { TrustDiagnostics.isRefusal(it.failure) }
            ?: failures.firstOrNull()
            ?: ask(path, signatures.repositoryOfFile(), armoredSignature = null)
    }

    private suspend fun TrustCheck.ask(path: Path, repository: Repository, armoredSignature: String?): TrustVerdict {
        val fileToCheck = FileToCheck(file.dependency.coordinates, file.fileName, repository, path, armoredSignature)
        return when (val decision = check(fileToCheck)) {
            TrustDecision.Trusted -> TrustVerdict.Trusted(signatureToStore = null)
            is TrustDecision.Refused -> TrustVerdict.NotTrusted(TrustDiagnostics.fileRefused(decision.message))
        }
    }

    private fun isFromMavenLocal(path: Path) = path == file.mavenLocalPath
}

internal suspend fun DependencyFileImpl.onFileExtracted(target: Path) {
    onFileDownloaded(target)
    trust.onExtractedFromTrustedFile(target)
}

private fun DependencyFileImpl.isPublishedWithoutSignature() =
    isChecksum() || fileName == "maven-metadata.xml"
