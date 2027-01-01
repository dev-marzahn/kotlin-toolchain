---
description: Learn how to use the `android/app` product type in a module to build an Android application.
---
# :android-head-flat: Android application

Use the `android/app` product type in a module to build an Android application.

!!! tip "Using IntelliJ IDEA?"

    Make sure to install the [:android-head-flat: Android plugin](https://plugins.jetbrains.com/plugin/22989-android) to
    get proper support for Android-specific features.

## Module layout

Here is an overview of the module layout for an Android application:

--8<-- "includes/module-layouts/android-app.md"

These Android folders and manifests reach the application:

- the `res/`, `assets/` and `jniLibs/` folders and the `src/AndroidManifest.xml` of the application's own module, and its
  [folders of one variant](#folders-of-one-variant);
- the resources, assets and native libraries of the AAR dependencies of the application and of its library modules. The
  manifests of these dependencies are merged into the application's.

The build leaves out these folders and the manifest of a library module, with a warning. See
[Android folders and manifest](kmp-lib.md#android-folders-and-manifest) for where to put their content.

## Entry point

The application's entry point is specified in the `AndroidManifest.xml` file according to the
[official Android documentation](https://developer.android.com/guide/topics/manifest/manifest-intro):

```xml title="src/AndroidManifest.xml"
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
  <application>
    <activity android:name="com.example.myapp.MainActivity" android:exported="true">
      <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
      </intent-filter>
    </activity>
  </application>
</manifest>
```

## Running your application

You can run your application using the `kotlin run` command.

It installs and starts the application on a connected device or emulator, starting a new emulator if necessary.

There are no prerequisites for this. All the required tools, including the Android SDK, will be provisioned if not
present (you will need to accept licenses).

??? tip "Run in IntelliJ IDEA"

    IntelliJ IDEA with the Kotlin Toolchain plugin automatically detects the `android/app` product type and provides a run
    configuration for it:

    ![](../../images/ij-run-config-android.png)

To test the application on a device, add a module of [Android device tests](android-test.md).

## Packaging

You can use the `build` command to create an APK, or the `package` command to create an Android Application Bundle (AAB).

The `package` command will not only build the AAB, but also minify/obfuscate it with R8, and sign it when signing is
enabled. See the dedicated [signing](#signing) and [code shrinking](#code-shrinking) sections below to learn how to
configure this.

For example, build an AAB for the `android-app` module with:

```bash
kotlin package -m android-app
```

For an `android/app` module, the Android platform, AAB format, and release variant are selected automatically. The
command prints the path to the generated AAB. For a module named `android-app`, the default path, relative to the
project root, is:

```text
build/tasks/_android-app_bundleAndroid/android-app-release.aab
```

!!! note

    Don't rely on this path. Use the one that the command prints to locate your bundle.

### Resolving duplicate Java resources

Dependencies can package Java resources under the same path. If Android packaging fails with an error such as
`2 files found with path ...`, use `settings.android.resourcePackaging` to tell the Android
packager how to handle the conflict.

For example, the following configuration excludes a duplicated resource from the APK:

```yaml
settings:
  android:
    resourcePackaging:
      excludes:
        - META-INF/versions/9/OSGI-INF/MANIFEST.MF
```

Choose the rule that matches the resource's semantics:

* `excludes` omits matching resources from the APK.
* `pickFirsts` packages only the first matching resource.
* `merges` concatenates all matching resources into a single APK entry.

The values are glob patterns. See the [`resourcePackaging` reference](../../reference/module.md#settingsandroidresourcepackaging) for all
available options.

### Filtering native library ABIs

An Android package may carry pre-compiled native libraries (`.so` files) grouped by
[ABI](https://developer.android.com/ndk/guides/abis), and by default it carries every ABI it can find.

Native libraries come from three sources: the module's own [`jniLibs` directory](#module-layout), the
[`jniLibs@` directory of the variant](#folders-of-one-variant), and those dependencies that contain native libraries,
each bringing the ABIs it was built for. Most dependencies contain none at all, but the ones that do could have different
ABIs coverage.

This matters because Android picks a single ABI per installation: it takes the first entry of the device's supported
ABI list that is present in the package, and then only that one `lib/<abi>/` directory is used. If an ABI doesn't
carry every mandatory native library that the other ABIs carry, the app might fail at runtime with `UnsatisfiedLinkError` on every
device that selects it.

The Kotlin Toolchain **warns** when it packages ABIs with inconsistent native libraries, reporting which ABI is
missing which library.

Use `settings.android.abiFilters` to package only the ABIs that all of your native libraries support:

```yaml
settings:
  android:
    abiFilters: [ arm64-v8a, x86_64 ]
```

Only the listed ABIs are packaged; any other `lib/<abi>/` directory is dropped. Narrowing the list to ABIs whose
native libraries are all present makes the package consistent, which silences the warning.

Sometimes an ABI is incomplete on purpose because the missing library is optional: your code guards the call to
`System.loadLibrary` and degrades gracefully when it isn't there. Only you can know that, which is why this is
reported as a warning rather than an error.

The check runs whether or not you selected the ABIs yourself, since selecting them says nothing about the
consistency of the libraries behind them: a dependency you add later can make a previously fine selection
incomplete.

### Code shrinking

When creating a release build with the Kotlin Toolchain, R8 will be used automatically, with minification,
optimization, code shrinking and resource shrinking enabled. Android's default optimizing rules always apply.

You can create a `proguard-rules.pro` file in the module folder to add custom rules for R8.

```
├─ src/
├─ test/
├─ proguard-rules.pro
╰─ module.yaml
```

It is automatically used by the Kotlin Toolchain if present.

An example of how to add custom R8 rules can be found [in the android-app module]({{ examples_base_url }}/compose-multiplatform/android-app/proguard-rules.pro) of the `compose-multiplatform` example project.

### Baseline profiles

A [baseline profile](https://developer.android.com/topic/performance/baselineprofiles/overview) lists the classes and
methods that Android compiles when it installs the app, such as those the app uses while it starts. Put its rules into
`.txt` files in the `baselineProfiles/` folder of the application's module:

```text title="android-app/baselineProfiles/cold-start.txt"
Lcom/example/myapp/MainActivity;
HSPLcom/example/myapp/MainActivity;->onCreate(Landroid/os/Bundle;)V
HSPLcom/example/myapp/home/**->**(**)**
```

Each `.txt` file in the folder is part of the profile, and the files can have any name. Use the names that the classes
and methods have in the source code. R8 translates them to the names in the APK. See
[the syntax of the rules](https://developer.android.com/topic/performance/baselineprofiles/manually-create-measure#define-rules-manually).

The APKs of `release` and of the [variants](#variants) based on it contain the profile. The APK of `debug` has none, and
neither has an Android App Bundle (AAB). For rules that belong to one variant, use a
[folder of that variant](#folders-of-one-variant), such as `baselineProfiles@release/`. A variant based on `release`
doesn't use the rules in that folder.

The rules in the AAR dependencies of the application and of its library modules are added to the profile, also if the
application has no rules of its own. The build doesn't read a `baselineProfiles/` folder in a library module of the
project. Put the rules for the classes of these modules into the folder of the application.

The build fails in these cases:

- A rule of the application or of an AAR can't be read. The message names the file and the line.
- The application has rules, but the profile for the APK contains no class or method of the project's modules. This
  happens, for example, if the rules have the names from an APK that R8 renamed, or if their classes were moved to
  another package.

#### Coming from Gradle

Move these files to `baselineProfiles/`, or to the folder of one variant:

- `src/main/baseline-prof.txt` and the `.txt` files in `src/main/baselineProfiles/`, also those of the library modules;
- the `.txt` files in `src/<variant>/baselineProfiles/`, and `src/<variant>/generated/baselineProfiles/baseline-prof.txt`,
  which the Baseline Profile Gradle plugin writes.

Leave out `startup-prof.txt`. The Android Gradle plugin uses it for the layout of the dex files only, while the
toolchain adds its rules to the profile.

The toolchain refuses some rules that the Android Gradle plugin accepts, also in an AAR. Examples are a class name
without the `;` at its end, such as `Lcom/example/Main`, and a method without its return type, such as
`HLcom/example/Main;->start()`.

## Signing

Enable signing in `android-app/module.yaml` to sign the release AAB during `kotlin package -m android-app`:

```yaml title="android-app/module.yaml"
settings:
  android:
    signing: enabled
```

Create `android-app/keystore.properties` next to `android-app/module.yaml`:

```text
android-app/
├─ module.yaml
╰─ keystore.properties  # create this file
```

Add the signing details to that file. Set `storeFile` to the name of the keystore to create in the same module directory:

```properties title="android-app/keystore.properties"
storeFile=release.keystore
storePassword=REPLACE_WITH_STRONG_STORE_PASSWORD
keyAlias=alias
keyPassword=REPLACE_WITH_STRONG_KEY_PASSWORD
```

Replace both password placeholders with your own strong passwords before generating the keystore.

From the `android-app` directory, generate the keystore using the values in `keystore.properties`:

```bash
kotlin tool generate-keystore --properties-file keystore.properties
```

The tool creates `android-app/release.keystore`; do not create it beforehand. When you build the AAB, the signing
configuration reads `android-app/keystore.properties` and uses `android-app/release.keystore` to sign the bundle. A
relative `storeFile` path is resolved from the module directory, so run `generate-keystore` from there as shown above.

!!! warning "Keep the signing files secure"

    Add `release.keystore` and `keystore.properties` to your Git ignore rules. Never commit either file to version
    control. Back up both files in a secure location.
    Losing the upload key requires an upload-key reset in Google Play Console.

!!! note

    You can also pass in these details to `generate-keystore` as command line arguments. Invoke the tool with `--help`
    to learn more.

### Signing with a key from environment variables

On a CI server, the key and its passwords can come from environment variables, so that no file in the project contains a
password. Under `environment`, name the variables. All four names are required:

```yaml title="android-app/module.yaml"
settings:
  android:
    signing:
      environment:
        storeFile: ANDROID_KEYSTORE_FILE
        storePassword: ANDROID_KEYSTORE_PASSWORD
        keyAlias: ANDROID_KEY_ALIAS
        keyPassword: ANDROID_KEY_PASSWORD
```

The values in `module.yaml` are the names of the variables, not the passwords. The variable named by `storeFile` contains
the path of the keystore. A relative path is resolved from the module directory.

What a build of the release APK or AAB does depends on how many of the variables are set. A blank variable counts as not
set:

| Variables set | Result                                                              |
|---------------|---------------------------------------------------------------------|
| all           | The app is signed with the key. A wrong password fails the build.   |
| some          | The build fails and names the missing variables.                    |
| none          | The app is not signed, and a warning names the variables.           |

The variables have no effect on an app that is signed with the debug key: a debug build, or a [variant](#variants) with
`signing: debug`.

`environment` turns signing on, so you don't need `enabled: true`. With `enabled: false` the app is not signed.
`environment` and `propertiesFile` can't be combined.

## Variants

Every `android/app` module has two variants, `debug` and `release`. Under `variants` you can add others, each based on an
existing one. In this example, `smoke` is built like `release` but signed with the debug key:

```yaml title="android-app/module.yaml"
product: android/app

settings:
  android:
    applicationId: com.example.myapp
    signing: enabled

variants:
  smoke:
    basedOn: release
    signing: debug
```

A variant takes over the build type, the signing and the
[ending of the application ID](#application-id-of-one-variant) of the variant it is based on:

| Based on  | Debuggable | [Code shrinking](#code-shrinking) | Signed with, unless the variant, or one it is based on, has its own `signing` |
|-----------|------------|-----------------------------------|-------------------------------------------------------------------------------|
| `debug`   | yes        | no                                | the debug key of your machine                         |
| `release` | no         | yes                               | the key in `settings.android.signing`, if [signing](#signing) is enabled      |

It takes over nothing else: [dependencies](#dependencies-of-one-variant), [folders](#folders-of-one-variant) and
[forbidden dependencies](#keeping-a-dependency-out-of-a-variant) belong only to the variant that has them.

To sign a variant with a keystore of its own, give it a properties file of its own, with the same property names as
`keystore.properties` (`storeFile`, `storePassword`, `keyAlias` and `keyPassword`):

```yaml title="android-app/module.yaml"
variants:
  beta:
    basedOn: release
    signing:
      enabled: true
      propertiesFile: beta.properties
```

Or give it an [`environment`](#signing-with-a-key-from-environment-variables) with variables of its own.

Pass the variant's name with `-v` to build, run, test or package it:

```bash
kotlin build -m android-app -v smoke   # creates an APK
kotlin run -m android-app -v smoke
kotlin test -m android-app -v smoke
kotlin package -m android-app -v smoke # creates an AAB
```

Only `release` and the variants that go back to it can be packaged as an AAB.

See the [`variants` reference](../../reference/module.md#variants) for the rules for names, and
[Choosing a variant](../../cli/index.md#choosing-a-variant) for what `-v` does in the other modules of the project.

### Application ID of one variant

A device can have several variants installed at a time if each has its own application ID. Give a variant an ending, which
is added to the application ID of the module:

```yaml title="android-app/module.yaml"
settings:
  android:
    applicationId: com.example.myapp

variants:
  debug:
    applicationIdSuffix: .debug # com.example.myapp.debug
  staging:
    basedOn: debug              # com.example.myapp.debug
  demo:
    basedOn: debug
    applicationIdSuffix: .demo  # com.example.myapp.demo
  plain:
    basedOn: debug
    applicationIdSuffix: ""     # com.example.myapp
```

A variant without an ending of its own takes over that of the variant it is based on. Its own ending replaces the one it
would take over. The ending is added exactly as written, so start it with a dot.

The [namespace](../../reference/module.md#settingsandroid) is the same in every variant, also if it defaults to the
`applicationId`. In `AndroidManifest.xml`, `${applicationId}` stands for the application ID of the variant. Use it for
names that only one installed application can have, such as the authority of a provider:

```xml
<provider android:name=".NotesProvider" android:authorities="${applicationId}.notes" />
```

If the module has a `google-services.json`, it needs a [client for each application ID](#google-services-and-firebase).

### Dependencies of one variant

The `dependencies` of a variant are added to those of the module. In this example, `debug` and `smoke` contain the
`demo` module, and `release` doesn't:

```yaml title="android-app/module.yaml"
dependencies:
  - //common

variants:
  debug:
    dependencies:
      - //demo
  smoke:
    basedOn: release
    signing: debug
    dependencies:
      - //demo
```

The versions of libraries are resolved for each variant, so two variants can have different versions of the same library.

`kotlin build -m android-app -v release` doesn't compile `demo`. Without `-m`, `build` compiles every module of the
project, including `demo`, but the release APK still doesn't contain it.

### Folders of one variant

Add `@` and the name of a variant to the name of a folder to use its files only in that variant. This works for `debug`,
`release` and the variants you add:

| Folder                    | Contains                                            | If the module has the same                                         |
|---------------------------|-----------------------------------------------------|--------------------------------------------------------------------|
| `src@smoke/`              | Kotlin and Java code                                | The build fails if a class is also in `src/`.                      |
| `src@smoke/`              | `AndroidManifest.xml`                               | The two manifests are merged.                                      |
| `res@smoke/`              | Android resources                                   | The variant's file wins. In `values`, the variant's resource wins. |
| `resources@smoke/`        | Java resources                                      | The variant's file wins.                                           |
| `assets@smoke/`           | Assets                                              | The variant's file wins.                                           |
| `jniLibs@smoke/`          | Native libraries, in a folder per ABI               | The variant's file wins.                                           |
| `baselineProfiles@smoke/` | Rules of the [baseline profile](#baseline-profiles) | The profile has the rules of both folders.                         |

To give each variant its own version of a class, put the class into the `src@` folder of every variant and not into
`src/`. Here, `MainActivity` uses `VariantTexts`, and `smoke` also has its own app name and an additional permission:

```text
android-app/
├─ res/
│  ╰─ values/
│     ╰─ strings.xml
├─ res@smoke/
│  ╰─ values/
│     ╰─ strings.xml
├─ src/
│  ├─ AndroidManifest.xml
│  ╰─ MainActivity.kt
├─ src@debug/
│  ╰─ VariantTexts.kt
├─ src@release/
│  ╰─ VariantTexts.kt
├─ src@smoke/
│  ├─ AndroidManifest.xml
│  ╰─ VariantTexts.kt
╰─ module.yaml
```

```xml title="android-app/res@smoke/values/strings.xml"
<resources>
    <string name="app_name">My app (smoke)</string>
</resources>
```

```xml title="android-app/src@smoke/AndroidManifest.xml"
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.INTERNET" />
</manifest>
```

The manifest of a variant needs only what it adds or changes. If it sets an attribute that has another value in
`src/AndroidManifest.xml`, the build fails unless the element has a
[merge rule](https://developer.android.com/build/manage-manifests#merge_rule_markers) such as
`tools:replace="android:label"`.

A variant can't have Compose resources or tests of its own: the folders `composeResources@smoke`, `test@smoke`,
`testResources@smoke` and `testComposeResources@smoke` are an error. If the name after `@` isn't a variant, a platform or
an alias, the folder is ignored with a warning.

### Keeping a dependency out of a variant

A variant can also get a module or library through its other dependencies. List those that it must never contain under
`forbiddenDependencies`:

```yaml title="android-app/module.yaml"
variants:
  release:
    forbiddenDependencies:
      - //demo
```

If `common` depends on `demo`, then `build`, `run` and `package` fail for `release`, and the error shows where the
dependency comes from:

```text
ERROR: Task ':android-app:checkForbiddenDependenciesAndroidRelease' failed: The variant 'release' of the module 'android-app' has dependencies that its 'forbiddenDependencies' name:
  - demo: android-app -> common -> demo
```

- Write a library as `<groupId>:<artifactId>`. Every version of it is forbidden, even if the entry names one.
- For a multiplatform library, `com.example:lib` also forbids its `lib-android` and `lib-jvm` modules. If the module for a
  platform has a different name, add an entry for it.
- Dependencies with the scope `compile-only` are allowed, because they aren't packaged.
- To forbid a dependency in a variant based on `release` too, repeat the entry in that variant.

To see everything a variant depends on, use `show dependencies`:

```bash
kotlin show dependencies -m android-app -v release
```

## Checking with Android Lint

The `lint` check runs [Android Lint](https://developer.android.com/studio/write/lint) on an application and on every
Android module that it uses in the chosen variant. Without `-v`, that is `debug`:

```bash
kotlin check lint -m android-app -v smoke
```

An error fails the check. A warning doesn't, unless you set `warningsAsErrors`. The text, HTML and XML reports of each
module are in `build/reports/<module>/android-lint/`. In this example, those of the application are named `lint-smoke`,
and those of its libraries `lint-release`, because `smoke` uses their release build.

- Without `-m`, Lint checks all Android modules of the project, except applications that don't have the variant and
  libraries that only other variants use.
- Test sources aren't checked, and `build` and `package` don't run Lint.

Set up Lint in each module. Modules can share the [settings](../../reference/module.md#settingsandroidlint) in a
[template](../templates.md), except `baseline`, because each module needs its own file:

```yaml title="android-app/module.yaml"
settings:
  android:
    lint:
      config: ../config/lint.xml
      baseline: lint-baseline.xml
```

A baseline lists known problems, which Lint doesn't report again. To record one, set `baseline` to a file that doesn't
exist and run the check with the variant that you will check later. It writes the file and fails. The next run reports
only problems that aren't in the file. To record the baseline again, delete the file first.

### Coming from Gradle

`lintConfig` is called `config` here. `baseline`, `warningsAsErrors` and `disable` keep their names. Replace `enable`,
`error`, `warning` and `informational` with severities in `lint.xml`, and `checkGeneratedSources = true` with
`<lint checkGeneratedSources="true">` in the file named in `config`. By default, Lint skips generated code, and reports a
resource as unused if only generated code uses it. An existing `lint.xml` works, but if an `<ignore path="...">` names a
Gradle folder, such as `src/main/assets`, change it to the toolchain's, here `assets`.

A baseline recorded with Gradle works unchanged: an entry for `src/main/res/` also hides the problem in `res/`. Lint's
messages then name a translated copy, `baseline-for-folders-of-toolchain.xml`. These entries hide nothing:

- those for files of another module, which belong in that module's baseline;
- in a library, those for the folders of a variant, such as `src/debug`;
- in a library, those for code in `src/<name>Main` that isn't in `src@<name>` or, for `src/commonMain`, in `src`.

Lint reports some problems differently than with Gradle:

- It never reports newer versions of dependencies (`GradleDependency`, `NewerVersionAvailable`, `AndroidGradlePluginVersion`).
- It doesn't run the checks for tests, which Gradle runs on test sources unless `ignoreTestSources` is set.
- It can report files in `assets` that it skips in `src/main/assets`, such as a private key (`PackagedPrivateKey`).

## Publishing

See the [Publishing an Android application](../publishing/android-application.md) guide to publish your application
to Google Play.

## Parcelize

If you want to automatically generate your `Parcelable` implementations, you can enable
[Parcelize](https://developer.android.com/kotlin/parcelize) as follows:

```yaml
settings:
  android:
    parcelize: enabled
```

With this simple toggle, the following class gets its `Parcelable` implementation automatically without spelling it out
in the code, just thanks to the `@Parcelize` annotation:
```kotlin
import kotlinx.parcelize.Parcelize

@Parcelize
class User(val firstName: String, val lastName: String, val age: Int): Parcelable
```

While this is only relevant on Android, sometimes you need to share your data model between multiple platforms.
However, the `Parcelable` interface and `@Parcelize` annotation are only present on Android.
But fear not, there is a solution described in the
[official documentation](https://developer.android.com/kotlin/parcelize#setup_parcelize_for_kotlin_multiplatform).
In short:

* For `android.os.Parcelable`, you can use the `expect`/`actual` mechanism to define your own interface as typealias of
  `android.os.Parcelable` (for Android), and as an empty interface for other platforms.
* For `@Parcelize`, you can simply define your own annotation instead, and then tell Parcelize about it (see below).

For example, in common code:
```kotlin
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class MyParcelize

expect interface MyParcelable
```
Then in Android code:
```kotlin
actual typealias MyParcelable = android.os.Parcelable
```
And in other platforms:
```kotlin
// empty because nothing is generated on non-Android platforms
actual interface MyParcelable
```

You can then make Parcelize recognize this custom annotation using the `additionalAnnotations` option:

```yaml
settings:
  kotlin:
    # for the expect/actual MyParcelable interface
    freeCompilerArgs: [ -Xexpect-actual-classes ]
  android:
    parcelize:
      enabled: true
      additionalAnnotations: [ com.example.MyParcelize ]
```


## Core library desugaring

Java 8+ APIs, such as `java.time` or `java.util.stream`, are not available on older Android versions.
[Core library desugaring](https://developer.android.com/studio/write/java8-support) makes them available by
rewriting their usages to a backported implementation bundled into the app. Enable it as follows:

```yaml
settings:
  android:
    desugaring: enabled
```

The bundled [desugar_jdk_libs](https://github.com/google/desugar_jdk_libs) library can be replaced with the
`library` option, see the [settings reference](../../reference/module.md#settingsandroiddesugaring)
for details. In libraries, enabling desugaring also declares the requirement for the
applications that consume them, so those applications are asked to enable desugaring as well.


## Google Services and Firebase

To use Google services such as Firebase, place your `google-services.json` file in the module containing an `android/app`
product, next to `module.yaml`.

```
╰─ androidApp/
   ├─ src/
   ├─ google-services.json
   ╰─ module.yaml
```

This file will be found and consumed automatically.

It needs a client for the application ID of every variant that you build. If a variant has an
[application ID of its own](#application-id-of-one-variant), add an Android app with that ID to your Firebase project and
download the file again. Without a matching client, the build of the variant fails and names the missing ID.
