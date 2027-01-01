---
description: |
  Learn how to implement and register custom tasks in Kotlin Toolchain plugins, and how they are executed.
---
# Tasks

## Task action definition

Task actions are top-level Kotlin functions annotated with `@TaskAction`. 
Restrictions for a task action function:

- must be a top-level, public function
- must return `Unit`
- must not be an extension, generic, `suspend`, `inline`, or have context parameters
- parameter types must be [configurable types](configuration.md#configurable-types)

Parameters are allowed to have default values as per [configurable defaults](configuration.md#default-values).

### Path parameters

Parameters of type `Path` require an explicit role:

- `@Input` if the path points to files/directories read by the action
- `@Output` if the path points to files/directories written by the action

The requirement applies transitively: if a parameter’s type contains a `Path` anywhere inside,
the parameter must still be marked with either `@Input` or `@Output`,
so the build tool knows their semantics.

!!! example
    Examples of types that require the parameters to be annotated with input/output marker:
    
    - `List<Path>`
    - `Map<String, Path>`
    - `Distribution`, defined as:
      ```kotlin
      @Configurable interface Distribution {
        val manifestPath: Path
        val binaryPath: Path
      }
      ```
    - built‑in configurable interfaces that request files, e.g., `ModuleSources`, `PlatformSources`, `Classpath`, etc.

!!! info
    Special built‑in configurable interfaces that are used to request _files_ from the build — such as `ModuleSources`, `PlatformSources`, `Classpath`, or `CompilationArtifact` —
    are **always required to be annotated with `@Input`**.

All non‑`Path`‑referencing parameters are considered **inputs** and do not require any additional annotations.

## Tasks runtime

Tasks run in a separate Java process, which all tasks of a run share. It starts when the first task has to run, so not if
they are all up to date, and ends with the run. Threads and child processes that a task leaves running end with it.

Each task gets its own class loader, which contains only the plugin's runtime classpath. No guarantees are made about the
state of static globals from one task action invocation to the other.

If a task ends the process, for example with `exitProcess`, the task fails, and so does every other task that was running
in the process. Tasks that don't depend on them still run, in a new process. At the end, the build fails and names the
failed tasks.

The process has the Kotlin Toolchain's default JDK version. `KOTLIN_CLI_JAVA_OPTIONS` doesn't apply to it. To give it
more memory, set the environment variable `JAVA_TOOL_OPTIONS`, for example to `-Xmx8g`. Every Java process that the
build starts reads that variable.

### Runtime API

There is no currently available runtime API exposed for tasks, besides the configuration system.
So plugin authors are free to use whatever libraries they need to implement things.
In the future some runtime APIs that the Kotlin Toolchain can provide and support will be added.

#### Logging

Use `System.out/err`, the Kotlin Toolchain will associate the output with the task name in its build log.
Structured logging support is coming soon.

## Execution avoidance

The Kotlin Toolchain uses a built‑in execution‑avoidance mechanism for task actions by default.
When not disabled, the Kotlin Toolchain decides whether to rerun an action based on:

- the action execution classpath changes (if the action code is recompiled, tasks using the action need to be rerun)
- effective values of the action arguments that are non‑paths, including property values of configurable interfaces, recursively 
- the state of all gathered file-tree inputs and file-tree outputs declared via `@Input`/`@Output`

!!! note
    Currently, only file attributes and modification time are inspected to compute if a file tree changed.
    No file content checking is performed.  

This behavior is controlled per action by the `executionAvoidance` parameter of `@TaskAction` annotation:

- `ExecutionAvoidance.Automatic` (default) — compute up‑to‑dateness as described above. If a task action declares no outputs, it always re‑runs.
- `ExecutionAvoidance.Disabled` — always re‑run the action regardless of inputs/outputs.
   Use this if the task has side effects and/or its up‑to‑date state needs to be computed in a more complex way.

!!! tip
    When implementing the desired build logic as task actions, keep the execution avoidance in mind. For example, for
    a deployment plugin that builds and publishes a distribution, it is better to have two separate tasks: `build` and `publish`.
    The `build` task can be "incremental" and benefit from automatic execution avoidance because it's easy to declare its inputs and outputs;
    while `publish` task has undeclarable side effects and cannot be incremental at the build system level.

## Task Dependencies

Dependencies between user‑registered tasks are inferred automatically from matching `@Input` and `@Output` paths in their actions:

- If task A declares an `@Output` path and task B declares an `@Input` path that _matches_ it, the Kotlin Toolchain adds a dependency from B to A.
- Paths are considered _matching_ when they are either equal or one is an ancestor or descendant of the other.
  For example:

    - `/foo/bar` and `/foo/bar/out.txt` are matching
    - `/foo/bar` and `/foo/baz` are not matching

!!! info
    If an `@Input` points inside the build directory but no task produces a matching `@Output`, a warning is issued to help catch misconfigured paths.

There is no way to specify task dependencies **manually** for now.

### Disabling dependency inference for a particular input

Use `@Input(inferTaskDependency = false)` on a path parameter when you do not want a dependency to be inferred, even if another task writes to the same path.

!!! example
    This is needed for “baseline” files where an “update” task writes the baseline and a “check” task reads and compares it.
    If a dependency were inferred, “update” would always run before “check”, hiding problems.
    
    A good example of this case could be seen in the [Binary Compatibility Validator]({{ repo_filetree_url }}/build-sources/binary-compatibility-validator/plugin.yaml).

!!! note
    Disabling dependency inference on an input with `@Input(inferTaskDependency = false)` only affects task wiring.
    The file(s) pointed to by that input are still considered for execution‑avoidance decisions.

## Task Registration

Tasks are registered declaratively in the plugin’s `plugin.yaml` under the `tasks` map.
Each entry creates a task instance with a short name (the map key):

```yaml
tasks:
  myTaskName:
    action: !fully.qualified.function.name
      param1: ...
      param2: ...
```

The task action is specified using the `action` property.
This property requires an explicit YAML type tag, in this example `!fully.qualified.function.name`, to express
which exact action the task uses.
The tag starts with the bang (`!`) and then goes the fully qualified name of the Kotlin `@TaskAction` function.
There is a [note](configuration.md#task-action-types) on how this works on the configuration level.

The properties of the `action` object correspond to parameters of the Kotlin function.

The same task action can be registered multiple times under different task names and with different argument values.
Tasks are registered once in `plugin.yaml`, but they are instantiated per module where the plugin is enabled.

??? question "Why does the concept of a task feel split between Kotlin and YAML?"
    As we want to provide the best tooling and IDE assistance, we want the most information available "declaratively"
    so it can be easily traced and made available quickly and safely.

    The build tool still needs to preprocess Kotlin code to extract task signatures and configurable types.
    So we want to have the least amount of information in Kotlin, mostly only implementation.

    Custom task actions can be reused multiple times in different tasks.
    Also, there can be shared/built‑in universal task actions like `copy`, `download`, `unzip`, etc.
    
    So registering a new task can be as easy as dropping a few lines of YAML (for now) and reusing the ready task action.
    
    Now, inputs/outputs markup is done in Kotlin because it is inherently bound to the action itself 
    (if the action reads from the file, it is an input),
    while declaring the kind of generated content in `generated:` is not necessarily so: a generic `unzip` action may be
    actually unzipping some sources, and only a concrete plugin may know that, so it needs to convey it at the registration site.

### Naming and addressing

The task name is local to the plugin. Different plugins may use the same task names without conflicts.

#### Internal name

In logs and in the CLI, a task is addressed as `:<module-name>:<task-name>@<plugin-id>`.
This is also what you see in tasks output and what you pass to the task command to [run a task manually](#run-a-task).

!!! info
    The plugin ID is part of the internal task name.
    By default, it is the plugin module name, unless overridden in `pluginInfo.id`
    (read more [here](structure.md#plugin-structure)).

The internal name of a task should not ideally be exposed and used externally. We are working on making it so. 

## Contributing back to the build

There are a bunch of things the Kotlin Toolchain build can consume that can be produced by a custom task.
In order to contribute some typed files back to the build, we need the following:

1. To have a necessary path marked as an `@Output` in the task action
2. To add a `generated:` block at the top level of the `plugin.yaml`, declaring the kind of content and referencing the output path.
  
Currently supported kinds of generated content:

| Section                         | Description                                                                                                                                                          |
|---------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `generated.sources`             | A directory containing **sources** to be compiled together with the module (`language: kotlin` (default) or `language: java`)                                        |
| `generated.resources`           | A directory containing **resources** to be bundled together with the module                                                                                          |
| `generated.cinteropDefinitions` | A [`.def` file](https://kotlinlang.org/docs/native-definition-file.html) to be processed by the [`cinterop`](https://kotlinlang.org/docs/native-c-interop.html) tool |
| `generated.appVersion`          | A properties file with the [version of an Android or desktop app](#setting-the-version-of-an-app)                                                                    |

!!! example
    ```yaml hl_lines="9-12"
    tasks:
      generate:
        action: !com.example.generateSources
          propertiesFile: ${module.rootDir}/config.properties
          generatedSourceDir: ${taskOutputDir} #(1)!

    generated:
      sources:
        - language: kotlin
          directory: ${tasks.generate.action.generatedSourceDir}
    ```
    
    1.    `generatedSourceDir` is `#!kotlin @Output generatedSourceDir: Path` in Kotlin

### Setting the version of an app

A task can set the version of an Android app, and of the [DMG of a desktop app](../../product-types/jvm-app.md#dmg-for-macos).
It writes the version to a properties file, and `generated.appVersion` names that file:

!!! example

    === "plugin.yaml"
        ```yaml
        tasks:
          version:
            action: !com.example.writeAppVersion
              versionFile: ${project.rootDir}/version.txt
              output: ${taskOutputDir}/version.properties

        generated:
          appVersion: ${tasks.version.action.output}
        ```
    === "writeAppVersion.kt"
        ```kotlin
        package com.example

        import org.jetbrains.amper.plugins.Input
        import org.jetbrains.amper.plugins.Output
        import org.jetbrains.amper.plugins.TaskAction
        import java.nio.file.Path
        import kotlin.io.path.createParentDirectories
        import kotlin.io.path.readText
        import kotlin.io.path.writeText

        @TaskAction
        fun writeAppVersion(@Input versionFile: Path, @Output output: Path) {
            val version = versionFile.readText().trim()
            val (major, minor, patch) = version.split('.').map { it.toInt() }
            output.createParentDirectories().writeText(
                """
                versionName=$version
                versionCode=${major * 10000 + minor * 100 + patch}
                desktopVersion=$version
                """.trimIndent()
            )
        }
        ```
    === "version.txt"
        ```text
        1.2.0
        ```

The file can have these keys. A value in it replaces the setting in `module.yaml`. For a key that it leaves out, the setting
applies.

| Key              | Replaces                                                                           | Accepted values                                                                     |
|------------------|------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------|
| `versionName`    | [`settings.android.versionName`](../../../reference/module.md#settingsandroid)     | any text that isn't blank                                                           |
| `versionCode`    | [`settings.android.versionCode`](../../../reference/module.md#settingsandroid)     | a whole number from 1 to 2100000000                                                 |
| `desktopVersion` | [`settings.jvm.desktopApp.version`](../../../reference/module.md#settingsjvmdesktopapp) | one to three whole numbers separated by dots, the first at least 1             |

The build of the app fails if the file is missing, has another key or has a value that isn't accepted. All values are
checked, so a wrong `desktopVersion` also fails the build of an Android app.

The version applies to every variant of an `android/app` module, and to the DMG of a `jvm/app` module with
`settings.jvm.desktopApp`. Other modules ignore the file, so the plugin can be enabled in every module. Only one of the
plugins that are enabled in an app can set its version.

The build deletes the file each time before it runs the task, so a run that doesn't write the file can't leave an old version
in the app. So that a task can update a file of the project in place, the build keeps a file that is an `@Input` path of the
task, or is in a directory that is one. It always deletes a version file in the project's `build` directory.

The merged manifest of an Android app contains the version, and the code of the app is compiled against its `R` classes, which
the build generates together with that manifest. The build therefore reports a loop if a task that sets the version requests
one of these from the same Android app:

- the [merged manifest](#requesting-the-merged-manifests-of-an-android-app);
- the compiled code;
- the compile classpath;
- the sources of the tests, or of every compilation, with [`PlatformSources`](#requesting-the-sources-of-every-platform) and
  `includeGenerated: true`, if the app uses [KSP](../../builtin-tech/ksp/index.md). KSP needs the compiled code of the app to
  generate sources for its tests.

If the task takes the version from something that isn't an `@Input`, such as the Git history, turn off its
[execution avoidance](#execution-avoidance). Otherwise it doesn't run again when the version changes. The app is only
packaged again if the values in the file changed.

### Advanced
One can customize the platform and/or main/test scope the content is associated with using the `fragment` clause of each entry in
`generated.sources`, `generated.resources` and `generated.cinteropDefinitions`.
It has two properties: `modifier: string` and `isTest: boolean`.
The `modifier` string has the same semantics as the suffix one can put after the `@` in the `module.yaml` configuration or
in the names of `src` directories. For example, having:
```yaml
generated:
  sources:
    - language: kotlin
      directory: ${tasks.generate.action.generatedSourceDir}
      fragment:
        isTest: true
        modifier: ios

  cinteropDefinitions:
    - defFile: ${tasks.provideNativeLibs.action.generatedDefFile}
      fragment: native
```
would make the Kotlin Toolchain treat the generated sources as if they were put into the `test@ios` directory.

The `modifier` can also be written with the `@`, which then needs quotes: `"@ios"`. If a module that uses the plugin has no
such platform or group, the build stops with an error that lists the values that are possible in this module. In a module
with a `jvm/...` or `android/...` product type, this is only the empty string, which is the default.

## Consuming things from the build

!!! warning
    `ModuleSources`, `CompilationArtifact` and `Classpath` only cover the JVM target of a module, without its tests.

In a [multiplatform module](../../multiplatform.md) with a JVM target, these types give a plugin the sources and resources
that the JVM target uses, such as `src` and `src@jvm`, and the JAR, classes and classpath of the JVM target. They leave out:

- the sources and resources of other targets, such as `src@android`, `src@ios` or a folder that only they share;
- test sources and test resources, such as `test` or `test@jvm`;
- the compiled code of another target;
- the classpath of another target or of the tests.

Other types cover more. This is what a plugin can request for each platform, for the main code and for the tests:

| Request                                                                                                                                         | JVM           | Android       | Other platforms |
|-------------------------------------------------------------------------------------------------------------------------------------------------|---------------|---------------|-----------------|
| Sources and resources, with [`PlatformSources`](#requesting-the-sources-of-every-platform)                                                      | main and test | main and test | main and test   |
| Compile classpath, with [`PlatformClasspaths`](#requesting-the-compile-classpaths-of-jvm-and-android-code)                                      | main and test | main and test | no              |
| Compile classpath without the project's own modules, with [`Classpath`](#requesting-classpathad-hoc-dependency-resolution) and `scope: compile` | main          | no            | no              |
| Runtime classpath, with [`Classpath`](#requesting-classpathad-hoc-dependency-resolution)                                                        | main          | no            | no              |
| JAR or classes, with [`CompilationArtifact`](#requesting-a-module-compilation-result)                                                           | main          | no            | no              |

For each variant of an `android/app` module, a plugin can also request the
[merged manifest](#requesting-the-merged-manifests-of-an-android-app).

In a module without a JVM target, such as one for only Android and iOS, `ModuleSources` has no source directories, not even
`src`, and the build warns about it when the requesting task runs. If a plugin requests the JAR, the classes or a `Classpath`
of such a module, the requesting task fails. The error names the task, the module and the property in `plugin.yaml`. Commands
that don't need the task work.

### Requesting layout-agnostic module sources

To request module sources, we can use the built‑in `org.jetbrains.amper.plugins.ModuleSources` configurable.
It should always be marked as `@Input`.
The `includeGenerated` property allows the task to depend on the other code generating steps in the build,
like other custom tasks or KSP, and include their results in `sourceDirectories` as well.
It leaves out the sources that [Java annotation processors](../../advanced/java-annotation-processing.md) generate.

!!! example

    === "someKindOfLinter.kt"
        ```kotlin
        @TaskAction
        fun someKindOfLinter(
            @Input sources: ModuleSources,
            moduleName: String,
        ) {
            sources.sourceDirectories.forEach { dir ->
                println("Module `$moduleName` has $dir as its source directory")
            }
        }
        ```
    === "plugin.yaml (just user sources)"
        ```yaml
        tasks:
          lint:
            action: !someKindOfLinter
              moduleName: ${module.name}
              sources: ${module.kotlinJavaSources}
        ```
    === "plugin.yaml (including generated sources)"
        ```yaml
        tasks:
          lint:
            action: !someKindOfLinter
              moduleName: ${module.name}
              sources:
                from: ${module.self}
                includeGenerated: true
        ```

!!! tip
    Using `ModuleSources` even in the simple case is more robust than just referring to `${module.rootDir}/src`,
    because it takes module layout into account.

### Requesting the sources of every platform

To get the source directories of each platform of a module, main and test, use the built‑in
`org.jetbrains.amper.plugins.PlatformSources` configurable. With only `from` set, it covers everything the module has, so the
same `plugin.yaml` works in modules with different platforms.

!!! example

    === "platformLinter.kt"
        ```kotlin
        @TaskAction
        fun platformLinter(@Input sources: PlatformSources) {
            for (compilationSources in sources.sources) {
                println("${compilationSources.platform} ${compilationSources.compilation}:")
                compilationSources.sourceDirectories.forEach { println("  $it") }
            }
        }
        ```
    === "plugin.yaml (everything)"
        ```yaml
        tasks:
          lint:
            action: !platformLinter
              sources:
                from: ${module.self}
        ```
    === "plugin.yaml (only some)"
        ```yaml
        tasks:
          lint:
            action: !platformLinter
              sources:
                from: ${module.self}
                platforms: [ android, iosArm64 ]
                compilations: [ test ]
                kind: resources
        ```

`PlatformSources` has these properties besides `from`:

| Property           | Default                       | Description                                                                          |
|--------------------|-------------------------------|--------------------------------------------------------------------------------------|
| `platforms`        | all platforms of the module   | The platforms to get, named as in `product.platforms`, without groups such as `ios`. |
| `compilations`     | both                          | `main`, `test` or both.                                                              |
| `kind`             | `kotlin-java-sources`         | `kotlin-java-sources` or `resources`.                                                |
| `includeGenerated` | `false`                       | Whether to include generated directories, as for `ModuleSources`.                    |

The task gets one element in `sources` for each platform and compilation. Its `sourceDirectories` include the folders shared
with other platforms: in a module for Android and iOS, `src` is in the list of `android` and in the list of `iosArm64`. A task
that handles each folder once has to remove the duplicates. Some of the folders may not exist on the disk.

For the main code of an Android app, the list includes the
[folders of all its variants](../../product-types/android-app.md#folders-of-one-variant), such as `src@debug`. Generated
directories for Android are those of the `debug` variant. As for `ModuleSources`, sources that Java annotation processors
generate are left out.

If `platforms` names a platform that the module doesn't have, the task gets no element for it, and the build warns when the
task runs. The warning names the task, the module, the platform and the property in `plugin.yaml`.

### Requesting classpath/ad-hoc dependency resolution

The Kotlin Toolchain models a request to get a resolved classpath as the built‑in `org.jetbrains.amper.plugins.Classpath` configurable.
It also must always be an `@Input`.
There are a bunch of convenience reference‑only properties like `module.runtimeClasspath` or `module.compileClasspath`,
but one can also construct a `Classpath` spec to request an ad hoc dependency resolution.

!!! example

    === "packageClasspath.kt"
        ```kotlin
        @TaskAction
        fun packageClasspath(
            @Input appClasspath: Classpath,
            @Input extraClasspath: Classpath?,
        ) {
            appClasspath.resolvedFiles.forEach {  it.copyTo(...) }
            ...
        }
        ```
    === "plugin.yaml"
        ```yaml
        tasks:
          package:
            action: !packageClasspath
              appClasspath: ${module.runtimeClasspath} #(1)!
              extraClasspath: #(2)!
                - foo:bar:1.0
                - ${pluginSettings.extraDependency}
        ```

        1.    A convenience value for the `#!yaml { dependencies: [ ${module.self} ], scope: runtime }`
        2.    Resolves arbitrary dependencies (local, Maven) in the specified scope (`runtime` by default)

### Requesting the compile classpaths of JVM and Android code

A tool that resolves types in the sources needs the classes that the code is compiled against. To get them for the JVM and
Android code of a module, main and test, use the built‑in `org.jetbrains.amper.plugins.PlatformClasspaths` configurable. With
only `from` set, it covers every compile classpath that the module has, so the same `plugin.yaml` works in modules with
different platforms. In a module with neither platform, the list of classpaths is empty.

!!! example

    === "typeChecker.kt"
        ```kotlin
        @TaskAction
        fun typeChecker(
            @Input sources: PlatformSources,
            @Input classpaths: PlatformClasspaths,
        ) {
            for (classpath in classpaths.classpaths) {
                val checkedSources = sources.sources.single {
                    it.platform == classpath.platform && it.compilation == classpath.compilation
                }
                println("${classpath.platform} ${classpath.compilation}:")
                println("  sources: ${checkedSources.sourceDirectories}")
                println("  classpath: ${classpath.resolvedFiles}")
            }
        }
        ```
    === "plugin.yaml"
        ```yaml
        tasks:
          check:
            action: !typeChecker
              sources:
                from: ${module.self}
              classpaths:
                from: ${module.self}
        ```

`PlatformClasspaths` has these properties besides `from`:

| Property       | Default                                      | Description                    |
|----------------|----------------------------------------------|--------------------------------|
| `platforms`    | `jvm` and `android`, if the module has them  | `jvm`, `android` or both.      |
| `compilations` | both                                         | `main`, `test` or both.        |

The task gets one element in `classpaths` for each platform and compilation. Its `resolvedFiles` are JARs and directories with
the classes of:

- the external dependencies;
- the modules in the project that the code depends on;
- the Android platform, for Android code;
- the main code of the module, for tests.

Requesting them compiles the modules that the classpath contains.

For Android, the whole classpath is that of the `debug` variant, libraries included. `PlatformSources` returns the folders of
all variants, so sources in a folder of another variant, such as `src@release`, may need classes that the classpath lacks.

If `platforms` names a platform that the module has no compile classpath for, the task fails.

### Requesting the merged manifests of an Android app

The manifest in an APK is merged from the manifest of the app, that of its [variant](../../product-types/android-app.md#variants)
and those of the [AAR dependencies](../../product-types/android-app.md#module-layout) of the app and of its library modules,
so it can have a permission that only a library declares. To get the merged manifest of an `android/app` module, use the
built‑in `org.jetbrains.amper.plugins.MergedManifests` configurable. With only `from` set, it covers every variant of the app,
also those that `module.yaml` adds under `variants`.

!!! example

    This [check](checks.md#create-checks) fails if a variant has a forbidden permission. A manifest requests a permission with
    `<uses-permission>`, or with `<uses-permission-sdk-23>` if only devices with API level 23 or higher need it.

    === "checkPermissions.kt"
        ```kotlin
        package com.example

        import org.jetbrains.amper.plugins.Input
        import org.jetbrains.amper.plugins.MergedManifests
        import org.jetbrains.amper.plugins.TaskAction
        import org.w3c.dom.Element
        import java.nio.file.Path
        import javax.xml.parsers.DocumentBuilderFactory

        private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"

        @TaskAction
        fun checkPermissions(@Input manifests: MergedManifests, forbidden: List<String>) {
            for (manifest in manifests.manifests) {
                val found = permissionsIn(manifest.file) intersect forbidden.toSet()
                check(found.isEmpty()) { "The variant '${manifest.variant}' has forbidden permissions: $found" }
            }
        }

        private fun permissionsIn(manifest: Path): List<String> {
            val parser = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
            val document = parser.parse(manifest.toFile())
            return listOf("uses-permission", "uses-permission-sdk-23").flatMap { tag ->
                val elements = document.getElementsByTagName(tag)
                List(elements.length) { (elements.item(it) as Element).getAttributeNS(ANDROID_NAMESPACE, "name") }
            }
        }
        ```
    === "plugin.yaml (every variant)"
        ```yaml
        tasks:
          permissions:
            action: !com.example.checkPermissions
              manifests:
                from: ${module.self}
              forbidden: [ android.permission.INTERNET ]

        checks:
          - permissions
        ```
    === "plugin.yaml (only some)"
        ```yaml
        tasks:
          permissions:
            action: !com.example.checkPermissions
              manifests:
                from: ${module.self}
                variants: [ release ]
              forbidden: [ android.permission.INTERNET ]

        checks:
          - permissions
        ```

The task gets one element in `manifests` for each variant, with the name of the variant in `variant` and the manifest, an XML
text file, in `file`. The build makes the manifests before the task runs. For that it neither compiles the code of the app nor
builds an APK.

The manifest has the permissions, components and version of the APK. The APK also has attributes that Android's packaging tool
adds, such as `android:compileSdkVersion`. They are missing in `file`.

The task fails if `variants` names a variant that the app doesn't have, or if the module in `from` isn't an `android/app`
module. The error names the task, the module and the property in `plugin.yaml`. Commands that don't need the task work.

### Requesting a module compilation result

As opposed to the `runtimeClasspath`, sometimes we want to get just the JAR that is the result of the module's compilation.
To do that we can refer to the `${module.jar}` which has the `org.jetbrains.amper.plugins.CompilationArtifact` type.

!!! example
    === "copyJar.kt"
        ```kotlin
        @TaskAction
        fun copyJar(jar: CompilationArtifact) {
            jar.artifact.copyTo(...)
        }
        ```
    === "plugin.yaml"
        ```yaml
        tasks:
          copy:
            action: !copyJar
              jar: ${module.jar} #(1)!
        ```
        
        1.    A convenience value for the `#!yaml { from: ${module.self} }`


## Run a task

If the task [contributes](#contributing-back-to-the-build) something to the build,
it probably doesn't ever need to be invoked explicitly by hand. It is invoked automatically by the build system or tooling
to ensure that generated contents are up to date.

However, there are scenarios where it is necessary to run a task manually. 
Currently, there are two use cases that we support: [checks](checks.md#create-checks) and [custom commands](custom-commands.md#create-custom-commands). 

!!! note
    There is a way to run a task manually using the `task` command using its internal mangled name. We don't recommend doing that for purposes other than debugging. 

    ```shell
    $ ./kotlin task :moduleName:taskName@pluginId
    ```

## Learn more

To see more practical examples of how to write tasks,
you are welcome to check out the [quick start guide](../quick-start.md) and our
plugin samples in the `build-sources` directory of the Kotlin project.
