package org.jetbrains.amper.android.packaging

import com.android.tools.r8.DiagnosticsHandler
import com.android.tools.r8.R8Command
import com.android.tools.r8.TextInputStream
import com.android.tools.r8.origin.Origin
import com.android.tools.r8.profile.art.ArtProfileBuilder
import com.android.tools.r8.profile.art.ArtProfileClassRuleInfo
import com.android.tools.r8.profile.art.ArtProfileConsumer
import com.android.tools.r8.profile.art.ArtProfileMethodRuleInfo
import com.android.tools.r8.profile.art.ArtProfileProvider
import com.android.tools.r8.profile.art.ArtProfileRuleConsumer
import com.android.tools.r8.references.ClassReference
import com.android.tools.r8.references.MethodReference
import java.nio.charset.Charset
import java.nio.file.Path
import kotlin.io.path.pathString
import kotlin.io.path.writeText

class BaselineProfileFiles(val ofApp: List<Path>, val ofLibraries: List<Path>) {
    internal val all: List<Path>
        get() = ofApp + ofLibraries
}

internal class ShrunkBaselineProfile(private val request: ShrinkRequest) {
    private val rules = BaselineProfileRules.read(request.baselineProfiles.all)
    private val original = rules.withWildcardsExpandedFor(programClasses(request.classes))
    private val rewritten = RewrittenProfile(original)
    private val rewrittenOfProject = RewrittenProfile(original.restrictedTo(programClasses(request.projectClasses)))

    fun rewriteWith(command: R8Command.Builder) {
        if (original.isEmpty) return
        [rewritten, rewrittenOfProject].forEach { command.addArtProfileForRewriting(it, it) }
    }

    fun writeTo(output: Path, desugaredLibrary: Path?) {
        if (request.baselineProfiles.ofApp.isNotEmpty() && rewrittenOfProject.result.isEmpty) refuseWithoutProjectClasses()
        val ofDesugaredLibrary = desugaredLibrary?.let(::matchesInDesugaredLibrary) ?: BaselineProfile.Empty
        output.writeText((rewritten.result + ofDesugaredLibrary).toText())
    }

    private fun matchesInDesugaredLibrary(dexArchive: Path): BaselineProfile {
        val classes = packagedDexFiles([dexArchive]).flatMap { it.read().classes }.asSequence()
        return rules.withWildcardsExpandedFor(classes).restrictedTo(classes)
    }

    private fun refuseWithoutProjectClasses(): Nothing = throw AndroidPackagingException(
        "The baseline profile of the app has none of the app's own classes. Its rules are in:\n" +
                request.baselineProfiles.ofApp.joinToString("\n") { "  - ${it.pathString}" } +
                "\nCheck that they name classes and methods of the project's modules as they are in the source code, " +
                "not as R8 renames them, and that the app still uses these classes."
    )
}

private class RewrittenProfile(private val original: BaselineProfile) : ArtProfileProvider, ArtProfileConsumer, ArtProfileRuleConsumer {
    private val types = mutableSetOf<String>()
    private val methods = mutableMapOf<MethodSignature, Set<ProfileFlag>>()

    val result: BaselineProfile
        get() = BaselineProfile(types, methods)

    override fun getOrigin(): Origin = Origin.unknown()

    override fun getArtProfile(builder: ArtProfileBuilder) {
        val text = object : TextInputStream {
            override fun getInputStream() = original.toText().byteInputStream()
            override fun getCharset(): Charset = Charsets.UTF_8
        }
        builder.addHumanReadableArtProfile(text) {}
    }

    override fun getRuleConsumer(): ArtProfileRuleConsumer = this

    override fun acceptClassRule(type: ClassReference, info: ArtProfileClassRuleInfo) {
        types += type.descriptor
    }

    override fun acceptMethodRule(method: MethodReference, info: ArtProfileMethodRuleInfo) {
        val signature = MethodSignature(
            type = method.holderClass.descriptor,
            name = method.methodName,
            parameters = method.formalTypes.joinToString("") { it.descriptor },
            returnType = method.returnType?.descriptor ?: "V",
        )
        methods[signature] = buildSet {
            if (info.isHot) add(ProfileFlag.Hot)
            if (info.isStartup) add(ProfileFlag.Startup)
            if (info.isPostStartup) add(ProfileFlag.PostStartup)
        }
    }

    override fun finished(handler: DiagnosticsHandler) = Unit
}
