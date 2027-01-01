import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.PropertySpec
import com.squareup.kotlinpoet.STRING
import com.squareup.kotlinpoet.TypeSpec
import java.time.Instant

internal class BuiltCommit(val shortHash: String, val instant: Instant)

internal fun TypeSpec.Builder.addCommit(commit: BuiltCommit?, commitClass: ClassName): TypeSpec.Builder {
    val instantClass = ClassName("kotlin.time", "Instant")
    val value = when (commit) {
        null -> CodeBlock.of("null")
        else -> CodeBlock.of("%T(%S, %T.parse(%S))", commitClass, commit.shortHash, instantClass, commit.instant)
    }
    return addProperty(
        PropertySpec.builder("commit", commitClass.copy(nullable = true))
            .initializer(value)
            .addKdoc("The commit that a version was built from. A local build names none.")
            .build()
    ).addType(
        TypeSpec.classBuilder(commitClass)
            .primaryConstructor(
                FunSpec.constructorBuilder()
                    .addParameter("shortHash", STRING)
                    .addParameter("instant", instantClass)
                    .build()
            )
            .addProperty(PropertySpec.builder("shortHash", STRING).initializer("shortHash").build())
            .addProperty(PropertySpec.builder("instant", instantClass).initializer("instant").build())
            .build()
    )
}
