---
description: Learn how to use the `jvm/app` product type in a module to build a JVM console or desktop application.
---
# :intellij-java: JVM application

Use the `jvm/app` product type in a module to build a JVM console or desktop application.

## Module layout

Here is an overview of the module layout for a JVM application:

--8<-- "includes/module-layouts/jvm-app.md"

!!! note "Maven compatibility layout for JVM-only modules"

    If you're migrating from Maven, you can also configure the [Maven-like layout](../advanced/maven-like-layout.md)

## Entry point

By default, the entry point of JVM applications (the `main` function) is expected to be in a `main.kt` file
(case-insensitive) in the `src` folder.
The `main` function must either have no parameters or one `Array<String>` parameter (representing the command line arguments).

This can be overridden by specifying a main class explicitly in the module settings:
```yaml
product: jvm/app

settings:
  jvm:
    mainClass: org.example.myapp.MyMainKt
```

!!! note

    In Kotlin, unlike Java, the `main` function doesn't have to be declared in a class, and is usually at the top level
    of the file. However, the JVM still expects a main class when running any application. Kotlin always compiles 
    top-level declarations to a class, and the name of that class is derived from the name of the file by capitalizing 
    the name and turning the `.kt` extension into a `Kt` suffix.
    
    For example, the top-level declarations of `myMain.kt` will be in a class named `MyMainKt`.

## Running your application

You can run your application using the `kotlin run` command.

There are no prerequisites for this command. It will automatically:

