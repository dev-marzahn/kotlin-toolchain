package org.jetbrains.amper.android.packaging

import kotlinx.coroutines.runBlocking
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.pathString
import kotlin.test.assertEquals

private const val HALF_WRITTEN = "half-written"

internal class OtherBuild private constructor(private val process: Process) : AutoCloseable {
    private val output = process.inputReader()

    fun finishAndGetFingerprint(): String? {
        process.outputWriter().use { it.newLine() }
        return output.readLine()
    }

    override fun close() {
        val _ = process.destroyForcibly().waitFor()
    }

    companion object {
        fun startAndPauseHalfwayThrough(keystore: Path): OtherBuild {
            val process = ProcessBuilder(
                ProcessHandle.current().info().command().get(),
                "-cp", System.getProperty("java.class.path"),
                OtherBuild::class.java.name,
                keystore.pathString,
            ).redirectError(ProcessBuilder.Redirect.INHERIT).start()
            return OtherBuild(process).apply { assertEquals(HALF_WRITTEN, output.readLine()) }
        }

        @JvmStatic
        fun main(arguments: Array<String>) = runBlocking {
            val key = pausingHalfwayThroughEachKeystore(onHalfWritten = ::pause) {
                SigningKey.loadOrCreateDebugKey(Path(arguments.single()))
            }
            println(key.aliasAndCertificateFingerprint)
        }

        private fun pause() {
            println(HALF_WRITTEN)
            val _ = readln()
        }
    }
}
