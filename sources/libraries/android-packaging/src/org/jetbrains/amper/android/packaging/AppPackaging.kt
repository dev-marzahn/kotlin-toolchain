package org.jetbrains.amper.android.packaging

import com.android.apksig.util.RunnablesExecutor
import com.android.builder.internal.packaging.AabFlinger
import com.android.bundle.Config
import com.android.signflinger.SignedApk
import com.android.signflinger.SignedApkOptions
import com.android.tools.build.bundletool.commands.BuildBundleCommand
import com.android.zipflinger.Archive
import com.android.zipflinger.Source
import com.android.zipflinger.ZipArchive
import com.android.zipflinger.ZipSource
import com.google.common.collect.ImmutableList
import java.nio.file.Path
import java.util.zip.Deflater
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.moveTo

private const val FIRST_SDK_VERIFYING_V2_SIGNATURES = 24

class AppContents(
    val linkedResources: Path,
    val dexArchives: List<Path>,
    val staticContent: Path,
    val javaResources: Path,
)

fun packageApk(contents: AppContents, minSdk: Int, signingKey: SigningKey?, output: Path) {
    output.createParentDirectories()
    output.deleteIfExists()
    openApk(output, minSdk, signingKey).use { apk ->
        apk.addEntriesOf(contents.linkedResources) { it }
        apk.addDexFiles(contents.dexArchives, directory = "")
        apk.addEntriesOf(contents.staticContent) { it }
        apk.addEntriesOf(contents.javaResources) { it }
    }
}

private fun openApk(output: Path, minSdk: Int, signingKey: SigningKey?): Archive {
    if (signingKey == null) return ZipArchive(output)
    val options = SignedApkOptions.Builder()
        .setName(signingKey.name)
        .setPrivateKey(signingKey.privateKey)
        .setCertificates(listOf(signingKey.certificate))
        .setMinSdkVersion(minSdk)
        .setV1Enabled(minSdk < FIRST_SDK_VERIFYING_V2_SIGNATURES)
        .setV2Enabled(true)
        .setExecutor(RunnablesExecutor.MULTI_THREADED)
        .build()
    return SignedApk(output.toFile(), options)
}

class AppBundleRequest(
    val contents: AppContents,
    val mapping: Path,
    val minSdk: Int,
    val storesNativeLibrariesUncompressed: Boolean,
    val signingKey: SigningKey?,
)

fun packageBundle(request: AppBundleRequest, output: Path) {
    val baseModule = output.resolveSibling("base.zip")
    val unsignedBundle = output.resolveSibling("unsigned.aab")
    output.createParentDirectories()
    writeBaseModule(request.contents, baseModule)
    buildBundle(baseModule, request, unsignedBundle)
    baseModule.deleteIfExists()
    if (request.signingKey == null) {
        unsignedBundle.moveTo(output, overwrite = true)
    } else {
        signBundle(unsignedBundle, request.signingKey, request.minSdk, output)
        unsignedBundle.deleteIfExists()
    }
}

private fun writeBaseModule(contents: AppContents, output: Path) {
    output.deleteIfExists()
    ZipArchive(output).use { module ->
        module.addEntriesOf(contents.linkedResources) { if (it == "AndroidManifest.xml") "manifest/$it" else it }
        module.addDexFiles(contents.dexArchives, directory = "dex/")
        module.addEntriesOf(contents.staticContent) { it }
        module.addEntriesOf(contents.javaResources) { "root/$it" }
    }
}

private fun buildBundle(baseModule: Path, request: AppBundleRequest, output: Path) {
    val command = BuildBundleCommand.builder()
        .setModulesPaths(ImmutableList.of(baseModule))
        .setBundleConfig(bundleConfig(request.storesNativeLibrariesUncompressed))
        .setOutputPath(output)
        .setOverwriteOutput(true)
    if (request.mapping.exists()) {
        command.addMetadataFile("com.android.tools.build.obfuscation", "proguard.map", request.mapping)
    }
    command.build().execute()
}

private fun bundleConfig(storesNativeLibrariesUncompressed: Boolean): Config.BundleConfig {
    val nativeLibraries = Config.UncompressNativeLibraries.newBuilder()
        .setEnabled(storesNativeLibrariesUncompressed)
        .setAlignment(Config.UncompressNativeLibraries.PageAlignment.PAGE_ALIGNMENT_16K)
    return Config.BundleConfig.newBuilder()
        .setOptimizations(Config.Optimizations.newBuilder().setUncompressNativeLibraries(nativeLibraries))
        .build()
}

private fun signBundle(unsignedBundle: Path, key: SigningKey, minSdk: Int, output: Path) {
    output.deleteIfExists()
    AabFlinger(output.toFile(), key.name.uppercase(), key.privateKey, listOf(key.certificate), minSdk).use {
        it.writeZip(unsignedBundle.toFile(), Deflater.DEFAULT_COMPRESSION)
    }
}

private fun Archive.addDexFiles(dexArchives: List<Path>, directory: String) {
    val dexFiles = dexArchives.flatMap { archive ->
        ZipArchive.listEntries(archive).keys.sortedBy(::dexFileIndex).map { archive to it }
    }
    dexFiles
        .withIndex()
        .groupBy({ it.value.first }, { it.value.second to dexFileName(it.index) })
        .forEach { [archive, renamedEntries] ->
            val newNames = renamedEntries.toMap()
            addEntriesOf(archive) { directory + newNames.getValue(it) }
        }
}

private fun dexFileIndex(name: String): Int = name.removePrefix("classes").removeSuffix(".dex").toIntOrNull() ?: 1

private fun Archive.addEntriesOf(archive: Path, newName: (String) -> String) {
    val source = ZipSource(archive)
    source.entries().values.filterNot { it.isDirectory }.forEach { entry ->
        val alignment = if (entry.isCompressed) Source.NO_ALIGNMENT else storedAlignment(entry.name)
        source.select(entry.name, newName(entry.name), ZipSource.COMPRESSION_NO_CHANGE, alignment)
    }
    add(source)
}

private fun storedAlignment(entryName: String): Long =
    if (entryName.endsWith(".so")) NATIVE_LIBRARY_ALIGNMENT else STORED_ENTRY_ALIGNMENT
