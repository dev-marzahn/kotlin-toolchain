package org.jetbrains.amper.plugins.runner

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.json.Json
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.channels.Channels
import java.nio.channels.SocketChannel

class PluginTaskConnection(channel: SocketChannel) : Closeable by channel {
    private val input = DataInputStream(Channels.newInputStream(channel).buffered())
    private val output = DataOutputStream(Channels.newOutputStream(channel).buffered())

    @Synchronized
    fun <T> send(serializer: SerializationStrategy<T>, message: T) {
        val bytes = Json.encodeToString(serializer, message).encodeToByteArray()
        output.writeInt(bytes.size)
        output.write(bytes)
        output.flush()
    }

    fun <T> receive(deserializer: DeserializationStrategy<T>): T {
        val bytes = ByteArray(input.readInt())
        input.readFully(bytes)
        return Json.decodeFromString(deserializer, bytes.decodeToString())
    }
}
