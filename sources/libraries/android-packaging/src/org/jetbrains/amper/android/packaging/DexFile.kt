package org.jetbrains.amper.android.packaging

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

private const val FIRST_VERSION_WITH_SEVERAL_FILES_IN_ONE = 41

private const val STRING_IDS = 0x38
private const val TYPE_IDS = 0x40
private const val PROTOTYPE_IDS = 0x48
private const val METHOD_IDS = 0x58
private const val CLASS_DEFINITIONS = 0x60

private const val STRING_ID_SIZE = 4
private const val TYPE_ID_SIZE = 4
private const val PROTOTYPE_ID_SIZE = 12
private const val METHOD_ID_SIZE = 8
private const val CLASS_DEFINITION_SIZE = 32

internal class DexFile(val name: String, private val content: ByteArray) {
    private val buffer = ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN)

    init {
        val version = content.decodeToString(startIndex = 4, endIndex = 7).toInt()
        check(version < FIRST_VERSION_WITH_SEVERAL_FILES_IN_ONE) { "Unsupported DEX version $version of $name" }
    }

    val checksum: Int = CRC32().apply { update(content) }.value.toInt()
    val typeCount: Int = buffer.getInt(TYPE_IDS)
    val methodCount: Int = buffer.getInt(METHOD_IDS)

    private val types = arrayOfNulls<String>(typeCount)

    val classes: List<DexClass> = List(buffer.getInt(CLASS_DEFINITIONS)) { index ->
        val definition = tableEntry(CLASS_DEFINITIONS, index, CLASS_DEFINITION_SIZE)
        val typeIndex = buffer.getInt(definition)
        DexClass(type(typeIndex), typeIndex, readMethods(dataOffset = buffer.getInt(definition + 24)))
    }

    private fun readMethods(dataOffset: Int): List<DexMethod> {
        if (dataOffset == 0) return []
        val data = buffer.duplicate().position(dataOffset)
        val [staticFields, instanceFields, directMethods, virtualMethods] = List(4) { data.readUnsignedLeb128() }
        repeat(2 * (staticFields + instanceFields)) { val _ = data.readUnsignedLeb128() }
        return data.readMethodIndexes(directMethods).map(::method) + data.readMethodIndexes(virtualMethods).map(::method)
    }

    private fun ByteBuffer.readMethodIndexes(count: Int): List<Int> {
        val differences = List(count) {
            val difference = readUnsignedLeb128()
            repeat(2) { val _ = readUnsignedLeb128() }
            difference
        }
        return differences.runningReduce(Int::plus)
    }

    private fun method(index: Int): DexMethod {
        val id = tableEntry(METHOD_IDS, index, METHOD_ID_SIZE)
        val prototype = tableEntry(PROTOTYPE_IDS, buffer.unsignedShort(id + 2), PROTOTYPE_ID_SIZE)
        val signature = MethodSignature(
            type = type(buffer.unsignedShort(id)),
            name = string(buffer.getInt(id + 4)),
            parameters = typeList(buffer.getInt(prototype + 8)),
            returnType = type(buffer.getInt(prototype + 4)),
        )
        return DexMethod(index, signature)
    }

    private fun typeList(offset: Int): String {
        if (offset == 0) return ""
        return (0 until buffer.getInt(offset)).joinToString("") { type(buffer.unsignedShort(offset + 4 + 2 * it)) }
    }

    private fun type(index: Int): String =
        types[index] ?: string(buffer.getInt(tableEntry(TYPE_IDS, index, TYPE_ID_SIZE))).also { types[index] = it }

    private fun string(index: Int): String {
        val data = buffer.duplicate().position(buffer.getInt(tableEntry(STRING_IDS, index, STRING_ID_SIZE)))
        val _ = data.readUnsignedLeb128()
        val start = data.position()
        val end = (start until content.size).first { content[it] == 0.toByte() }
        return decodeModifiedUtf8(content.copyOfRange(start, end))
    }

    private fun tableEntry(table: Int, index: Int, entrySize: Int): Int = buffer.getInt(table + 4) + index * entrySize
}

internal class DexClass(override val type: String, val typeIndex: Int, val indexedMethods: List<DexMethod>) : ProfileableClass {
    override val methods: List<MethodSignature>
        get() = indexedMethods.map { it.signature }
}

internal class DexMethod(val index: Int, val signature: MethodSignature)

private fun ByteBuffer.unsignedShort(offset: Int): Int = getShort(offset).toUShort().toInt()

private fun ByteBuffer.readUnsignedLeb128(): Int {
    var value = 0
    var shift = 0
    do {
        val byte = get().toInt()
        value = value or ((byte and 0x7f) shl shift)
        shift += 7
    } while (byte and 0x80 != 0)
    return value
}

private fun decodeModifiedUtf8(encoded: ByteArray): String {
    val withLength = ByteArrayOutputStream(encoded.size + 2)
    DataOutputStream(withLength).run {
        writeShort(encoded.size)
        write(encoded)
    }
    return DataInputStream(withLength.toByteArray().inputStream()).readUTF()
}