* download dependencies
* provision a JDK (see how to configure this in the [JDK provisioning](../advanced/jdk-provisioning.md) section)
* compile the module and its local dependencies
* start the JVM with your main class (see the [entry point](#entry-point) section above) 

## Packaging

You can use the `build` command to produce a regular JAR of your application's code, or the `package` 
command to produce an [Executable JAR](https://docs.spring.io/spring-boot/specification/executable-jar/index.html).
For a desktop application, the `package` command can also make a [DMG for macOS](#dmg-for-macos).

The executable JAR format is developed by the [Spring](https://spring.io/) team, hence why you might see the 
`spring-boot-loader` embedded in it.
That being said, this format is a universal packaging solution suitable for any JVM application.
It provides a convenient, runnable self-contained deployment unit that includes all necessary dependencies.

!!! question "Why not create an Über JAR (a.k.a Fat JAR)?"

    The usual "Über JAR" (a.k.a "Fat JAR") format is quite popular: it just contains the contents of all your dependency
    JARs, merge with your own classes and resources. This approach has issues that stem from this unpacking/repacking of
    JARs. For example:

      * signature files are no longer valid after the merge, which can render some security libraries invalid
      * `META-INF/MANIFEST.MF` files are duplicated in many JARs, and thus need to be discarded or merged
      * service loader resources also may have conflicting names and need to be merged
      * any other duplicate class/resource file need to be handle in custom ways, which have to be configurable
    
    The executable JAR format doesn't have these problems because it keeps the original JARs intact – it just embeds 
    them and loads them on-demand.

### DMG for macOS

On a Mac, you can package a desktop application as a DMG, the disk image from which users install it. Describe the
application in `settings.jvm.desktopApp`. This example uses [Compose](../builtin-tech/compose-multiplatform.md), but an
application without Compose can be packaged the same way:

```yaml title="desktop-app/module.yaml"
product: jvm/app

dependencies:
  - $compose.desktop.currentOs
  - $compose.foundation

settings:
  compose: enabled
  jvm:
    desktopApp:
      name: Example App
      version: 1.2.0
      jvmArgs: [ -Xmx256m, "-Dexample.channel=early access" ]
      jdkModules: [ java.instrument, java.sql ]
      appResources: packaging/resources
      macos:
        bundleId: com.example.app
        icon: packaging/icon.icns
```

Only `macos.bundleId` is required. The [module file reference](../../reference/module.md#settingsjvmdesktopapp) lists the
defaults and the accepted values. A [plugin can set the version](../plugins/topics/tasks.md#setting-the-version-of-an-app)
instead of `version`.

Then make the DMG:

```shell
kotlin package --format=dmg
```

The command prints the path of the DMG. For the `desktop-app` module above, it is
`build/tasks/_desktop-app_dmgJvm/Example App-1.2.0.dmg`.

Without `--format`, `kotlin package` makes both the DMG and the executable JAR. On Linux and Windows it makes only the
executable JAR, and `--format=dmg` fails.

The DMG contains the application and a link to the `Applications` folder. The application has its own Java runtime, so
users don't need to install Java. It is built for the processor architecture of the Mac that packages it: a DMG made on a
Mac with Apple silicon doesn't run on an Intel Mac.

#### JDK modules

The Java runtime in the application is made from the [JDK of the module](../advanced/jdk-provisioning.md), with the tools
`jlink` and `jpackage` of that JDK. It contains only a few JDK modules that are always included, those you list in
`jdkModules`, and the modules that these require. The
[module file reference](../../reference/module.md#settingsjvmdesktopapp) names the modules that are always included.

If a module is missing, the application fails when it uses one of its classes, for example with
`NoClassDefFoundError: java/sql/DriverManager` if `java.sql` is missing. `kotlin run` uses the whole JDK, so test the
packaged application.

To find the modules to list, open the DMG and run `jdeps` on the JARs of the application. `jdeps` is part of the JDK. The
JDK that the Kotlin Toolchain downloads isn't on the `PATH`, so install a JDK whose major version is at least that of the
module's JDK. Set `--multi-release` to the major version of the module's JDK:

```shell
jdeps --print-module-deps --ignore-missing-deps --multi-release 25 "/Volumes/Example App/Example App.app/Contents/app/"*.jar
```

For the example, with a library that uses SQLite through JDBC, this prints:

```text
java.base,java.desktop,java.instrument,java.sql,jdk.unsupported
```

The list is a starting point. It can name modules that a library uses only if they are there, such as `jdk.unsupported`
here, and it leaves out modules whose classes are only loaded by name.

#### App resources

`appResources` is a folder with extra files that the application reads from disk. The folders in it say which systems a
file is for:

```
packaging/resources/
├─ common/       # every system
├─ macos/        # every Mac
├─ macos-arm64/  # Macs with Apple silicon
╰─ macos-x64/    # Macs with an Intel processor
```

You can leave out the folders you don't need. Files outside of them aren't packaged.

In the application, the contents of the folders that apply are together in one folder. The system property
`compose.application.resources.dir` contains its path, also in an application without Compose:

```kotlin
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.io.path.readText

private fun appResource(name: String): String =
    (Path(System.getProperty("compose.application.resources.dir")) / name).readText()
```

`appResource("greeting.txt")` reads the file `packaging/resources/common/greeting.txt`.

Packaging fails if the same file is in two of the folders that apply, for example in `common` and in `macos`. Files that
belong to Finder, to version control or to an editor, such as `.DS_Store`, `.gitignore` and `notes.txt~`, are left out.

`kotlin run` doesn't set the property. Set it yourself to run the application with the files of one of the folders. The
path is relative to the folder you run the command from:

```shell
kotlin run --jvm-args="-Dcompose.application.resources.dir=desktop-app/packaging/resources/common"
```

#### Signature

The application is signed ad hoc, which means without an Apple certificate, and it isn't notarized by Apple. macOS
therefore blocks it when a user opens it after downloading the DMG. To open it anyway, the user has to:

1. Try to open the application, and close the message that macOS shows.
2. Open **System Settings**, go to **Privacy & Security**, scroll down and click **Open Anyway**.
3. Confirm that they want to open it.

Apple describes these steps in [Safely open apps on your Mac](https://support.apple.com/en-us/102445).
