package org.jetbrains.amper.tasks.ios

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.jetbrains.amper.cli.lazyload.ExtraClasspath
import org.jetbrains.amper.cli.runtime.requireJvmRuntime
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.concurrency.AsyncConcurrentMap
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.core.downloader.Downloader
import org.jetbrains.amper.events.sink.OperationEventSink
import org.jetbrains.amper.events.sink.operationEventScope
import org.jetbrains.amper.stdlib.hashing.sha256String
import org.jetbrains.amper.xcode.model.XcodeModel
import org.jetbrains.amper.xcode.model.XcodeModelProvider
import java.net.URLClassLoader
import java.nio.file.Path
import java.util.*
import kotlin.io.path.deleteIfExists

internal const val XCODE_LIBRARY_LOADED_AT_RUN_TIME =
    "JetBrains' Xcode library, which iOS apps need, is loaded at run time"

private const val LIBRARY_VERSION = "241.14980"
private const val LIBRARY_NAME = "amper-deps-proprietary-xcode-model-squashed"

internal val pinnedXcodeLibrary = XcodeLibrary(
    url = "https://packages.jetbrains.team/maven/p/ij/intellij-dependencies/com/jetbrains/intellij/amper/" +
            "$LIBRARY_NAME/$LIBRARY_VERSION/$LIBRARY_NAME-$LIBRARY_VERSION.jar",
    sha256 = "129925b1a6c4dd57c22e91977c0b22831ea577caddf80b1c06653ccbe0d593ed",
)

internal class XcodeLibrary(val url: String, val sha256: String) {

    context(_: OperationEventSink)
    suspend fun fetch(userCacheRoot: AmperUserCacheRoot): Path {
        val jar = download(userCacheRoot)
        val actualSha256 = jar.sha256String()
        if (actualSha256 != sha256) {
            jar.deleteIfExists()
            userReadableError(
                "JetBrains' Xcode library, which iOS apps need, has a wrong checksum. It was downloaded from $url\n" +
                        "Expected SHA-256: $sha256\n" +
                        "Actual SHA-256:   $actualSha256"
            )
        }
        return jar
    }

    context(_: OperationEventSink)
    private suspend fun download(userCacheRoot: AmperUserCacheRoot): Path = try {
        operationEventScope("downloading JetBrains' Xcode library") {
            Downloader.downloadFileToCacheLocation(url, userCacheRoot)
        }
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        userReadableError(
            "Could not download JetBrains' Xcode library, which iOS apps need, from $url\n${describeRootCause(e)}",
            cause = e,
        )
    }
}

private fun describeRootCause(e: Exception): String {
    val rootCause = generateSequence<Throwable>(e) { it.cause }.last()
    return if (rootCause is Downloader.HttpStatusException) {
        "The server answered with HTTP status ${rootCause.statusCode}"
    } else {
        rootCause.toString()
    }
}

private val xcodeModelCache by lazy { AsyncConcurrentMap<Path, XcodeModel>(stripeCount = 1) }

context(_: OperationEventSink, environment: XcodeEnvironment)
internal suspend fun loadXcodeModel(userCacheRoot: AmperUserCacheRoot): XcodeModel {
    requireJvmRuntime(XCODE_LIBRARY_LOADED_AT_RUN_TIME)
    return xcodeModelCache.computeIfAbsent(environment.developerDirectory) {
        val jars = ExtraClasspath.XCODE_MODEL.findJarsInDistribution().plusElement(pinnedXcodeLibrary.fetch(userCacheRoot))
        val classLoader = URLClassLoader(
            "xcode-model",
            jars.map { it.toUri().toURL() }.toTypedArray(),
            XcodeModelProvider::class.java.classLoader,
        )
        ServiceLoader.load(XcodeModelProvider::class.java, classLoader).single()
            .createModel(environment.developerDirectory)
    }
}
