---
description: An exhaustive reference of the module file format.
---
# Module file reference

## `aliases`

An alias can be used to share code, dependencies, and/or settings between a group of platforms that doesn't already 
have a name (an exclusive common ancestor) in the default hierarchy. Aliases can be used as `@platform` qualifiers in the settings.

Read more in the [Multiplatform](../user-guide/multiplatform.md#aliases) section.

Example:

```yaml
# Create an alias to share code between JVM and Android platforms.  
product:
  type: kmp/lib
  platforms: [ jvm, android, iosArm64, iosSimulatorArm64 ]

aliases:
  - jvmAndAndroid: [jvm, android]

# Dependencies for JVM and Android platforms:
dependencies@jvmAndAndroid:
  ...
```

## `apply`

The `apply` section lists the templates applied to the module.
Read more in the [Module templates](../user-guide/templates.md) section.

Use `- //<path>` to point at a template file. More on [`//`-notation](../user-guide/basics.md#path-notation).

Example:

```yaml
# Apply a `common.module-template.yaml` template to the module
product: jvm/app

apply:
  - //common.module-template.yaml
```

## `dependencies` and `test-dependencies`

The `dependencies` section defines the list of modules and libraries necessary to build the module.
Certain dependencies can also be exported as part of the module API.
Read more in the [Dependencies](../user-guide/dependencies.md) section.

The `test-dependencies` section defines the dependencies necessary to build and run tests of the module.
Read more in the [Testing](../user-guide/testing.md) section.

Supported dependency types:

| Item notation                                                       | Description                                                                                                                                                                          |
|---------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `- //<project path>`                                                | Dependency on [another module](../user-guide/dependencies.md#module-dependencies) in the codebase.                                                                                   |
| `- <groupId>:<artifactId>[:<version>[:<classifier>]][@<packaging>]` | Dependency on [a Kotlin or Java library](../user-guide/dependencies.md#external-maven-dependencies) in a Maven repository. The version, classifier, and packaging type are optional. |
| `- $<catalog.key>`                                                  | Dependency from [a dependency catalog](../user-guide/dependencies.md#library-catalogs).                                                                                              |
| `- bom: <groupId>:<artifactId>:<version>`                           | Dependency on [a BOM](../user-guide/dependencies.md#using-a-maven-bom).                                                                                                              |
| `- bom: $<catalog.key>`                                             | Dependency on [a BOM from a dependency catalog](../user-guide/dependencies.md#library-catalogs).                                                                                     |
| `- swiftPackage: ...`                                               | Dependency on a remote Swift package, only for [multiplatform modules with Apple platforms](../user-guide/dependencies.md#swiftpm-dependencies).                                     |
| `- localSwiftPackage: ...`                                          | Dependency on a local Swift package, only for [multiplatform modules with Apple platforms](../user-guide/dependencies.md#swiftpm-dependencies).                                      |

Each dependency (except BOM) has the following attributes:

| Attribute           | Default | Description                                                                                                                        |
|---------------------|---------|------------------------------------------------------------------------------------------------------------------------------------|
| `exported: boolean` | `false` | Whether a dependency should be [visible as a part of a published API](../user-guide/dependencies.md#transitivity-and-scope).       |
| `scope: enum`       | `all`   | When the dependency should be used. Read more about the [dependency scopes](../user-guide/dependencies.md#transitivity-and-scope). |

Available scopes:

| Scopes         | Description                                                                                                |
|----------------|------------------------------------------------------------------------------------------------------------|
| `all`          | The dependency is available during compilation and runtime.                                                |  
| `compile-only` | The dependency is only available during compilation. This is a 'provided' dependency in Maven terminology. |
| `runtime-only` | The dependency is not available during compilation, but available during testing and running.              |

Examples:

```yaml
# Short form for the dependency attributes
dependencies:
  - io.ktor:ktor-client-core:2.2.0                   # Kotlin or Java dependency 
  - org.postgresql:postgresql:42.3.3: runtime-only
  - //common-types: exported                         # Dependency on another module in the codebase 
  - $compose.foundation                              # Dependency from the 'compose' catalog
  - bom: io.ktor:ktor-bom:2.2.0                      # Importing BOM 
  - io.ktor:ktor-serialization-kotlinx-json          # Kotlin or Java dependency with a version resolved from BOM
```

```yaml
# Full form for the dependency attributes
dependencies:
  - io.ktor:ktor-client-core:2.2.0
  - //common-types:
      exported: true
      scope: all
  - org.postgresql:postgresql:42.3.3:
      exported: false
      scope: runtime-only
```

The `dependencies` section can also be [qualified with a platform](../user-guide/multiplatform.md#platform-qualifier):

```yaml
# Dependencies used to build the common part of the product
dependencies:
  - io.ktor:ktor-client-core:2.2.0

# Dependencies used to build the JVM part of the product
dependencies@jvm:
  - io.ktor:ktor-client-java:2.2.0
  - org.postgresql:postgresql:42.3.3: runtime-only
```

## `description`

An optional description of the module. This description supports Markdown formatting and can span multiple lines.

When writing multiline descriptions, the first line should act as a short summary that can stand on its own, like 
commit messages. Only the first line is displayed by default in `./kotlin show modules`.

This description is used by the CLI and by IDEs to show information about the module.
For libraries, it is also used as a description in published metadata by default.

## `layout`

The `layout` defines the module file structure. Valid values:

* `default`: place your files in `src`, `test`, and `resources` directories 
* `maven-like`: just like Maven (`src/main/kotlin`, `src/main/java`, `src/test/kotlin`, `src/main/resources`)

The default value is `default`.

!!! warning "The `maven-like` layout is only supported in modules with `jvm/app` or `jvm/lib` product type."

Examples:

```yaml
product: jvm/app

layout: maven-like

settings:
  # ...

```

## `mavenPlugins`

The `mavenPlugins` section enables and configures Maven plugin mojos from Maven plugins registered in the project's
`project.yaml` file. Read more in the [Maven plugins](../user-guide/advanced/maven-plugins.md) section.

!!! warning "This is a prototype that can be dropped at any time."

## `pluginInfo`

The `pluginInfo` section is only available if the `product.type` is `jvm/amper-plugin`.
It configures plugin-specific build settings.

| Attribute                 | Default                     | Description                                                                                                                                                                                     |
|---------------------------|-----------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `id: string`              | Module name                 | The ID that is used to refer to the plugin in the configuration files.                                                                                                                          |  
| ~~`description: string`~~ | `null`                      | **Deprecated**. Use the plugin module's top-level `description` instead.                                                                                                                        |  
| `settingsClass: string`   | `null` (no plugin settings) | The fully qualified name of the @Configurable-annotated interface to be used as plugin configuration. This interface can't come from a dependency, it must be declared in the source directory. |

## `plugins`

The `plugins` section enables and configures plugins registered in the project's `project.yaml` file, for this
particular module. Read more in the [Plugins](../user-guide/plugins/overview.md) section.

## `product`

The `product` section defines what should be produced out of the module.
Read more about the [product types](../user-guide/basics.md#product-type).

| Attribute              | Default               | Description                                 |
|------------------------|-----------------------|---------------------------------------------|
| `platforms: enum list` | (derived from `type`) | What platforms to generate the product for. |
| `type: enum`           | -                     | What type of product to generate.           |

Supported product types and platforms:

| Product Type       | Description                                                                              | Supported platforms                                   |
|--------------------|------------------------------------------------------------------------------------------|-------------------------------------------------------|
| `android/app`      | An Android VM application.                                                               | `android`                                             |
| `android/test`     | Tests that run on an Android device or emulator.                                         | `android`                                             |
| `ios/app`          | An iOS application.                                                                      | `iosArm64` (device)<br/>`iosSimulatorArm64` (simulator) |
| `js/app`           | A JavaScript application.                                                                | `js`                                                  |
| `jvm/amper-plugin` | A plugin for the Kotlin Toolchain (see [Plugins](../user-guide/plugins/quick-start.md)). | `jvm`                                                 |
| `jvm/app`          | A JVM application (console, desktop, server...).                                         | `jvm`                                                 |
| `jvm/lib`          | A JVM library that other modules can depend on.                                          | `jvm`                                                 |
| `kmp/lib`          | A reusable Kotlin Multiplatform library that other modules can depend on.                | any (the list must be specified explicitly)           |
| `linux/app`        | A native Linux application.                                                              | `linuxArm64`, `linuxX64`       |
| `macos/app`        | A native macOS application.                                                              | `macosArm64`<br/>~~`macosX64`~~ (deprecated)          |
| `wasm-js/app`      | A Wasm (JS) application.                                                                 | `wasmJs`                                              |
| `wasm-wasi/app`    | A Wasm (WASI) application.                                                               | `wasmWasi`                                            |
| `windows/app`      | A native Windows application.                                                            | `mingwX64`                                            |

Check the list of all [Kotlin Multiplatform targets](https://kotlinlang.org/docs/native-target-support.html) and the
level of their support.

!!! info "Apple Intel is being phased out" 

    The `iosX64` (Intel iOS simulator) platform is not available for `ios/app`, only for `kmp/lib`.
    This platform will eventually be phased out (even though it's not deprecated yet), and Compose libraries already
    don't support it.
    
    The `macosX64` platform (Intel macs) is deprecated since Kotlin 2.3.20.

Examples:

```yaml title="Short form"
# Defaults to all supported platforms for the corresponding target
product: linux/app
```

```yaml title="Full form, explicitly specified platforms"
product:
  type: linux/app
  platforms: [ linuxX64, linuxArm64 ]
```

```yaml title="Multiplatform Library for JVM and Android platforms"
product:
  type: kmp/lib
  platforms: [ jvm, android ]
```

## `repositories`

The `repositories` section defines the list of repositories used to look up and download the module dependencies.
Read more about [Managing Maven repositories](../user-guide/dependencies.md#managing-maven-repositories).

| Attribute              | Default          | Description                                              | 
|------------------------|------------------|----------------------------------------------------------|
| `credentials: object?` | `null`           | Credentials to connect to this repository (if needed).   |
| `id: string`           | (set from `url`) | The ID of the repository, used to reference it.          |
| `publish: boolean`     | `false`          | Whether this repository can be used to publish artifacts. |
| `resolve: boolean`     | `true`           | Whether this repository can be used to resolve artifacts. |
| `url: string`          | -                | The URL of the repository.                               |

Credentials support username/password authentication and have the following attributes:

| Attribute             | Description                                                                                       |
|-----------------------|---------------------------------------------------------------------------------------------------|
| `file: path`          | A relative path to a file with the credentials, in the Java properties format.                    |
| `passwordKey: string` | A key in the file that holds the password.                                                        |
| `usernameKey: string` | A key in the file that holds the username.                                                        |

Examples:

```yaml title="Short form"
repositories:
  - https://repo.spring.io/ui/native/release #(1)!
  - https://jitpack.io
```

1. When using just a string, it is used as the `url` of the repository (and the `id` defaults to the url)

```yaml title="Full form"
repositories:
  - url: https://repo.spring.io/ui/native/release
  - id: jitpack
    url: https://jitpack.io
```

```yaml title="Specifying credentials"
repositories:
  - url: https://my.private.repository/
    credentials:
      file: ./local.properties
      usernameKey: my.private.repository.username
      passwordKey: my.private.repository.password  
```

```yaml title="Using the local Maven repository"
repositories:
  - mavenLocal # special URL that points to ~/.m2/repository
```

## `settings` and `test-settings`

The `settings` section configures the toolchains used in the build process.
A setting can take its version
[from a catalog](../user-guide/dependencies.md#versions-from-a-catalog-in-settings), with
`$<catalog-name>.versions.<key>` as its value.

The `test-settings` section controls building and running the module tests.
Read more in the [Testing](../user-guide/testing.md) section.

### `settings.android`

`settings.android` configures the Android toolchain and platform.

| Attribute                     | Default                 | Description                                                                                                                                                                                                                                     |
|-------------------------------|-------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `applicationId: string`       | (app: none, required; `android/test`: `namespace`) |The ID for the application on a device and in the Google Play Store. It must not change across publications of the same application, choose wisely. If you need to change the package name for the generated `R` and `BuildConfig` classes, leave the `applicationId` untouched, and set the `namespace` explicitly. [Read more](https://developer.android.com/build/configure-app-module#set-application-id). |
| `namespace: string`           | (app: `applicationId`; lib: derived from `group` and `artifactId`, or generated without a `group`; `android/test`: `applicationId` if set, otherwise as for a lib) | A Kotlin or Java package name for the generated `R` and `BuildConfig` classes. For applications, defaults to the `applicationId`. [Read more](https://developer.android.com/build/configure-app-module#set-namespace).                                                                         |
| `compileSdk: object \| int`   | 37                      | The Android SDK version to compile the code against. The code can use only the Android APIs up to that API level. [Read more](https://developer.android.com/guide/topics/manifest/uses-sdk-element#ApiLevels). |
| `targetSdk: int`              | (set from `compileSdk`) | The target API level for the application. [Read more](https://developer.android.com/guide/topics/manifest/uses-sdk-element.html).                                                                                                               |
| `minSdk: int`                 | 24                      | Minimum API level needed to run the application. [Read more](https://developer.android.com/guide/topics/manifest/uses-sdk-element.html).                                                                                                        |
| `signing: object`             |                         | Android signing settings. [Read more](https://developer.android.com/studio/publish/app-signing).                                                                                                                                                |
| `versionCode: int`            | 1                       | Version code. A plugin can [set it](../user-guide/plugins/topics/tasks.md#setting-the-version-of-an-app). [Read more](https://developer.android.com/studio/publish/versioning).                                                                 |
| `versionName: string`         | `unspecified`           | Version name. A plugin can [set it](../user-guide/plugins/topics/tasks.md#setting-the-version-of-an-app). [Read more](https://developer.android.com/studio/publish/versioning).                                                                 |
| `resourcePackaging: object`   | (empty)                 | Configure how duplicate Java resources from dependencies are packaged in an Android app. See [Resolving duplicate Java resources](../user-guide/product-types/android-app.md#resolving-duplicate-java-resources).                               |
| `abiFilters: string list`     | (all ABIs)              | The Android ABIs to package native libraries for. When unset, all ABIs are packaged. See [Filtering native library ABIs](../user-guide/product-types/android-app.md#filtering-native-library-abis). |
| `parcelize: object \| string` | (disabled)              | Configure [Parcelize](https://developer.android.com/kotlin/parcelize).                                                                                                                                                                          |
| `desugaring: object \| string` | (disabled)            | Configure [core library desugaring](https://developer.android.com/studio/write/java8-support) to use Java 8+ APIs, such as `java.time`, on older Android versions.                                                                              |
| `deviceTests: object`         |                         | Configure how [device tests](#settingsandroiddevicetests) run. |
| `lint: object`                |                         | Configure how [Android Lint](../user-guide/product-types/android-app.md#checking-with-android-lint) checks the module.                                                                                                                          |
| `buildToolsVersion: string`   | 37.0.0                  | Version of [SDK Build Tools](https://developer.android.com/tools/releases/build-tools) to use.                                                                                                                                                  |

#### `settings.android.compileSdk`

`settings.android.compileSdk` configures the Android SDK version used to compile the module. Use an API level directly as a shorthand, or use an object to configure the API level, minor API level, and SDK extension level.

| Attribute            | Default | Description                                                                                                                 |
|----------------------|---------|-----------------------------------------------------------------------------------------------------------------------------|
| `apiLevel: int`      | 37      | The Android API level to compile the project against.                                                                       |
| `minorApiLevel: int` | 2       | Minor API level of the Android API. If you set `apiLevel`, the default is 0.                                                |
| `sdkExtension: int?` | `null`  | Android SDK extension level to compile the project against. [Read more](https://developer.android.com/guide/sdk-extensions) |

```yaml title="Shorthand"
settings:
  android:
    compileSdk: 37
```

```yaml title="Full form"
settings:
  android:
    compileSdk:
      apiLevel: 37
      minorApiLevel: 1
      sdkExtension: 2
```

#### `settings.android.resourcePackaging`

`settings.android.resourcePackaging` configures how Java resources from dependencies are packaged in an Android app.
Use it if the build fails with an error such as `2 files found with path '...'`.

| Attribute                 | Default | Description                                                                                       |
|---------------------------|---------|---------------------------------------------------------------------------------------------------|
| `excludes: string list`   | `[]`    | Glob patterns matching Java resources that should not be packaged in the APK.                     |
| `merges: string list`     | `[]`    | Glob patterns matching Java resources whose contents should be concatenated into one APK entry.   |
| `pickFirsts: string list` | `[]`    | Glob patterns matching Java resources for which only the first occurrence should be packaged.     |

```yaml title="Excluding a duplicated Java resource"
settings:
  android:
    resourcePackaging:
      excludes:
        - META-INF/versions/9/OSGI-INF/MANIFEST.MF
```

#### `settings.android.parcelize`

`settings.android.parcelize` configures [Parcelize](https://developer.android.com/kotlin/parcelize) for the Android
platform in the module. The value can be the simple `enabled` string, or an object with the following attributes:

| Attribute                            | Default | Description                                                                                                                                                                                                                                                                                                                                                                |
|--------------------------------------|---------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `enabled: boolean`                   | `false` | Whether to enable [Parcelize](https://developer.android.com/kotlin/parcelize). When enabled, an implementation of the `Parcelable` interface is automatically generated for classes annotated with `@Parcelize`.                                                                                                                                                           |
| `additionalAnnotations: string list` | `[]`    | The full-qualified names of additional annotations that should be considered as `@Parcelize`. This is useful if you need to annotate classes in common code shared between different platforms, where the real `@Parcelize` annotation is not available. In that case, create your own common annotation and add its fully-qualified name so that Parcelize recognizes it. |

```yaml title="Short form"
# Enables Parcelize to process @Parcelize-annotated classes
settings:
  android:
    parcelize: enabled
```

```yaml title="Custom annotation"
# Configures Parcelize to process a custom @com.example.MyCommonParcelize annotation
settings:
  android:
    parcelize:
      enabled: true
      additionalAnnotations: [ com.example.MyCommonParcelize ]
```

#### `settings.android.desugaring`

`settings.android.desugaring` configures [core library desugaring](https://developer.android.com/studio/write/java8-support),
which makes Java 8+ APIs, such as `java.time`, available on older Android versions. In libraries, enabling it also
declares this requirement for the applications that consume the library. The value can be the simple `enabled`
string, or an object with the following attributes:

| Attribute            | Default | Description |
|----------------------|---------|-------------|
| `enabled: boolean`   | `false` | Whether to enable core library desugaring. When enabled, Java 8+ APIs, such as `java.time`, can be used on Android versions that don't support them natively. |
| `library: string`    | `com.android.tools:desugar_jdk_libs:2.1.5` | The [desugar_jdk_libs](https://github.com/google/desugar_jdk_libs) library that provides implementations of the desugared APIs, as `groupId:artifactId[:version]` Maven coordinates or a catalog reference. The version is optional and defaults to the version shown in the Default column. See below for choosing the artifact and the version. |

**Choosing the `library`.** The artifact selects the set of the desugared APIs: the default `desugar_jdk_libs`
covers the commonly used ones, such as `java.time`, `desugar_jdk_libs_nio` extends it with `java.nio` APIs,
and `desugar_jdk_libs_minimal` includes the smallest set. The version can be omitted to use the default one.
[Read more](https://d.android.com/r/tools/api-desugaring-flavors).

The version determines which Java APIs are available on older Android devices:
newer releases of [desugar_jdk_libs](https://github.com/google/desugar_jdk_libs/blob/master/CHANGELOG.md)
include more of them. See also the [list of desugared APIs](https://developer.android.com/studio/write/java8-support-table).

* The **default version** is compatible with the D8 compiler that the toolchain uses and is a good choice in
  most cases.
* A **newer version** includes all APIs from the older releases. The build doesn't check whether a dependency
  needs one.
* An **older version** is never required, includes fewer APIs, and makes sense only as a deliberate choice,
  such as a library keeping the requirement for its consumers low.

In libraries, the chosen library coordinates are also declared to the applications that consume the
library, so keeping the defaults is friendly to them as well.

```yaml title="Short form"
# Enables core library desugaring
settings:
  android:
    desugaring: enabled
```

```yaml title="Full form"
# Enables core library desugaring with a specific desugar_jdk_libs artifact and version
settings:
  android:
    desugaring:
      enabled: true
      library: com.android.tools:desugar_jdk_libs_nio:2.0.3
```

#### `settings.android.deviceTests`

`settings.android.deviceTests` configures how the tests of an `android/test` module run.
Read more in the [Android device tests](../user-guide/product-types/android-test.md) guide.

| Attribute                 | Default                                     | Description |
|---------------------------|---------------------------------------------|-------------|
| `insideApp: boolean`      | `false`                                     | Whether the tests run in the process of the application in `testedApp`, where they can use its classes, `internal` ones included. Only the variants with the build type `debug` can be tested this way. |
| `runner: string`          | `androidx.test.runner.AndroidJUnitRunner`   | The full name of the instrumentation class that runs the tests. |
| `processPerTest: boolean` | `false`                                     | Whether each test runs in a process of its own. The data of the tested application and of the test APK is deleted before each test. |

```yaml
product: android/test
testedApp: ../app

settings:
  android:
    deviceTests:
      insideApp: true
      runner: com.example.greeter.tests.GreeterTestRunner
      processPerTest: true
```

#### `settings.android.lint`

`settings.android.lint` configures [Android Lint](../user-guide/product-types/android-app.md#checking-with-android-lint).
Paths are relative to the file that contains them, which can be a template.

| Attribute                   | Default  | Description |
|-----------------------------|----------|-------------|
| `version: string`           | `32.5.3` | The version of Lint. Lint 32.x.y belongs to Android Gradle Plugin 9.x.y. |
| `config: path`              | (none)   | The [`lint.xml`](https://developer.android.com/studio/write/lint#pref) to use. It must exist. Without it, Lint uses each `lint.xml` in the module folder and above it, and the nearest one wins. With it, Lint uses those only if the module folder has one, which then wins over `config`. A `lint.xml` in a source folder, or in a folder such as `res/layout`, always applies to the files there, and wins over the others. |
| `baseline: path`            | (none)   | The file with the known problems, which Lint doesn't report again. If it doesn't exist, the check writes it and fails. |
| `warningsAsErrors: boolean` | `false`  | Whether to report warnings as errors. A severity set in a `lint.xml` wins over it. |
| `disable: string list`      | `[]`     | The IDs of the issues that Lint doesn't check, such as `ChromeOsAbiSupport`. It wins over every `lint.xml`. |

#### `settings.android.signing`

`settings.android.signing` configures signing of Android apps [Read more](https://developer.android.com/studio/publish/app-signing)


| Attribute              | Default                                     | Description                                                                                            |
|------------------------|---------------------------------------------|--------------------------------------------------------------------------------------------------------|
| `enabled: boolean`     | `false`, or `true` if `environment` is set  | Whether signing is enabled. An explicit `false` turns it off, even if `environment` is set. [Read more](https://developer.android.com/studio/publish/app-signing). |
| `propertiesFile: path` | `./keystore.properties`                     | Location of properties file. [Read more](https://developer.android.com/studio/publish/app-signing).    |
| `environment: object`  | `null`                                      | The names of the environment variables that hold the key. Can't be combined with `propertiesFile`. See [Signing with a key from environment variables](../user-guide/product-types/android-app.md#signing-with-a-key-from-environment-variables). |

`settings.android.signing.environment` names one environment variable for each of these values. All four names are
required:

| Attribute               | Description                                                                                           |
|-------------------------|-------------------------------------------------------------------------------------------------------|
| `storeFile: string`     | The variable with the path of the keystore. A relative path is resolved from the module directory.    |
| `storePassword: string` | The variable with the password of the keystore.                                                       |
| `keyAlias: string`      | The variable with the alias of the key in the keystore.                                               |
| `keyPassword: string`   | The variable with the password of the key.                                                            |

### `settings.compose`

`settings.compose` configures the [Compose Multiplatform](https://www.jetbrains.com/lp/compose-multiplatform/)
framework. Read more about [Compose configuration](../user-guide/builtin-tech/compose-multiplatform.md).

| Attribute              | Default  | Description                                                    |
|------------------------|----------|----------------------------------------------------------------|
| `enabled: boolean`     | `false`  | Enable Compose runtime, dependencies and the compiler plugins. |
| `version: string`      | `1.13.0` | The Compose plugin version to use.                             |
| `resources: object`    |          | Compose Resources settings.                                    |
| `experimental: object` |          | Experimental Compose settings.                                 |

`settings.compose.resources` configures Compose Resources settings.

| Attribute                   | Default | Description                                                                                                                                                                            |
|-----------------------------|---------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `packageName: string`       | `""`    | A unique identifier for the resources in the current module. Used as package for the generated Res class and for isolating resources in the final artifact.                            |
| `exposedAccessors: boolean` | `false` | Whether the generated resources accessors should be exposed to other modules (public) or internal.                                                                                     |
| `nameOfResClass: string`    | `"Res"` | The name of the Kotlin object on which all the resource accessors are generated. `Res` by default. Can be customized to avoid name clashes when using resources from multiple modules. |

`settings.compose.experimental` configures experimental Compose features.

| Attribute           | Default | Description                               |
|---------------------|---------|-------------------------------------------|
| `hotReload: object` |         | Experimental Compose hot-reload settings. |

`settings.compose.experimental.hotReload` configures experimental hot reload (JVM only).

| Attribute         | Default | Description                                      |
|-------------------|---------|--------------------------------------------------|
| `version: string` | `1.3.0` | The Compose Hot Reload toolchain version to use. |

Examples:

```yaml title="Short form"
settings:
  compose: enabled
```

```yaml title="Full form"
settings:
  compose:
    enabled: true
    version: 1.12.2
```

```yaml title="Full form with resources configuration"
settings:
  compose:
    enabled: true
    version: 1.12.2
    resources:
      packageName: "com.example.myapp.resources"
      exposedAccessors: true
```

### `settings.java`

`settings.java` configures the Java language and the compiler.

| Attribute                       | Default | Description                                            |
|---------------------------------|---------|--------------------------------------------------------|
| `annotationProcessing: object`  |         | Java annotation processing settings                    |
| `compileIncrementally: boolean` | `false` | Enables incremental compilation for Java sources       |
| `freeCompilerArgs: string list` | `[]`    | Pass any compiler option directly to the Java compiler |

#### `settings.java.annotationProcessing`

`settings.java.annotationProcessing` configures Java annotation processing.

| Attribute               | Default | Description                                                                                                                    |
|-------------------------|---------|--------------------------------------------------------------------------------------------------------------------------------|
| `processorOptions: map` | `{}`    | Options to pass to annotation processors                                                                                       |
| `processors: list`      | `[]`    | The list of annotation processors to use. Each item can be a path to a local module, a catalog reference, or maven coordinates |

Examples:

```yaml
settings:
  java:
    annotationProcessing:
      processors:
        - org.mapstruct:mapstruct-processor:1.6.3
```

```yaml title="Passing processor options"
settings:
  java:
    annotationProcessing:
      processors:
        - $libs.auto.service # using catalog reference
      processorOptions:
        debug: true
```

### `settings.junit`

`settings.junit` configures the JUnit test runner on the JVM and Android platforms. Read more
about [testing support](../user-guide/testing.md).

By default, JUnit 5 is used.

| Value     | Description                                                        |
|-----------|--------------------------------------------------------------------|
| `junit-5` | JUnit 5 dependencies and the test runner are configured (default). |
| `junit-4` | JUnit 4 dependencies and the test runner are configured.           |
| `none`    | JUnit is not automatically configured.                             |

### `settings.jvm`

`settings.jvm` configures the JVM platform-specific settings.

| Attribute                      | Default                                                 | Description                                                                                                                                                                                                                                                                                                                                                                                                                                                    |
|--------------------------------|---------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `desktopApp: object`           | (none)                                                  | (Only for `jvm/app` [product type](../user-guide/basics.md#product-type), an error in others) Describes the desktop application to package as a DMG. Without it, no DMG is made. See [`settings.jvm.desktopApp`](#settingsjvmdesktopapp).                                                                                                                                                                                                                       |
| `jdk: object`                  |                                                         | Defines requirements for the JDK to use. These requirements are used to validate `JAVA_HOME` or to provision a matching JDK automatically. See details below and the [JDK provisioning](../user-guide/advanced/jdk-provisioning.md) page.                                                                                                                                                                                                                      |
| `mainClass: string`            | [auto-detected](../user-guide/product-types/jvm-app.md) | (Only for `jvm/app` [product type](../user-guide/basics.md#product-type)) The fully-qualified name of the class used to run the application.                                                                                                                                                                                                                                                                                                                   |
| `release: enum`                | (set from `jdk.version`)                                | The minimum JVM release version that the code should be compatible with. This enforces compatibility on 3 levels. First, it is used as the target version for the bytecode generated from Kotlin and Java sources. Second, it limits the Java platform APIs available to Kotlin and Java sources. Third, it limits the Java language constructs in Java sources. If this is set to null, these constraints are not applied and the compiler defaults are used. |
| `runtimeClasspathMode: enum`   | `jars`                                                  | How the runtime classpath is constructed: `jars` (default) builds local module dependencies as jars; `classes` uses compiled classes for local modules on the runtime classpath.                                                                                                                                                                                                                                                                               |
| `storeParameterNames: boolean` | `false`                                                 | Enables storing formal parameter names of constructors and methods in the generated class files. These can later be accessed using reflection.                                                                                                                                                                                                                                                                                                                 |

#### `settings.jvm.desktopApp`

`settings.jvm.desktopApp` describes a desktop application, which `kotlin package` makes into a DMG on a Mac.

| Attribute                 | Default              | Description |
|---------------------------|----------------------|-------------|
| `name: string`            | (name of the module) | The name of the application and of its file. It can't be blank, `.` or `..`, or contain `/`, `:` or control characters. |
| `version: string`         | `1.0.0`              | The version of the application: one to three whole numbers separated by dots, the first at least 1. A plugin can [set it](../user-guide/plugins/topics/tasks.md#setting-the-version-of-an-app). |
| `jvmArgs: string list`    | `[]`                 | The arguments that the packaged application passes to its JVM. `kotlin run` doesn't use them. |
| `jdkModules: string list` | `[]`                 | The JDK modules to include in the Java runtime of the application, in addition to `java.base`, `java.desktop`, `java.logging`, `jdk.crypto.ec` and the modules that the included ones require. |
| `appResources: path`      | (none)               | The folder with extra files for the application, relative to the module's folder. It must exist. See [App resources](../user-guide/product-types/jvm-app.md#app-resources) for its layout. |
| `macos: object`           |                      | Settings that only apply to the macOS application. |

`settings.jvm.desktopApp.macos` configures the macOS application.

| Attribute          | Default          | Description |
|--------------------|------------------|-------------|
| `bundleId: string` | (none; required) | The unique identifier of the application on macOS. It has one or more parts separated by dots, each made of the letters `a` to `z`, lowercase or uppercase, digits and hyphens. |
| `icon: path`       | (icon of Java)   | The `.icns` file with the icon of the application, relative to the module's folder. It must exist. |

!!! example "See an example in the [DMG for macOS section](../user-guide/product-types/jvm-app.md#dmg-for-macos)."

#### `settings.jvm.jdk`

Configures how the Kotlin Toolchain selects or provisions a JDK for the module. If `JAVA_HOME` points to a suitable JDK, Kotlin Toolchain can use it; otherwise it can download a matching JDK and cache it. See the [JDK provisioning](../user-guide/advanced/jdk-provisioning.md) page for a deep dive.

| Property               | Type        | Default                                    | Description                                                                                                                                                      |
|------------------------|-------------|--------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `version`              | int         | Kotlin Toolchain default JDK major version | Major JDK version to use, at least 17 (e.g., 17, 21, 25). Kotlin Toolchain prefers the latest update in that line.                                               |
| `distributions`        | list<enum>? | `null`                                     | Allow‑list of acceptable JDK distributions (vendors). If `null`, any JDK is acceptable, but an Oracle GraalVM in `JAVA_HOME` needs its license acknowledged.     |
| `selectionMode`        | enum        | `auto`                                     | Strategy for choosing between `JAVA_HOME` and provisioning: `auto` \| `alwaysProvision`  \| `javaHome`.                                                          |
| `acknowledgedLicenses` | list<enum>  | `[]`                                       | Distributions whose commercial license you acknowledge. Required for `oracleGraalVM` if `distributions` lists it, and to use one from `JAVA_HOME`.               |

Supported values for `distributions` and `acknowledgedLicenses`:

- `temurin` (Eclipse Temurin, a.k.a. Adoptium)
- `zulu` (Azul Zulu)
- `corretto` (Amazon Corretto)
- `jetbrains` (JetBrains Runtime)
- `oracleOpenJdk` (Oracle OpenJDK)
- `microsoft` (Microsoft)
- `dragonwell` (Alibaba Dragonwell)
- `liberica` (BellSoft Liberica)
- `sapMachine` (SapMachine)
- `semeru` (IBM Semeru Open Edition)
- `graalVM` (GraalVM Community Edition)
- `oracleGraalVM` (Oracle GraalVM; requires license)

Values for `selectionMode`:

- `auto` (default) — use `JAVA_HOME` if it matches the criteria; otherwise provision a JDK.
- `alwaysProvision` — ignore `JAVA_HOME` and always provision a matching JDK (download or reuse cached one).
- `javaHome` — require `JAVA_HOME` to match the criteria; fail if it does not. Provisioning is disabled.

!!! example "See examples in the [JDK provisioning section](../user-guide/advanced/jdk-provisioning.md#examples)."

#### `settings.jvm.test`

`settings.jvm.test` configures the test settings on the JVM and Android platforms.
Read more about [testing support](../user-guide/testing.md).

| Value                          | Default | Description                                   |
|--------------------------------|---------|-----------------------------------------------|
| `junitPlatformVersion: string` | 6.1.3   | The JUnit platform version used to run tests. |
| `extraEnvironment: map`        | `{}`    | Environment variables for the test process.   |
| `freeJvmArgs: string list`     | `[]`    | Free JVM arguments for the test process.      |
| `systemProperties: map`        | `{}`    | JVM system properties for the test process.   |

### `settings.kotlin`

`settings.kotlin` configures the Kotlin language and the compiler.

| Attribute                        | Default                       | Description                                                                                                                                                                       |
|----------------------------------|-------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `version: string`                | 2.5.0                         | The version of the Kotlin compiler and stdlib to use.                                                                                                                             |
| `allOpen: object`                |                               | Configure the [Kotlin all-open compiler plugin](https://kotlinlang.org/docs/all-open-plugin.html).                                                                                |
| `allWarningsAsErrors: boolean`   | `false`                       | Turn any warnings into a compilation error.                                                                                                                                       |
| `apiVersion: enum`               | (set from `languageVersion`)  | Allow using declarations only from the specified version of Kotlin bundled libraries.                                                                                             |
| `compileIncrementally: boolean`  | (enabled for Kotlin >= 2.4.0) | Whether Kotlin code should be compiled incrementally (only recompile what's necessary depending on the changes). For [native targets](https://kotlinlang.org/docs/native-target-support.html), this enables the Kotlin/Native compiler caches, which also make linking significantly faster by reusing the compiled native code of external dependencies across builds. Note that it currently only affects the linking of native binaries (compilation to klibs is always done as a whole), and only debug (non-optimized) binaries for targets whose compiler supports caching. Can be set per platform, for example under `settings@native`. |
| `compilerPlugins: object list`   | `[]`                          | Configure third-party Kotlin compiler plugins.                                                                                                                                    |
| `dataframe: object \| enum`      |                               | Configure the [Kotlin DataFrame compiler plugin](https://kotlin.github.io/dataframe/home.html).                                                                                   |
| `debug: boolean`                 | (enabled in debug variants)   | (Only for [native targets](https://kotlinlang.org/docs/native-target-support.html)) Enable emitting debug information.                                                            |
| `explicitApi: enum`              | `disable`                     | Enforce the [explicit API mode](https://kotlinlang.org/docs/whatsnew14.html#explicit-api-mode-for-library-authors) (`strict`, `warning`, or `disable`). Ignored for test sources. |
| `freeCompilerArgs: string list`  | `[]`                          | Pass any [compiler option](https://kotlinlang.org/docs/compiler-reference.html#compiler-options) directly.                                                                        |
| `jsPlainObjects: object \| enum` |                               | Enable the Kotlin JS-plain-objects compiler plugin.                                                                                                                               |
| `ksp: object`                    |                               | Configure [Kotlin Symbol Processing](../user-guide/builtin-tech/ksp/index.md).                                                                                                              |
| `languageVersion: enum`          | (major.minor from `version`)  | Provide source compatibility with the specified version of Kotlin.                                                                                                                |
| `linkerOptions: string list`     | `[]`                          | (Only for [native targets](https://kotlinlang.org/docs/native-target-support.html)) Additional arguments to pass to the linker during binary building.                            |
| `noArg: object`                  |                               | Configure the [Kotlin no-arg compiler plugin](https://kotlinlang.org/docs/no-arg-plugin.html).                                                                                    |
| `optIns: string list`            | `[]`                          | Enable usages of API that [requires opt-in](https://kotlinlang.org/docs/opt-in-requirements.html) with a requirement annotation with the given fully qualified name.              |
| `optimization: boolean`          | (enabled in release variants) | (Only for [native targets](https://kotlinlang.org/docs/native-target-support.html)) Enable compilation optimizations and produce a binary with better runtime performance.        |
| `powerAssert: object \| enum`    |                               | Configure the [Kotlin power-assert compiler plugin](https://kotlinlang.org/docs/power-assert.html).                                                                               |
| `progressiveMode: boolean`       | `false`                       | Enable the [progressive mode for the compiler](https://kotlinlang.org/docs/compiler-reference.html#progressive).                                                                  |
| `rpc: object \| enum`            |                               | Configure the [kotlinx.rpc compiler plugin](https://kotlin.github.io/kotlinx-rpc/).                                                                                               |
| `serialization: object \| enum`  |                               | Configure [Kotlin serialization](https://github.com/Kotlin/kotlinx.serialization).                                                                                                |
| `suppressWarnings: boolean`      | `false`                       | Suppress the compiler from displaying warnings during compilation.                                                                                                                |
| `verbose: boolean`               | `false`                       | Enable verbose logging output which includes details of the compilation process.                                                                                                  |

Examples:

```yaml title="Set Kotlin language version and opt-ins"
settings:
  kotlin:
    languageVersion: 2.3
    optIns: [ kotlin.io.path.ExperimentalPathApi ]
```

#### `settings.kotlin.allOpen`

`settings.kotlin.allOpen` configures the [Kotlin all-open compiler plugin](https://kotlinlang.org/docs/all-open-plugin.html),
which makes classes annotated with specific annotations open automatically without the explicit `open` keyword.

| Attribute                  | Default | Description                                                                                                    |
|----------------------------|---------|----------------------------------------------------------------------------------------------------------------|
| `enabled: boolean`         | `false` | Enable the Kotlin all-open compiler plugin                                                                     |  
| `annotations: string list` | `[]`    | List of annotations that trigger open class/method generation                                                  |  
| `presets: enum list`       | `[]`    | Predefined sets of annotations for common frameworks (available presets: `spring`, `micronaut`, and `quarkus`) |  

Examples:

```yaml title="All-open with custom annotations"
settings:
  kotlin:
    allOpen:
      enabled: true
      annotations: [ com.example.MyOpen, com.example.MyFramework.Open ]
```

```yaml title="All-open with Spring preset"
settings:
  kotlin:
    allOpen:
      enabled: true
      presets: [ spring ]
```

#### `settings.kotlin.compilerPlugins`

`settings.kotlin.compilerPlugins` allows adding 
[third-party compiler plugins](../user-guide/advanced/kotlin-compiler-plugins.md#third-party-compiler-plugins) to your 
compilation.

| Attribute                      |      | Description                                                                                                                                                                                                                                                                                                                             |
|:-------------------------------|------|:----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `id: string`                   |      | The ID of this compiler plugin, used to pass options. It is defined by the `pluginId` property in the `CommandLineProcessor` implementation of the plugin. If the plugin is also implemented as a Gradle plugin, its ID can also be found in `getCompilerPluginId()` in the corresponding `KotlinCompilerPluginSupportPlugin` subclass. |
| `dependency: string`           |      | The compiler plugin dependency, in the form of `groupId:artifactId:version` Maven coordinates, or a catalog reference.                                                                                                                                                                                                                  |
| `options: map<string, string>` | `{}` | The options to pass to this compiler plugin, as a key-value map.                                                                                                                                                                                                                                                                        |

Check the [third-party compiler plugins](../user-guide/advanced/kotlin-compiler-plugins.md#third-party-compiler-plugins)
section for more information and examples.

#### `settings.kotlin.dataframe`

`settings.kotlin.dataframe` configures the [Kotlin DataFrame](https://kotlin.github.io/dataframe/home.html) compiler
plugin.

| Attribute          | Default      | Description                                        |
|--------------------|--------------|----------------------------------------------------|
| `enabled: boolean` | `false`      | Enable the Kotlin DataFrame compiler plugin        |  
| `version: string`  | `1.0.0-rc02` | The version of the Kotlin DataFrame library to use |  

#### `settings.kotlin.jsPlainObjects`

`settings.kotlin.jsPlainObjects` configures the [JS plain objects compiler plugin](https://kotlinlang.org/docs/js-plain-objects.html),
which lets you create and copy plain JS objects in a type-safe way.

| Attribute                     | Default | Description                                        |
|-------------------------------|---------|----------------------------------------------------|
| `enabled: boolean`            | `false` | Enable the Kotlin JS plain objects compiler plugin |  

Check the dedicated [JS plain objects](../user-guide/advanced/kotlin-compiler-plugins.md#js-plain-objects) section for 
more information.

#### `settings.kotlin.noArg`

`settings.kotlin.noArg` configures the [Kotlin no-arg compiler plugin](https://kotlinlang.org/docs/no-arg-plugin.html),
which generates no-arg constructors for classes with specific annotations.

| Attribute                     | Default | Description                                                                             |
|-------------------------------|---------|-----------------------------------------------------------------------------------------|
| `enabled: boolean`            | `false` | Enable the Kotlin no-arg compiler plugin                                                |  
| `annotations: string list`    | `[]`    | List of annotations that trigger no-arg constructor generation                          |  
| `invokeInitializers: boolean` | `false` | Whether to call initializers in the synthesized constructor                             |  
| `presets: enum list`          | `[]`    | Predefined sets of annotations (currently only `jpa` preset for JPA entity annotations) |  

Examples:

```yaml title="No-arg with JPA preset"
# Enable no-arg for JPA entities
settings:
  kotlin:
    noArg:
      enabled: true
      presets: [ jpa ]
```

```yaml title="No-arg with custom annotations"
settings:
  kotlin:
    noArg:
      enabled: true
      annotations: [ com.example.NoArg ]
      invokeInitializers: true
```

#### `settings.kotlin.ksp`

`settings.kotlin.ksp` configures the [Kotlin Symbol Processing mechanism](../user-guide/builtin-tech/ksp/index.md),
which allows processing Kotlin source code with custom processors (usually to generate extra code).

| Attribute                               | Default | Description                                                                                                              |
|-----------------------------------------|---------|--------------------------------------------------------------------------------------------------------------------------|
| `version: string`                       | `2.3.14` | The version of KSP to use                                                                                               |  
| `processors: string list`               | `[]`    | The list of KSP processors to use. Each item can be a path to a local module, a catalog reference, or maven coordinates. |  
| `processorOptions: map<string, string>` | `{}`    | Some options to pass to KSP processors. Refer to each processor documentation for details.                               |  

#### `settings.kotlin.powerAssert`

`settings.kotlin.powerAssert` configures the [Kotlin power-assert compiler plugin](https://kotlinlang.org/docs/power-assert.html),
which enriches assertion failure messages with intermediate values.

| Attribute                 | Default           | Description                                                                                                                                             |
|---------------------------|-------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------|
| `enabled: boolean`        | `false`           | Enable the Kotlin power-assert compiler plugin                                                                                                          |  
| `functions: string list`  | `[kotlin.assert]` | A list of fully-qualified function names that the Power-assert plugin should transform. If not specified, only `kotlin.assert()` calls are transformed. |  

#### `settings.kotlin.rpc`

`settings.kotlin.rpc` configures the [kotlinx.rpc compiler plugin](https://kotlin.github.io/kotlinx-rpc/).

| Attribute                              | Default  | Description                                                                                                                                              |
|----------------------------------------|----------|--------------------------------------------------------------------------------------------------------------------------------------------------------|
| `enabled: boolean`                     | `false`  | Enable the kotlinx.rpc compiler plugin                                                                                                                   |  
| `applyBom: boolean`                    | `true`   | Apply the kotlinx.rpc BOM to enforce dependency version alignment                                                                                        |  
| `version: string`                      | `0.10.4` | The version of kotlinx.rpc to use                                                                                                                        |  
| `annotationTypeSafetyEnabled: boolean` | `true`   | Controls `@Rpc` annotation type-safety compile-time checkers. Disabling is considered unsafe and is only needed when type-safety analysis fails on valid code. |  

#### `settings.kotlin.serialization`

`settings.kotlin.serialization` configures [Kotlin serialization](https://github.com/Kotlin/kotlinx.serialization).
The value can be the simple `enabled` string, or an object with the following attributes:

| Attribute          | Default  | Description                                                                                                                                                                           |
|--------------------|----------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `enabled: boolean` | `false`  | Enable the `@Serializable` annotation processing, and add the core serialization library. When enabled, a built-in catalog for kotlinx.serialization format dependencies is provided. |
| `version: string`  | `1.13.0` | The version to use for the core serialization library and the serialization formats.                                                                                                  |

!!! warning

    The `serialization: json` shortcut and the `serialization.format` property are deprecated.
    Use `serialization: enabled` with catalog dependencies instead.

Examples:

```yaml title="Short form with the JSON format"
settings:
  kotlin:
    serialization: enabled

dependencies:
  - $kotlin.serialization.json
```

```yaml title="Multiple formats"
settings:
  kotlin:
    serialization: enabled

dependencies:
  - $kotlin.serialization.json
  - $kotlin.serialization.protobuf
```

```yaml title="Multiple formats and a specific version"
settings:
  kotlin:
    serialization:
      enabled: true
      version: 1.11.0

dependencies:
  - $kotlin.serialization.json
  - $kotlin.serialization.protobuf
```

### `settings.ktor`

`settings.ktor` configures the Ktor server framework.

| Attribute           | Default | Description                                                                                                          |
|---------------------|---------|----------------------------------------------------------------------------------------------------------------------|
| `enabled: boolean`  | `false` | Enable the Ktor server framework. This is just a convenience to generate library catalog entries for Ktor libraries. |  
| `version: string`   | `3.6.2` | The Ktor version used for the BOM and in the generated library catalog entries                                       |  
| `applyBom: boolean` | `true`  | Whether to apply the Ktor BOM                                                                                        |
| `openApi: object`   |         | Configures the generation of OpenAPI specifications. See [`settings.ktor.openApi`](#settingsktoropenapi).            |

Example:

```yaml
settings:
  ktor:
    enabled: true
    version: 2.3.2 # version customization
```

#### `settings.ktor.openApi`

`settings.ktor.openApi` configures the [Ktor compiler plugin for OpenAPI](https://ktor.io/docs/openapi-spec-generation.html),
which generates OpenAPI metadata based on the routing code.
Enabling it requires Kotlin 2.4.0 or higher, and Ktor 3.4.0 or higher.
The value can be the simple `enabled` string, or an object with the following attributes:

| Attribute                | Default | Description                                                                                                                                                                                                       |
|--------------------------|---------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `enabled: boolean`       | `false` | Enable the Ktor compiler plugin for OpenAPI route annotation code generation, and add the `io.ktor:ktor-server-routing-openapi` runtime dependency (using `settings.ktor.version`)                                  |
| `codeInference: boolean` | `true`  | Whether the compiler should try to infer OpenAPI metadata from the routing code. Disable this if the inference produces incorrect results, or if you prefer to annotate your routes explicitly.                    |
| `onlyCommented: boolean` | `false` | Whether only routing calls with a preceding comment (KDoc or line comment) should be processed. By default, all routing calls are processed except those explicitly marked with `@ignore`.                        |

Example:

```yaml
settings:
  ktor:
    enabled: true
    openApi:
      enabled: true
      codeInference: false
      onlyCommented: true
```

### `settings.lombok`

`settings.lombok` configures Lombok.

| Attribute          | Default   | Description                                         |
|--------------------|-----------|-----------------------------------------------------|
| `enabled: boolean` | `false`   | Enable Lombok                                       |  
| `version: string`  | `1.18.48` | Lombok version for runtime and annotation processor |

Example:

```yaml
settings:
  lombok:
    enabled: true
```

### `settings.native`

`settings.native` configures settings specific to native applications.

| Attribute            | Default | Description                                                        |
|----------------------|---------|--------------------------------------------------------------------|
| `entryPoint: string` | `null`  | The fully-qualified name of the application's entry point function |

Example:

```yaml
# Configure native settings for the module
settings:
  native:
    entryPoint: com.example.MainKt.main
```

### `settings.publishing`

`settings.publishing` configures the publication of the module to Maven repositories.
Read more in the [Publishing libraries](../user-guide/publishing/libraries.md) guide.

| Attribute              | Default          | Description                                                                                                                                                                                                                                    |
|------------------------|------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `enabled: boolean`     | `false`          | Enables the publication of the module to Maven repositories (via `./kotlin publish`).                                                                                                                                                         |
| `group: string`        | `null`           | Group ID of the published Maven artifact.                                                                                                                                                                                                      |
| `version: string`      | `null`           | Version of the published Maven artifact.                                                                                                                                                                                                      |
| `artifactId: string`   | (module name)    | Base artifact ID of the published Maven artifacts (for multiplatform libraries, a suffix may be appended to distinguish artifacts from different platforms).                                                                                   |
| `pom: object`          |                  | Custom metadata to configure in the published `pom.xml` file.                                                                                                                                                                                  |
| `signArtifacts: boolean` | `false`        | If set to true, artifacts published to Maven repositories (except Maven Local) are signed with a private PGP signing key, and these signatures are published as extra artifacts. The key must be specified via the `KOTLIN_TOOLCHAIN_SIGNING_KEY` environment variable in the ASCII-armored format (and its passphrase, if any, via `KOTLIN_TOOLCHAIN_SIGNING_KEY_PASSPHRASE`). If the key contains several usable signing subkeys, the one to sign with must be specified via `KOTLIN_TOOLCHAIN_SIGNING_KEY_ID`. |
| `publishSources: boolean` | `false`       | If set to true, JARs with sources for each platform are published as extra artifacts.                                                                                                                                                          |
| `checksums: enum list` | `[md5, sha1]`    | The list of checksums to publish for each artifact (possible values: `md5`, `sha1`, `sha256`, `sha512`). By default, only the checksums required by Maven Central are published to reduce the number of files.                                 |
| `mavenCentral: object` | (disabled)       | Configures publication to Maven Central (via the Publish portal).                                                                                                                                                                              |

`settings.publishing.pom` configures custom metadata in the published `pom.xml` file. Most of it is required for
Maven Central publication, and is usually the same for the whole project, thus configured in a common template.

| Attribute                 | Default              | Description                                                                                                                              |
|---------------------------|----------------------|--------------------------------------------------------------------------------------------------------------------------------------------|
| `name: string`            | (module name)        | A user-readable name for this module.                                                                                                    |
| `description: string`     | (module description) | A description for this module.                                                                                                           |
| `url: string`             | `null`               | The URL to the module's homepage in the POM metadata.                                                                                    |
| `licenses: object list`   | `[]`                 | The licenses that apply to this module. Each license has a `name` and a `url`.                                                           |
| `scm: object`             |                      | The source control management information for this module.                                                                               |
| `developers: object list` | `[]`                 | The developers working on this module. Each developer has a `name` (required), and optionally `id`, `url`, `email`, `organization`, and `organizationUrl`. |

`settings.publishing.pom.scm` describes the source control management information:

| Attribute                    | Default                    | Description                                                                                                                  |
|------------------------------|----------------------------|----------------------------------------------------------------------------------------------------------------------------|
| `url: string`                | `null`                     | The URL to the repository hosting the source code of this module, e.g. `https://github.com/spring-projects/spring-boot.git`. |
| `connection: string`         | (`scm:git:` + the `url`)   | A URL with `scm:` scheme that Maven uses to connect to the version control system with _read_ access.                       |
| `developerConnection: string`| (`scm:git:` + the `url`)   | A URL with `scm:` scheme that Maven uses to connect to the version control system with _write_ access.                      |

`settings.publishing.mavenCentral` configures publication to Maven Central (via the Publish portal):

| Attribute                | Default  | Description                                                                                                                                                                                                                                                                                                                             |
|--------------------------|----------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `enabled: boolean`       | `false`  | Enables publication to Maven Central, which can then be triggered using `kotlin publish mavenCentral`.                                                                                                                                                                                                                                  |
| `publishingMode: enum`   | `manual` | Whether the publication should be fully automated, or pause for manual verification. With `manual`, the publication pauses after validation of the uploaded deployment bundle and awaits a manual trigger from the Central Portal UI. With `auto`, it automatically continues and publishes the deployment without manual intervention. |
| `notifyKlibsIo: boolean` | `false`  | Enables sending automatic notifications to [klibs.io](https://klibs.io) after successfully publishing to Maven Central. It sends the library's Maven coordinates, so the project can be listed on the platform without waiting for the regular Maven Central scan. Works with Kotlin Multiplatform library modules only.                |


### `settings.springBoot`

`settings.springBoot` configures the Spring Boot framework (JVM platform only).

| Attribute           | Default | Description                          |
|---------------------|---------|--------------------------------------|
| `enabled: boolean`  | `false` | Enable Spring Boot                   |  
| `version: string`   | `4.1.1` | Spring Boot version                  |  
| `applyBom: boolean` | `true`  | Whether to apply the Spring Boot BOM |

Example:

```yaml
settings:
  springBoot:
    enabled: true
    version: 3.1.0 # version customization
```

## `testedApp`

`testedApp: path` is the folder of the `android/app` module that an `android/test` module tests. It is optional.
Without it, the module tests only its `dependencies`. Other product types and templates can't have it.
Read more in the [Android device tests](../user-guide/product-types/android-test.md) guide.

```yaml
product: android/test
testedApp: ../app
```

## `variants`

The `variants` section adds variants to an `android/app` module, or changes the application ID, the signing and the
dependencies of `debug` and `release`, which always exist. Other product types and templates can't have this section.
Read more in the [Android application](../user-guide/product-types/android-app.md#variants) guide.

Each key is the name of a variant. A name:

- starts with a lowercase letter from `a` to `z` and has only the letters `a` to `z`, lowercase or uppercase, and digits
- doesn't start with `test`
- isn't the name of a platform, such as `jvm` or `iosArm64`, in any mix of uppercase and lowercase letters
- doesn't differ from another variant's name only in uppercase and lowercase letters

| Attribute                   | Default                                  | Description |
|-----------------------------|------------------------------------------|-------------|
| `basedOn: string`           | (required for added variants)            | The variant whose build type, signing and ending of the application ID this one takes over: `debug`, `release` or another added variant. `debug` and `release` can't have it, and variants can't be based on each other in a circle. |
| `applicationIdSuffix: string` | (taken from the variant in `basedOn`, otherwise `""`) | The ending that this variant adds to `settings.android.applicationId`, exactly as written: a dot, a letter, and then any letters `a` to `z`, lowercase or uppercase, digits or underscores, once or more, for example `.debug` or `.internal.debug`. A variant's own ending replaces its base's. `""` gives it the application ID of the module. Read more in [Application ID of one variant](../user-guide/product-types/android-app.md#application-id-of-one-variant). |
| `signing: object \| string` | (taken from the variant in `basedOn`)    | `debug` (short for `key: debug`) signs with the debug key of the machine. To sign with a keystore, use the attributes of [`settings.android.signing`](#settingsandroidsigning) instead. A variant's own `signing` replaces all of its base's: without `debug`, `environment` or `enabled: true`, the variant is unsigned, even if it sets `propertiesFile`. By default, `debug` is signed with the debug key and `release` as `settings.android.signing` says. |
| `dependencies: list`        | (empty)                                  | The modules and libraries that only this variant depends on, with the notation, attributes and scopes of the module's [`dependencies`](#dependencies-and-test-dependencies). Read more in [Dependencies of one variant](../user-guide/product-types/android-app.md#dependencies-of-one-variant). |
| `forbiddenDependencies: list` | (empty)                                | The modules and libraries that this variant must not contain. Read more in [Keeping a dependency out of a variant](../user-guide/product-types/android-app.md#keeping-a-dependency-out-of-a-variant). |

This section can't have `@platform` qualifiers, and a variant can't have `test-dependencies`.

Example:

```yaml
variants:
  debug:
    applicationIdSuffix: .debug
  release:
    forbiddenDependencies:
      - //demo
  smoke:
    basedOn: release
    signing: debug
    dependencies:
      - //demo
  beta:
    basedOn: release
    signing:
      enabled: true
      propertiesFile: beta.properties
```
