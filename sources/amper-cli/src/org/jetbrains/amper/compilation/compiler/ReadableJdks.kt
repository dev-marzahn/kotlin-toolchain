package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.jdk.provisioning.Jdk
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.inputStream

internal enum class ReadableJdks(private val newestVersion: Int, private val formats: Set<JdkClassesFormat>) {
    OfBundledCompiler(newestVersion = 27, formats = [JdkClassesFormat(1, 0), JdkClassesFormat(1, 1)]),
    OfReleasedCompiler(newestVersion = 26, formats = [JdkClassesFormat(1, 0)]);

    fun requireReadable(jdk: Jdk, moduleName: String) {
        val format = jdk.classesFormat() ?: return
        if (format in formats) return
        userReadableError(
            "The native Kotlin compiler can't read the classes of JDK ${jdk.version}. " +
                    "The newest JDK it can read is $newestVersion. " +
                    "Set `settings.jvm.jdk.version` in module '$moduleName' to $newestVersion or lower."
        )
    }
}

internal data class JdkClassesFormat(val major: Int, val minor: Int)

private fun Jdk.classesFormat(): JdkClassesFormat? {
    val classes = homeDir / "lib" / "modules"
    if (!classes.exists()) return null
    val magicNumberAndFormat = classes.inputStream().use { it.readNBytes(2 * Int.SIZE_BYTES) }
    val format = ByteBuffer.wrap(magicNumberAndFormat).order(ByteOrder.nativeOrder()).getInt(Int.SIZE_BYTES)
    return JdkClassesFormat(major = format ushr 16, minor = format and 0xFFFF)
}
