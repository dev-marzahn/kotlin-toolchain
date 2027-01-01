package org.jetbrains.amper.frontend.diagnostics

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.api.SchemaValueDelegate
import org.jetbrains.amper.frontend.api.isExplicitlySet
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.jvmSettings
import org.jetbrains.amper.frontend.keyValueAsBuildProblemSource
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.frontend.schema.DesktopAppSettings
import org.jetbrains.amper.frontend.schema.JvmSettings
import org.jetbrains.amper.frontend.schema.desktopApp
import org.jetbrains.amper.frontend.schema.effectiveName
import org.jetbrains.amper.frontend.types.generated.*
import org.jetbrains.amper.problems.reporting.BuildProblemSource
import org.jetbrains.amper.problems.reporting.ProblemReporter
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile

object DesktopAppSettingsFactory : AomSingleModuleDiagnosticFactory {

    override fun analyze(module: AmperModule, problemReporter: ProblemReporter) {
        val desktopApp = module.desktopApp ?: return
        val jvmSettings = module.jvmSettings

        context(problemReporter) {
            checkName(desktopApp.effectiveName(module), jvmSettings, desktopApp)
            checkVersion(desktopApp)
            checkAppResources(desktopApp)
            checkBundleId(jvmSettings, desktopApp)
            checkIcon(desktopApp)
        }
    }
}

context(_: ProblemReporter)
private fun checkName(name: String, jvmSettings: JvmSettings, desktopApp: DesktopAppSettings) {
    if (name.canBeFileName()) return
    val source = if (desktopApp.nameDelegate.isExplicitlySet) {
        desktopApp.nameDelegate.asBuildProblemSource()
    } else {
        jvmSettings.desktopAppDelegate.keyValueAsBuildProblemSource()
    }
    reportInvalidSetting(source, "desktop.app.name.invalid", name)
}

context(_: ProblemReporter)
private fun checkVersion(desktopApp: DesktopAppSettings) {
    if (isMacosVersion(desktopApp.version)) return
    reportInvalidSetting(
        desktopApp.versionDelegate.asBuildProblemSource(),
        "desktop.app.version.invalid",
        desktopApp.version,
    )
}

context(_: ProblemReporter)
private fun checkAppResources(desktopApp: DesktopAppSettings) {
    val appResources = desktopApp.appResources ?: return
    if (appResources.isDirectory()) return
    reportInvalidSetting(
        desktopApp.appResourcesDelegate.asBuildProblemSource(),
        "desktop.app.resources.missing",
        appResources,
    )
}

context(_: ProblemReporter)
private fun checkBundleId(jvmSettings: JvmSettings, desktopApp: DesktopAppSettings) {
    val bundleId = desktopApp.macos.bundleId
    if (bundleId == null) {
        val enclosingSetting: SchemaValueDelegate<*> =
            if (desktopApp.macosDelegate.isExplicitlySet) desktopApp.macosDelegate else jvmSettings.desktopAppDelegate
        reportInvalidSetting(enclosingSetting.keyValueAsBuildProblemSource(), "desktop.app.bundle.id.missing")
    } else if (!BundleIdRegex.matches(bundleId)) {
        reportInvalidSetting(
            desktopApp.macos.bundleIdDelegate.asBuildProblemSource(),
            "desktop.app.bundle.id.invalid",
            bundleId,
        )
    }
}

context(_: ProblemReporter)
private fun checkIcon(desktopApp: DesktopAppSettings) {
    val icon = desktopApp.macos.icon ?: return
    val source = desktopApp.macos.iconDelegate.asBuildProblemSource()
    if (!icon.isRegularFile()) {
        reportInvalidSetting(source, "desktop.app.icon.missing", icon)
    } else if (!icon.extension.equals("icns", ignoreCase = true)) {
        reportInvalidSetting(source, "desktop.app.icon.not.icns", icon)
    }
}

context(_: ProblemReporter)
private fun reportInvalidSetting(source: BuildProblemSource, messageKey: String, vararg arguments: Any) {
    reportBundleError(source, FrontendDiagnosticId.InvalidDesktopAppSettings, messageKey, *arguments)
}

private fun String.canBeFileName(): Boolean =
    this != "." && this != ".." && none { it == '/' || it == ':' || it.isISOControl() }

fun isMacosVersion(version: String): Boolean = MacosVersionRegex.matches(version)

private val MacosVersionRegex = Regex("""0*[1-9][0-9]*(\.[0-9]+){0,2}""")

private val BundleIdRegex = Regex("""[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)*""")
