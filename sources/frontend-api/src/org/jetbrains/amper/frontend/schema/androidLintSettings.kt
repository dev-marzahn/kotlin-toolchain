package org.jetbrains.amper.frontend.schema

import org.jetbrains.amper.frontend.api.Misnomers
import org.jetbrains.amper.frontend.api.NotBlank
import org.jetbrains.amper.frontend.api.SchemaDoc
import org.jetbrains.amper.frontend.api.SchemaNode
import org.jetbrains.amper.frontend.api.TraceableString
import java.nio.file.Path

class AndroidLintSettings : SchemaNode() {

    @SchemaDoc("The version of Android Lint. Lint 32.x.y belongs to Android Gradle Plugin 9.x.y.")
    @NotBlank
    val version by value(DefaultVersions.androidLint)

    @Misnomers("lintConfig")
    @SchemaDoc("The `lint.xml` file that configures the checks. Defaults to the `lint.xml` that Lint finds in the module " +
            "folder or above it. " +
            "[Read more](https://developer.android.com/studio/write/lint#pref)")
    val config by nullableValue<Path>()

    @SchemaDoc("The file with the known problems, which Lint doesn't report again. If it doesn't exist, the check " +
            "writes it and fails. " +
            "[Read more](https://developer.android.com/studio/write/lint#snapshot)")
    val baseline by nullableValue<Path>()

    @SchemaDoc("Reports every warning as an error")
    val warningsAsErrors by value(default = false)

    @SchemaDoc("The IDs of the issues that Lint doesn't check, for example `ChromeOsAbiSupport`")
    val disable by value<List<TraceableString>>(default = [])
}
