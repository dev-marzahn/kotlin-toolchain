package org.jetbrains.amper.android.packaging

import java.io.ByteArrayOutputStream
import java.util.BitSet
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

private const val PROFILE_OF_ANDROID_9 = "pro\u0000010\u0000"
private const val METADATA_OF_ANDROID_12 = "prm\u0000002\u0000"
private const val BYTES_OF_HOT_METHOD = 4

internal class BinaryProfile private constructor(private val dexProfiles: List<DexProfile>) {
    val isEmpty: Boolean
        get() = dexProfiles.isEmpty()

    fun encode(): ByteArray {
        val body = littleEndian {
            dexProfiles.forEach { writeHeader(it) }
            dexProfiles.forEach { dex ->
                dex.hotMethods.differences().forEach {
                    writeShort(it)
                    writeShort(0)
                }
                dex.typeIndexes.differences().forEach(::writeShort)
                write(dex.methodBitmap())
            }
        }
        return littleEndian {
            write(PROFILE_OF_ANDROID_9.encodeToByteArray())
            writeByte(dexProfiles.size)
            writeCompressed(body)
        }
    }

    private fun LittleEndianOutput.writeHeader(dex: DexProfile) {
        writeShort(dex.file.name.length)
        writeShort(dex.typeIndexes.size)
        writeInt(dex.hotMethods.size * BYTES_OF_HOT_METHOD)
        writeInt(dex.file.checksum)
        writeInt(dex.file.methodCount)
        write(dex.file.name.encodeToByteArray())
    }

    fun encodeMetadata(): ByteArray {
        val body = littleEndian {
            dexProfiles.forEachIndexed { index, dex ->
                writeShort(index)
                writeShort(dex.file.name.length)
                write(dex.file.name.encodeToByteArray())
                writeInt(dex.file.typeCount)
                writeShort(dex.classIndexes.size)
                dex.classIndexes.differences().forEach(::writeShort)
            }
        }
        return littleEndian {
            write(METADATA_OF_ANDROID_12.encodeToByteArray())
            writeShort(dexProfiles.size)
            writeCompressed(body)
        }
    }

    companion object {
        fun of(profile: BaselineProfile, dexFiles: List<DexFile>) =
            BinaryProfile(dexFiles.map { DexProfile(it, profile) }.filterNot { it.isEmpty })
    }
}

private class DexProfile(val file: DexFile, profile: BaselineProfile) {
    val classIndexes: List<Int> = file.classes.indices.filter { file.classes[it].type in profile.types }
    val typeIndexes: List<Int> = classIndexes.map { file.classes[it].typeIndex }.sorted()

    private val flagsByMethod: Map<Int, Set<ProfileFlag>> = file.classes
        .flatMap { it.indexedMethods }
        .mapNotNull { method -> profile.methods[method.signature]?.let { method.index to it } }
        .toMap()
    val hotMethods: List<Int> = methodsWith(ProfileFlag.Hot)

    val isEmpty: Boolean
        get() = typeIndexes.isEmpty() && flagsByMethod.isEmpty()

    fun methodBitmap(): ByteArray {
        val bits = BitSet()
        methodsWith(ProfileFlag.Startup).forEach { bits.set(it) }
        methodsWith(ProfileFlag.PostStartup).forEach { bits.set(file.methodCount + it) }
        return bits.toByteArray().copyOf(Math.ceilDiv(2 * file.methodCount, Byte.SIZE_BITS))
    }

    private fun methodsWith(flag: ProfileFlag): List<Int> = flagsByMethod.filterValues { flag in it }.keys.sorted()
}

private fun List<Int>.differences(): List<Int> = (listOf(0) + this).zipWithNext { previous, next -> next - previous }

private fun littleEndian(write: LittleEndianOutput.() -> Unit): ByteArray =
    LittleEndianOutput().apply(write).toByteArray()

private class LittleEndianOutput : ByteArrayOutputStream() {
    fun writeByte(value: Int) = write(value)

    fun writeShort(value: Int) {
        writeByte(value)
        writeByte(value ushr 8)
    }

    fun writeInt(value: Int) {
        writeShort(value)
        writeShort(value ushr 16)
    }

    fun writeCompressed(content: ByteArray) {
        val compressed = ByteArrayOutputStream()
        Deflater(Deflater.BEST_SPEED).use { deflater ->
            DeflaterOutputStream(compressed, deflater).use { it.write(content) }
        }
        writeInt(content.size)
        writeInt(compressed.size())
        compressed.writeTo(this)
    }
}
