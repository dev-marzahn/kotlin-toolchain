package org.jetbrains.amper.android.packaging

import com.android.tools.r8.ArchiveProtoAndroidResourceConsumer
import com.android.tools.r8.ArchiveProtoAndroidResourceProvider
import com.android.tools.r8.DataDirectoryResource
import com.android.tools.r8.DataEntryResource
import com.android.tools.r8.DataResourceConsumer
import com.android.tools.r8.DiagnosticsHandler
import com.android.tools.r8.R8
import com.android.tools.r8.R8Command
import com.android.tools.r8.origin.Origin
import java.nio.file.Path
import kotlin.io.path.isDirectory

class ShrinkRequest(
    val projectClasses: List<Path>,
    val otherClasses: List<Path>,
    val baselineProfiles: BaselineProfileFiles,
    val keepRules: List<Path>,
    val javaResourceRules: JavaResourceRules,
    val protoResources: Path,
    val outputs: ShrunkApp,
) {
    internal val classes: List<Path>
        get() = projectClasses + otherClasses
}

class ShrunkApp(directory: Path, internal val target: DexTarget) {
    internal val dex: Path = directory.resolve("shrunk-dex.zip")
    internal val desugaredLibrary: ShrunkDesugaredLibrary? = target.desugaredLibrary?.let {
        ShrunkDesugaredLibrary(it, dex = directory.resolve("desugared-library.dex.zip"))
    }
    val dexArchives: List<Path> = listOfNotNull(dex, desugaredLibrary?.dex)
    val javaResources: Path = directory.resolve("shrunk-java-resources.zip")
    val protoResources: Path = directory.resolve("shrunk-resources.ap_")
    val mapping: Path = directory.resolve("mapping.txt")
    val baselineProfile: Path = directory.resolve("baseline-prof.txt")
}

internal class ShrunkDesugaredLibrary(val library: DesugaredLibrary, val dex: Path)

fun shrink(request: ShrinkRequest) {
    val diagnostics = CollectingDiagnosticsHandler()
    val javaResources = JavaResourceMerger(request.javaResourceRules)
    val collector = ShrunkCodeCollector(javaResources)
    val outputs = request.outputs
    val target = outputs.target
    val baselineProfile = ShrunkBaselineProfile(request)
    val command = R8Command.builder(diagnostics)
        .addProgramFiles(request.classes.flatMap(::classFilesIn))
        .configureFor(target, collector)
        .addProguardConfiguration(defaultKeepRules.lines(), Origin.unknown())
        .addProguardConfigurationFiles(request.keepRules)
        .setProguardMapOutputPath(outputs.mapping)
        .setAndroidResourceProvider(ArchiveProtoAndroidResourceProvider(request.protoResources))
        .setAndroidResourceConsumer(ArchiveProtoAndroidResourceConsumer(outputs.protoResources, request.protoResources))
    request.classes.filter { it.isDirectory() }.forEach(javaResources::addAll)
    baselineProfile.rewriteWith(command)
    diagnostics.reportFailure("Shrinking with R8 failed") { R8.run(command.build()) }
    collector.writeTo(outputs.dex, target.dexCompressionLevel)
    javaResources.writeTo(outputs.javaResources)
    outputs.desugaredLibrary?.let { dexDesugaredLibrary(it.library, target, it.dex) }
    baselineProfile.writeTo(outputs.baselineProfile, outputs.desugaredLibrary?.dex)
}

private class ShrunkCodeCollector(private val javaResources: JavaResourceMerger) : DexFileCollector(), DataResourceConsumer {
    override fun getDataResourceConsumer(): DataResourceConsumer = this

    override fun accept(directory: DataDirectoryResource, handler: DiagnosticsHandler) = Unit

    override fun accept(file: DataEntryResource, handler: DiagnosticsHandler) {
        synchronized(javaResources) {
            javaResources.add(file.name, file.origin.toString()) { file.byteStream.use { it.readBytes() } }
        }
    }

    override fun finished(handler: DiagnosticsHandler) = Unit
}

private val defaultKeepRules = """
    -allowaccessmodification
    -keepattributes AnnotationDefault,EnclosingMethod,InnerClasses,Signature
    -keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,RuntimeVisibleTypeAnnotations
    -keepattributes SourceFile,LineNumberTable
    -renamesourcefileattribute SourceFile
    -dontwarn android.support.**
    -dontwarn androidx.**

    -keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }
    -keepclassmembers public class * extends android.view.View { void set*(***); *** get*(); }
    -keepclassmembers class * extends android.app.Activity { public void *(android.view.View); }
    -keepclassmembers enum * { public static **[] values(); public static ** valueOf(java.lang.String); }
    -keepclassmembers class * implements android.os.Parcelable { public static final ** CREATOR; }
    -keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }

    -keep class androidx.annotation.Keep
    -keep @androidx.annotation.Keep class * { *; }
    -keepclasseswithmembers class * { @androidx.annotation.Keep <methods>; }
    -keepclasseswithmembers class * { @androidx.annotation.Keep <fields>; }
    -keepclasseswithmembers class * { @androidx.annotation.Keep <init>(...); }
""".trimIndent()
