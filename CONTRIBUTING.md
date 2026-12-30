# Contributing to this fork

This is a fork of [JetBrains' Kotlin Toolchain](https://github.com/JetBrains/kotlin-toolchain). It differs in these ways:

- It builds Android apps without Gradle, also in
  [variants of the app's own](docs/src/user-guide/product-types/android-app.md#variants).
- It packages desktop apps as a [DMG for macOS](docs/src/user-guide/product-types/jvm-app.md#dmg-for-macos).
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
`konan-compiler` (Kotlin/Native). They are built for macOS on Apple Silicon and for Linux x64, each on a machine of that
kind. They aren't offered for download.

Building them needs:

- Oracle GraalVM 25 or newer;
- the C toolchain that its `native-image` links with: on macOS the Xcode command line tools (`xcode-select --install`),
  on Ubuntu the packages `build-essential` and `zlib1g-dev`, on other Linux distributions the
  [prerequisites that GraalVM lists](https://www.graalvm.org/latest/reference-manual/native-image/#prerequisites);
- about 15 GB of free memory. GitHub's Linux runner, which has 16 GB in total, gets 8 GB of swap for it.

```bash
GRAALVM_HOME=/path/to/graalvm ./kotlin do buildNativeDistribution
```

The result is in `build/tasks/_amper-cli_buildNative@amper-distribution/dist`. To check it too, use the command under
[Checking the native executables](#checking-the-native-executables) instead.

To keep cores free for other work, set `BUILD_SLOT_CPUS` to the number of threads that each run of `native-image` may
use. It limits neither the memory nor the rest of the build, such as compiling Kotlin. Without it, `native-image` chooses
the number itself and can use every core.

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
- the native executables, which have [their own command](#checking-the-native-executables);
- the comparison and the benchmark below.

Run what your change needs of these yourself: `./kotlin test -m <module> --include-classes <class>` runs one test class,
named with its package. The tests of `amper-cli-test`, `amper-wrapper-test` and `amper-mobile-test` first build the
distribution with the native executables, so they need what that build needs. For the first two modules, GitHub runs the
[test classes that a pull request changes](#integration-tests-with-the-native-executables).

GitHub runs `bun fork/check.ts` on every pull request to `no-gradle`, which can't be merged until it passes. A second
required check limits the number of changed lines; the `oversize` label lifts that limit.

### Checking the native executables

One command builds the distribution with the native executables and checks it on the machine it runs on. It needs what
[the build](#with-the-native-executables) needs, and what
[the scripts that compare and measure builds](#comparing-and-measuring-builds) need:

```bash
GRAALVM_HOME=/path/to/graalvm bun fork/native/build-and-check.ts
```

After the build it runs these checks:

| Check | What it does |
| --- | --- |
| `glibc` | names the glibc version that the executables need; runs only on Linux |
| `apps` | builds a desktop and an Android app and runs their tests |
| `kotlin-native` | builds a Kotlin/Native app for the machine's system and runs it |
| `incremental` | compares [incremental output against clean builds](#incremental-output-against-clean-builds) |
| `clean`, `edit`, `test` | [measure a build](#one-build) or a test run of a larger test project |

The checks set `KOTLIN_CLI_RUNTIME=native`. With it, a build that needs the JVM for the CLI or for the Kotlin/JVM, Java or
Kotlin/Native compiler fails and says why, instead of using the JVM. Other compilers and code generators, such as those
for Kotlin/JS, Kotlin/Wasm and Kotlin metadata, and KSP, run on the JVM without failing the build. Every check but
`glibc` and `incremental` also fails if a process is left running.

A failed check doesn't stop the others, but if the build fails, none runs. The command ends with one line per step and
exits with 1 if any failed or was not run. To run only some checks, name them. To check a distribution that is already
built, pass its launcher:

```bash
bun fork/native/build-and-check.ts --launcher build/tasks/_amper-cli_buildNative@amper-distribution/dist/bin/launcher.sh apps kotlin-native
```

GitHub runs the whole command on Linux x64, on every push to `no-gradle` and on each pull request to it that changes
the sources of the executables, their build, the scripts of the command, or a `.kt` file in the `test` folder of
`amper-cli-test` or `amper-wrapper-test`. You can also start the workflow "Native executables on Linux" by hand. It isn't
a required check: a pull request can be merged while it runs or after it failed.

### Integration tests with the native executables

After its checks, `fork/native/build-and-check.ts` can run test classes of `amper-cli-test` and `amper-wrapper-test` with
the distribution it built. It runs none unless you choose them, by name or by what changed since a commit:

```bash
GRAALVM_HOME=/path/to/graalvm bun fork/native/build-and-check.ts --test-classes "TypoTest AmperInstallerTest" kotlin-native
GRAALVM_HOME=/path/to/graalvm bun fork/native/build-and-check.ts --tests-changed-since "$(git merge-base HEAD origin/no-gradle)"
```

The first command names a check, `kotlin-native`, so that only this one runs before the tests. The second runs all checks,
then the test classes in every changed file that Git tracks. Neither option can be combined with `--launcher`.

On a pull request, GitHub runs the test classes in the `.kt` files that it adds or changes in the `test` folders of the
two modules. A file that holds only a base class or helpers, a test resource or a test project selects no test class. If
you change one of those, start the workflow on your branch and name the classes to run:

```bash
gh workflow run native-linux.yml --repo dev-marzahn/kotlin-toolchain --ref <branch> -f test-classes="TypoTest AmperInstallerTest"
```

Besides "passed" and "failed", a test class can have one of these results:

- "skipped": the machine can run none of its tests, for example because they need macOS. This doesn't fail the run. If only
  some of its tests are skipped, the class can still pass, and its line says how many were.
- "not run": the build failed, or, with "no time left", the run reached its time limit before the class started. This
  fails the run. If the build failed, fix it first: until then, no test class runs.

A class that is running at the time limit is stopped and counts as failed. After a run that reached the limit, start the
workflow again with the stopped class and those with "no time left".

GitHub's workflow sets the time limit with `--end-after <minutes>`; without that option there is none.

The workflow runs on Linux, so it can't run the tests that need macOS or Windows. Run those that need macOS on a Mac, with
the same command. The command doesn't run the tests of `amper-mobile-test` and `amper-backend-test`: run them yourself
with `./kotlin test`, as under [Checking a change](#checking-a-change). Those of `amper-mobile-test` need a Mac.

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

If a build fails or leaves a process running, the script exits with 1. It prints the command line of each process left
running and stops it.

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
