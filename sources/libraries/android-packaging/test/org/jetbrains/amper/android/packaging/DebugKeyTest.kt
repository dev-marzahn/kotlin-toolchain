package org.jetbrains.amper.android.packaging

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.readBytes
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class DebugKeyTest {
    @TempDir
    lateinit var tempDir: Path

    private val keystore: Path
        get() = tempDir / "android-home" / "debug.keystore"

    @Test
    fun `a module that needs the debug key while another one creates it gets the same key`() = runBlocking {
        lateinit var second: Deferred<String>

        val first = pausingHalfwayThroughEachKeystore(onHalfWritten = { second = requestDebugKeyNow() }) {
            debugKeyFingerprint()
        }

        assertEquals(first, second.await())
    }

    @Test
    fun `a build that needs the debug key while another build creates it gets the same key`() = runBlocking {
        OtherBuild.startAndPauseHalfwayThrough(keystore).use { otherBuild ->
            val fingerprint = requestDebugKeyNow()

            assertEquals(otherBuild.finishAndGetFingerprint(), fingerprint.await())
        }
    }

    @Test
    fun `the next build creates the debug key after a build was killed while creating it`() = runBlocking {
        OtherBuild.startAndPauseHalfwayThrough(keystore).close()
        assertFalse(keystore.exists(), "The killed build must not leave a broken keystore")

        val created = debugKeyFingerprint()

        assertEquals(created, debugKeyFingerprint())
    }

    @Test
    fun `an existing debug keystore is not rewritten`() = runBlocking {
        val _ = debugKeyFingerprint()
        val existing = keystore.readBytes()

        val _ = debugKeyFingerprint()

        assertContentEquals(existing, keystore.readBytes())
    }

    private fun CoroutineScope.requestDebugKeyNow(): Deferred<String> =
        async(start = CoroutineStart.UNDISPATCHED) { debugKeyFingerprint() }

    private suspend fun debugKeyFingerprint(): String =
        SigningKey.loadOrCreateDebugKey(keystore).aliasAndCertificateFingerprint
}
