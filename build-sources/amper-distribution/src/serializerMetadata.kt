import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.amper.plugins.Input
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import org.jetbrains.amper.stdlib.io.path.clean
import java.lang.classfile.ClassFile
import java.lang.classfile.ClassModel
import java.lang.constant.ClassDesc
import java.lang.reflect.AccessFlag
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.writeText

private const val ownPackage = "org/jetbrains/amper/"
private const val serializerTypeName = "kotlinx.serialization.KSerializer"
private val serializerType = ClassDesc.of(serializerTypeName)

@Serializable
internal data class ReachabilityMetadata(val reflection: List<ReflectedType>)

@Serializable
internal data class ReflectedType(
    val type: String,
    val fields: List<ReflectedField> = [],
    val methods: List<ReflectedMethod> = [],
)

@Serializable
internal data class ReflectedField(val name: String)

@Serializable
internal data class ReflectedMethod(val name: String, val parameterTypes: List<String>)

@TaskAction
fun writeSerializerMetadata(@Input jvmDistributionDir: Path, @Output metadataDir: Path) {
    metadataDir.clean()
    val metadata = findSerializers((jvmDistributionDir / "lib").listDirectoryEntries("*.jar"))
    (metadataDir.createDirectories() / "reachability-metadata.json").writeText(Json.encodeToString(metadata))
}

internal fun findSerializers(jars: List<Path>): ReachabilityMetadata =
    ReachabilityMetadata(reflection = jars.flatMap { serializersIn(it) }.sortedBy { it.type })

private fun serializersIn(jar: Path): List<ReflectedType> {
    val classes = ownClassesIn(jar)
    val typesWithSerializer =
        classes.filter { it.serializerMethods().isNotEmpty() }.map { it.thisClass().asSymbol() }.toSet()
    return classes
        .map {
            ReflectedType(
                type = it.thisClass().asInternalName().replace('/', '.'),
                fields = it.staticFieldsOf(typesWithSerializer),
                methods = it.serializerMethods(),
            )
        }
        .filter { it.fields.isNotEmpty() || it.methods.isNotEmpty() }
}

private fun ownClassesIn(jar: Path): List<ClassModel> = ZipFile(jar.toFile()).use { zip ->
    zip.entries().asSequence()
        .filter { it.name.startsWith(ownPackage) && it.name.endsWith(".class") }
        .map { entry -> ClassFile.of().parse(zip.getInputStream(entry).use { it.readAllBytes() }) }
        .toList()
}

private fun ClassModel.serializerMethods(): List<ReflectedMethod> = methods()
    .filter { it.methodName().equalsString("serializer") }
    .map { it.methodTypeSymbol() }
    .filter { it.returnType() == serializerType }
    .map { ReflectedMethod("serializer", parameterTypes = List(it.parameterCount()) { serializerTypeName }) }

private fun ClassModel.staticFieldsOf(types: Set<ClassDesc>): List<ReflectedField> = fields()
    .filter { it.flags().has(AccessFlag.STATIC) && it.fieldTypeSymbol() in types }
    .map { ReflectedField(it.fieldName().stringValue()) }
