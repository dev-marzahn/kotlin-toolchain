# A fork of JetBrains' Kotlin Toolchain

[![GitHub license](https://img.shields.io/badge/license-Apache%20License%202.0-blue.svg?style=flat)](https://www.apache.org/licenses/LICENSE-2.0)

This is a changed version of the [Kotlin Toolchain by JetBrains](https://github.com/JetBrains/kotlin-toolchain). It is
not made or endorsed by JetBrains or the Kotlin Foundation.

The Kotlin Toolchain builds JVM, Android, iOS, multiplatform, and server-side applications with a declarative
configuration.

## What is different

- The fork builds Android apps without Gradle, and runs tests on an Android device or emulator.
- It packages desktop apps as a DMG for macOS.
- It can ship the CLI and the Kotlin, Java and Kotlin/Native compilers as native executables.
- Its native compiler recompiles only the Kotlin files that a change affects.
- It leaves no process running after a build.

[`CHANGES.txt`](CHANGES.txt) has the full list.

## Installing

If the [releases page](https://github.com/dev-marzahn/kotlin-toolchain/releases) lists a release, run this on macOS or Linux
in an empty folder:

```shell
curl -fLO https://github.com/dev-marzahn/kotlin-toolchain/releases/latest/download/kotlin
curl -fLO https://github.com/dev-marzahn/kotlin-toolchain/releases/latest/download/kotlin.bat
chmod +x kotlin
./kotlin init
```

[Installation](docs/src/cli/index.md#installation) has the commands for Windows and for a project that uses JetBrains'
version. It also says what nightlies and canaries are, which systems get native executables, how to check a download, and
which licenses apply. One of them matters for iOS apps: their build downloads a library that JetBrains licenses only for use
in its own products.

## Documentation

The [website](https://kotlin-toolchain.org/dev) is JetBrains' and describes their version. For what differs in the fork,
see the [`docs`](docs/src) folder of this repository.

[`CONTRIBUTING.md`](CONTRIBUTING.md) says how to build the fork and what to do when something breaks.
