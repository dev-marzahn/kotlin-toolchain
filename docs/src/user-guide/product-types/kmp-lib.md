---
description: Learn how to use the `kmp/lib` product type in a module to build a Kotlin Multiplatform library.
---
# :jetbrains-kotlin-multiplatform: Kotlin Multiplatform library

Use the `kmp/lib` product type in a module to build a 
[Kotlin Multiplatform](https://kotlinlang.org/docs/multiplatform/get-started.html) library.

!!! tip "Using IntelliJ IDEA?"

    Make sure to install the 
    [:jetbrains-kotlin-multiplatform: Kotlin Multiplatform plugin](https://plugins.jetbrains.com/plugin/14936-kotlin-multiplatform)
    to get proper support for Kotlin Multiplatform.

## Module layout

Here is an overview of the module layout for a KMP library:

--8<-- "includes/module-layouts/kmp-lib.md"

Read more about multiplatform topics in the general [Multiplatform modules](../multiplatform.md) section.

### Android folders and manifest

The folders `res/`, `assets/` and `jniLibs/` and the file `src/AndroidManifest.xml` of a library module are left out of
the [Android applications](android-app.md) and [device tests](android-test.md) that depend on it. Move their content to
the folder or file of the same name in the `android/app` or `android/test` module.

Building the application or the device tests prints a warning for each of them. For the `res/` folder of a library module
named `core`, it is:

```text
WARN  The folder 'res' of the library module 'core' is not packaged into the Android app. Move its content to the folder 'res' of the app module (android/app or android/test).
```

The same applies to names with `@android` or an [alias](../multiplatform.md#aliases) that includes Android, such as
`res@android/` and `src@android/AndroidManifest.xml`. Move their content to the folder or file without the qualifier in
the `android/app` or `android/test` module, here `res/` and `src/AndroidManifest.xml`.

A manifest that contains only an empty `<manifest>` element causes no warning.

## Publishing

The `kotlin publish <repository>` command can be used to publish the library to a Maven repository.
Read more about this in the [publishing](../publishing/libraries.md) guide.