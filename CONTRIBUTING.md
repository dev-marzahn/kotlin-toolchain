# Contributing to this fork

This is a fork of [JetBrains' Kotlin Toolchain](https://github.com/JetBrains/kotlin-toolchain). It differs in three ways:

- It builds Android apps without Gradle.
- It can ship the CLI and the Kotlin, Java and Kotlin/Native compilers as native executables. The CLI hands over to the
  JVM for the work that needs one.
- Its native compiler recompiles only the Kotlin files that a change affects.

The fork's work is on the `no-gradle` branch: start from it and open pull requests against it. `main` is JetBrains' own
branch and takes no changes of the fork.

If something breaks in the fork, open a pull request here that fixes it. Report it to JetBrains only if it also happens
with their release.

## Building the distribution

### Without the native executables

This needs no JDK: `./kotlin` downloads a version of the toolchain that JetBrains published, and builds the fork with it.

```bash
./kotlin do buildUnpackedDistribution
```

The result is in `build/tasks/_amper-cli_buildUnpacked@amper-distribution/dist` and runs on the JVM.
`./kotlin-from-sources` builds it when the sources changed, then runs it with the arguments you pass.

### With the native executables

The distribution contains three native executables: `kotlin-cli`, `kotlin-compiler` (Kotlin/JVM and Java) and
`konan-compiler` (Kotlin/Native). Building them needs Oracle GraalVM 25 or newer, the
[prerequisites of its `native-image`](https://www.graalvm.org/latest/reference-manual/native-image/#prerequisites) and
about 20 GB of free memory:

```bash
GRAALVM_HOME=/path/to/graalvm ./kotlin do buildNativeDistribution
```

The result is in `build/tasks/_amper-cli_buildNative@amper-distribution/dist`.

The `native-image` folder of `amper-cli`, `amper-native-compiler` and `amper-konan-compiler` holds the reachability
metadata of each executable. If that folder contains a `profile.iprof.gz`, it is used for profile-guided optimization,
which only Oracle GraalVM supports. When you update the bundled Kotlin version, record the metadata and the profile again.

### Using a build in another project

Run `bin/launcher.sh` of either result from the project's folder, with the arguments you would give to `./kotlin`, and
set `KOTLIN_CLI_WRAPPER_PATH` to its absolute path:

```bash
launcher=/path/to/kotlin-toolchain/build/tasks/_amper-cli_buildUnpacked@amper-distribution/dist/bin/launcher.sh
KOTLIN_CLI_WRAPPER_PATH="$launcher" "$launcher" build
```

`./kotlin` sets this variable itself, the launcher doesn't. Without it, iOS app builds and `update` can fail: Xcode
calls the toolchain back through that path, and `update` compares it with the scripts it replaces. If an iOS app has no
`module.xcodeproj`, the build generates one that contains the path to the launcher, so don't commit that one.

## Checking a change

The check needs [Bun](https://bun.sh):

```bash
bun fork/check.ts
```

It compares your work, uncommitted files included, with the commit where your branch left `origin/no-gradle`. Set
`BASE_SHA` to compare with another commit. Then it runs:

- the tests of the scripts, if a file under `fork/` changed;
- `./kotlin build`;
- the fast tests of each module with a changed file, and those of `repository-restrictions`, which hold the
  repository's own rules. A changed file that belongs to no module, such as `libs.versions.toml`, runs the fast tests of
  every module, except in folders that no fast test reads, such as `docs/`, `examples/` and `.github/`.

A change to Markdown files alone builds and tests nothing.

The check leaves out:

- the integration tests in `sources/test-integration` and every test tagged `slow`;
- the tests of modules that only depend on a changed one;
- the native executables;
- the comparison and the benchmark below.

Run what your change needs of these yourself: `./kotlin test -m <module> --include-classes <class>` runs one test class,
named with its package. The tests of `amper-cli-test`, `amper-wrapper-test` and `amper-mobile-test` first build the
distribution with the native executables, so they need what that build needs.

GitHub runs the same command on every pull request to `no-gradle`, which can't be merged until it passes. A second
required check limits the number of changed lines; the `oversize` label lifts that limit.

## Comparing and measuring builds

Both scripts build copies of the test project in `fork/benchmark/project`, in a temporary folder that they remove
afterwards. They need Bun and an Android SDK, in `ANDROID_HOME` or in Android Studio's default folder. Their first
argument is the `launcher.sh` of the distribution to test. The commands below use the one with the native executables.
The scripts don't build it: after a change, build it again first.

### Incremental output against clean builds

```bash
bun fork/benchmark/compare-incremental.ts build/tasks/_amper-cli_buildNative@amper-distribution/dist/bin/launcher.sh
```

The script makes one edit after the other. After each it builds incrementally and clean, and compares the compiled
output. It names every file that is different, missing or left over, and exits with 1 if there is one or if a build fails.
Run it after every change to incremental compilation.

Only the distribution with the native executables contains the fork's incremental compiler. With the other one the script
also runs, but it doesn't test that compiler, so a pass says nothing about a change to it.

### One build

```bash
bun fork/benchmark/measure-builds.ts build/tasks/_amper-cli_buildNative@amper-distribution/dist/bin/launcher.sh clean
```

This prints the time, CPU time and peak memory of a clean build, and how many processes it left running. In place of
`clean`, `edit` measures the build after an edit of one function body, and `test` measures a run of the tests. To measure
the distribution without the native executables, pass its launcher instead.

The line ends with the machine's load before the build. Compare only measurements taken under a similar load.

### Several builds at once

```bash
bun fork/benchmark/measure-builds.ts build/tasks/_amper-cli_buildNative@amper-distribution/dist/bin/launcher.sh clean --copies 1,2,4 --files 900
```

This measures one build, then two at once, then four, each of its own copy of the project. `--files` enlarges the project
to that many Kotlin files. The benchmark stops when less than 12% of the memory is free; `--min-free` sets another
percentage.

## Contributing to JetBrains' project

The rest of this file is JetBrains' text and is about their project, formerly called Amper, not about this fork.

The best way to contribute to Amper right now is to try it and share your feedback. Your input will help immensely in defining the future direction of the project.

Submit your ideas in the [tracker](https://youtrack.jetbrains.com/issues/AMPER) or join the [Slack channel](https://kotlinlang.slack.com/archives/C062WG3A7T8) for discussions.

As we perform various experiments around the build tool experience, the release branch becomes outdated quickly. Thus, while appreciated, external contributions to the code base will probably bring little value. Until the project development stabilizes, we encourage you to provide feedback instead.
