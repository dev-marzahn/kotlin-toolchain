package org.jetbrains.amper.android.packaging

internal enum class ProfileFlag(val letter: Char) { Hot('H'), Startup('S'), PostStartup('P') }

internal data class MethodSignature(val type: String, val name: String, val parameters: String, val returnType: String) {
    override fun toString(): String = "$type->$name($parameters)$returnType"
}

internal interface ProfileableClass {
    val type: String
    val methods: List<MethodSignature>
}

internal class BaselineProfile(val types: Set<String>, val methods: Map<MethodSignature, Set<ProfileFlag>>) {
    val isEmpty: Boolean
        get() = types.isEmpty() && methods.isEmpty()

    operator fun plus(other: BaselineProfile) = BaselineProfile(
        types = types + other.types,
        methods = methods + other.methods.mapValues { [method, flags] -> methods[method].orEmpty() + flags },
    )

    fun restrictedTo(classes: Sequence<ProfileableClass>): BaselineProfile {
        val wantedTypes = classes.map { it.type }.toSet()
        return BaselineProfile(
            types = types intersect wantedTypes,
            methods = methods.filterKeys { it.type in wantedTypes },
        )
    }

    fun toText(): String {
        val methodRules = methods.map { [method, flags] ->
            flags.sorted().joinToString("", postfix = method.toString()) { it.letter.toString() }
        }
        return (types + methodRules).sorted().joinToString("") { "$it\n" }
    }

    companion object {
        val Empty = BaselineProfile([], mapOf())
    }
}
