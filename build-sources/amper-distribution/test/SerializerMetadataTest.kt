package org.jetbrains.amper.distribution

import ReflectedField
import ReflectedMethod
import ReflectedType
import findSerializers
import kotlinx.serialization.Serializable
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.div
import kotlin.io.path.outputStream
import kotlin.test.Test
import kotlin.test.assertEquals

@Serializable
private class Box<T>(val content: T)

@Serializable
private object Empty

@Serializable
private class Named {
    companion object Factory
}

private class WithoutSerializer {
    companion object
}

class SerializerMetadataTest {

    @Test
    fun `finds what leads from a type to its serializer`(@TempDir dir: Path) {
        val jar = dir / "app.jar"
        val types = [Box::class.java, Empty::class.java, Named::class.java, WithoutSerializer::class.java]
        writeJar(jar, types + types.flatMap { it.declaredClasses.asList() })

        assertEquals(
            [
                ReflectedType("$packageName.Box", fields = [ReflectedField("Companion")]),
                ReflectedType("$packageName.Box\$Companion", methods = [serializerWith(typeParameters = 1)]),
                ReflectedType(
                    "$packageName.Empty",
                    fields = [ReflectedField("INSTANCE")],
                    methods = [serializerWith(typeParameters = 0)],
                ),
                ReflectedType("$packageName.Named", fields = [ReflectedField("Factory")]),
                ReflectedType("$packageName.Named\$Factory", methods = [serializerWith(typeParameters = 0)]),
            ],
            findSerializers([jar]).reflection,
        )
    }

    private val packageName = "org.jetbrains.amper.distribution"

    private fun serializerWith(typeParameters: Int) =
        ReflectedMethod("serializer", List(typeParameters) { "kotlinx.serialization.KSerializer" })

    private fun writeJar(jar: Path, classes: List<Class<*>>) {
        ZipOutputStream(jar.outputStream()).use { zip ->
            classes.map { it.name.replace('.', '/') + ".class" }.forEach { file ->
                zip.putNextEntry(ZipEntry(file))
                javaClass.classLoader.getResourceAsStream(file)!!.use { it.copyTo(zip) }
            }
        }
    }
}
