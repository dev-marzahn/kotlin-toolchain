# Contributing to this fork

This is a fork of [JetBrains' Kotlin Toolchain](https://github.com/JetBrains/kotlin-toolchain).
[`CHANGES.txt`](CHANGES.txt) says what it does differently.

The fork's work is on the `no-gradle` branch: start from it and open pull requests against it. `main` is JetBrains' own
branch and takes no changes of the fork.

If something breaks in the fork, open a pull request here that fixes it. Report it to JetBrains only if it also happens
with their release.

## Building the distribution

Every distribution contains [a list of what differs from JetBrains' version](#the-statement-of-changes), which the build
takes from Git. With or without the native executables, the build therefore needs a Git checkout with its whole history,
and JetBrains' `main` as `origin/main`. A full clone of this repository has both. A shallow clone is not enough; this
completes one:

```bash
git fetch --unshallow origin main:refs/remotes/origin/main
```

If the history is complete and only `origin/main` is missing, leave out `--unshallow`.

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
kind. The [releases, nightlies and canaries](#releases) contain those for Linux. For the Mac, build them yourself.

Building them needs:

- Oracle GraalVM 25.0.4, under the GraalVM Free Terms and Conditions. The build stops with any other version or license;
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

Run `bin/launcher.sh` of either result from the project's folder, with the arguments you would give to `./kotlin`:

```bash
/path/to/kotlin-toolchain/build/tasks/_amper-cli_buildUnpacked@amper-distribution/dist/bin/launcher.sh build
```

If an iOS app has no `module.xcodeproj`, the build generates one that contains the path to the launcher, so don't commit
that one. A project created with `init` or `new` through the launcher gets no `kotlin` and `kotlin.bat`.

### The archives and scripts of a version

A project's `kotlin` and `kotlin.bat` name one version of the toolchain. They download its archive for the machine they
run on and check the archive's checksum. The build can make three archives. GitHub's workflows make the last two:

| Archive | For | Command |
| --- | --- | --- |
| `kotlin-cli-<version>-macos-aarch64.tgz` | macOS on Apple Silicon, with the native executables | `packNativeArchive`, on such a Mac |
| `kotlin-cli-<version>-linux-x64.tgz` | Linux x64, with the native executables | `packNativeArchive`, on such a machine |
| `kotlin-cli-<version>-jvm.tgz` | every other system, runs on the JVM | `packJvmArchive`, on any machine |

`KOTLIN_TOOLCHAIN_VERSION` sets the version, which looks like `100.0.0` or `100.0.0+5.abc1234`. `packNativeArchive` needs
what [the native executables](#with-the-native-executables) need:

```bash
export KOTLIN_TOOLCHAIN_VERSION=100.0.0
./kotlin do packJvmArchive
GRAALVM_HOME=/path/to/graalvm ./kotlin do packNativeArchive
```

Each command writes its archive to `build/tasks/_amper-cli_<command>@amper-distribution`. `packNativeArchive` makes
only the archive of the system it runs on. Copy the archives to one folder, from which `generateReleaseScripts` takes the
checksums for the scripts. Which archives it needs there depends on `KOTLIN_TOOLCHAIN_WITHOUT_MACOS_EXECUTABLES`:

- If it is `true`, as in the workflows, the folder must contain the archives for Linux x64 and the JVM, and must not
  contain the one for macOS. A Mac then uses the archive for the JVM.
- If it is `false` or not set, the folder must contain all three.

Otherwise `generateReleaseScripts` fails.

To try a version without the archive of the other system, put a copy of the JVM archive under the missing name. Then use
the scripts only on systems whose archive is real.

Generate the scripts with the same version, and with the tag that is part of the address they download from:

```bash
export KOTLIN_TOOLCHAIN_VERSION=100.0.0
export KOTLIN_TOOLCHAIN_RELEASE_TAG=v100.0.0
export KOTLIN_TOOLCHAIN_ARCHIVES_DIR=/path/to/releases/v100.0.0
./kotlin do generateReleaseScripts
```

`kotlin` and `kotlin.bat` are then in `build/tasks/_amper-cli_generateReleaseScripts@amper-distribution`. The address they
download from is `https://github.com/dev-marzahn/kotlin-toolchain/releases/download/<tag>`. To use archives that aren't
there, serve the folder that contains the folder named like the tag:

```bash
python3 -m http.server 8099 --bind 127.0.0.1 --directory /path/to/releases
```

Then copy both scripts into a project and run this from its folder:

```bash
KOTLIN_CLI_DOWNLOAD_ROOT=http://127.0.0.1:8099 ./kotlin build
```

Two scripts check the generated scripts before a version is published. Both need Bun, take the folder with the scripts and
the archives, and serve the archives themselves:

```bash
bun fork/release/check-kotlin.ts <folder> --tag v100.0.0 --version 100.0.0
bun fork/windows/check-kotlin-bat.ts <folder>
```

The first builds a project with `kotlin`, on a Mac on the JVM. With `--image almalinux:9` it builds in a container of that
image instead, with the native executables for Linux x64. The second checks `kotlin.bat` and runs on Windows.

### The licenses of the parts

Each distribution lists the libraries it contains, with their licenses, in `licenses/THIRD-PARTY.txt`. The one with the
native executables also lists the dependencies of `amper-native-compiler` and `amper-konan-compiler`, which are compiled
into the two compilers, in `licenses/THIRD-PARTY-COMPILERS.txt`. The build writes both lists from the entries in
`build-sources/amper-distribution/src`.

`konan-compiler` also contains `kotlin-native-compiler-embeddable.jar` from the Kotlin/Native distribution. The build
neither lists nor checks that jar: it copies the notices of the Kotlin/Native distribution to `licenses/kotlin`.

If a library has no entry, for example after a new dependency or a merge from JetBrains' `main`, the build stops with
"These parts of the distribution have no known license" and the path of each jar. For each of them:

1. Find out its license from its Maven entry and its sources.
2. Look in the jar for code of other projects: classes in their packages, native libraries, JavaScript, and files such as
   `LICENSE`, `NOTICE` and `META-INF/licenses`. A jar's Maven entry often names only the license of its own code.
3. Add the library as group and artifact, without a version. If all of its code is under Apache-2.0 and no notice has to
   go with it, add it to `apacheLicensedModules.kt`. Otherwise add it to `knownLicenses.kt`, with every license that
   applies and the copyright notices that they ask for.
4. If a license is not in the `License` enum in `thirdPartyParts.kt`, add it there, and its text as
   `build-sources/amper-distribution/resources/licenses/<id>.txt`. Both of these are off unless you set them, and the
   build doesn't notice a missing one:
   - `asksForCopyrightNotice = true` if the license asks for the copyright notice to go with the library. An entry
     without a notice then fails.
   - `asksForSourceAddress = true` if the license asks you to say where the source code is, as the MPL and the EPL do.
     The list then gives an address for it.

Then run the tests of the lists and build again:

```bash
./kotlin test -m amper-distribution --include-classes ThirdPartyPartsTest
./kotlin do buildUnpackedDistribution
```

If the list gives a `Source:` address for the library, open it. The build always writes an address on Maven Central, also
for a library from another repository, and doesn't check that it exists.

Only a build with the native executables checks the dependencies of `amper-native-compiler` and `amper-konan-compiler`.
Run one after a change to them.

The build doesn't notice when a library it knows changes its license or includes other code. When you update a library,
check its entry too.

### The statement of changes

Each distribution says in `CHANGES.txt` what the fork changed. The build puts it together from two parts:

- [`CHANGES.txt`](CHANGES.txt) in the root of the repository, written by hand. It says what the fork does differently.
  When that changes, update it.
- What the build adds from Git: the commit of JetBrains' that the fork is based on, and the files that were changed,
  removed and added since. The commit is the newest one that your branch and `origin/main` share. Uncommitted changes
  count too, except files that Git doesn't track yet.

After a merge from JetBrains, `origin/main` must contain the commit you merged. Otherwise the build passes, but the list
also names files that only JetBrains changed. If you merged from another remote, first bring the fork's `main` up to
JetBrains', then fetch it:

```bash
gh repo sync dev-marzahn/kotlin-toolchain --source JetBrains/kotlin-toolchain --branch main
git fetch origin main:refs/remotes/origin/main
```

## Checking a change

The check needs [Bun](https://bun.sh):

```bash
bun fork/check.ts
```

It compares your work, uncommitted files included, with the commit where your branch left `origin/no-gradle`. Set
`BASE_SHA` to compare with another commit. Then it runs:

- the tests of the scripts: all of them if a file under `fork/` changed, otherwise only the one that checks the names in
  `fork/slow-tests.ts`;
- `./kotlin build`;
- the fast tests of each module with a changed file, and those of `repository-restrictions`, which hold the
  repository's own rules. A changed file that belongs to no module, such as `libs.versions.toml`, runs the fast tests of
  every module, except in folders that no fast test reads, such as `docs/`, `examples/` and `.github/`.

A change to Markdown files alone builds and tests nothing.

The check leaves out:

- the [integration tests](#integration-tests) and every test tagged `slow`;
- the [slow test classes](#slow-test-classes);
- the tests of modules that only depend on a changed one;
- the native executables, which have [their own command](#checking-the-native-executables);
- [the comparison and the benchmark](#comparing-and-measuring-builds).

Run what your change needs of these yourself, a module's tests with
`./kotlin test -m <module> --include-classes <class>`, where `<class>` includes the package.

### Slow test classes

The check leaves out these test classes, which download libraries, Android SDK packages or JDKs. With them, the check of
a pull request can take more than 10 minutes.

| Test class | Module |
| --- | --- |
| `org.jetbrains.amper.dependency.resolution.BuildGraphTest` | `dependency-resolution` |
| `org.jetbrains.amper.android.sdk.provisioning.AndroidSdkProviderTest` | `amper-android-sdk-provisioning` |
| `org.jetbrains.amper.jdk.provisioning.JdkProviderTest` | `amper-jdk-provisioning` |
| `org.jetbrains.amper.frontend.dr.resolver.DiagnosticsTest` | `dr` |
| `org.jetbrains.amper.frontend.dr.resolver.ModuleDependenciesGraphMultiplatformTest` | `dr` |
| `org.jetbrains.amper.frontend.dr.resolver.DependencyInsightsTest` | `dr` |

If a file in the module of such a class changed, Markdown aside, the check runs a few tests of the class: those that
`fork/slow-tests.ts` lists as its `keptTests`. If you rename or remove one of the classes or of these tests, update that
file, or the check fails.

When you add, rename or remove a class in `fork/slow-tests.ts`, update the table above too: the check doesn't compare
them. A change to the `keptTests` needs only that file.

After a change to what one of the classes tests, run the whole class yourself:

```bash
./kotlin test -m dr --include-classes org.jetbrains.amper.frontend.dr.resolver.DependencyInsightsTest
```

### What GitHub runs

On every pull request to `no-gradle`, GitHub runs `bun fork/check.ts` and a check that limits the number of changed
lines; the `oversize` label lifts that limit. A pull request can't be merged until both pass. It doesn't build the native
executables or run an integration test.

The workflow "Nightly" does both, every night on `no-gradle`. If all of these jobs pass, it [publishes a
nightly](#releases). They run on Linux x64:

| Job | What it runs |
| --- | --- |
| `Check of every module` | `bun fork/check.ts --every-test`: the build, all tests of the scripts and the fast tests of every module, with the [slow test classes](#slow-test-classes) in full |
| `Native executables` | [the build and every check of the native executables](#checking-the-native-executables) |
| `Integration tests` | the tests of `amper-cli-test` and `amper-wrapper-test` that can run on Linux |

The nightly skips a commit that already passed one. You can also start it by hand, for example to test your branch before
you merge it. A run started by hand never skips the commit:

```bash
gh workflow run nightly.yml --repo dev-marzahn/kotlin-toolchain --ref <branch>
```

Without `--ref` it tests `no-gradle`. Only one nightly runs at a time, whatever its branch, and only one more can wait:
starting another cancels the waiting one, which can be the scheduled run.

The run's summary names the failed and skipped Kotlin tests of the first and the last job. Failures of the scripts' tests
are only in the first job's log, and the results of `Native executables` only in that job's.

### Releases

| Version | When it is published | Tag |
| --- | --- | --- |
| Canary | after every push to `no-gradle`, such as a merge | `canary` |
| Nightly | when a nightly on `no-gradle` passes | `nightly` |
| Release | when you promote a nightly | `v<version>` |

The next canary or nightly replaces the previous one. All three get `kotlin`, `kotlin.bat`, `SHA256SUMS` and the archives
for Linux x64 and the JVM. A canary and a nightly also get `based-on.md`, which names the JetBrains commit they are based
on. Before publishing, the workflows run
[both check scripts](#the-archives-and-scripts-of-a-version): `kotlin` in AlmaLinux 9 and in Ubuntu 22.04, 24.04 and 26.04,
and `kotlin.bat` on Windows. The nightly also runs `kotlin` on a Mac.

To make a release, promote a nightly with a version of the form `X.Y.Z`, `100.0.0` or higher:

```bash
gh workflow run promote.yml --repo dev-marzahn/kotlin-toolchain -f version=100.0.0 -f nightly=<commit>
```

Without `nightly`, it takes the current one. The workflow builds the archives of that commit again with the release's
version and checks them. Then it waits for a review in the environment `release`, and publishes after the approval.

A nightly can become a release only if its whole run passed. GitHub sometimes has no Mac for the nightly's check. The
nightly is then published without it, but its run isn't green, so it can't be promoted. The workflow "Retry" starts the
check again until GitHub has a Mac, for about 12 hours, and doesn't publish the nightly again. If the check passes, the
nightly can be promoted. If it fails or never gets a Mac, promote a later nightly.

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

### Integration tests

The integration tests are in the modules in `sources/test-integration`. This runs one test class, named with its package:

```bash
GRAALVM_HOME=/path/to/graalvm ./kotlin test -m amper-cli-test --include-classes org.jetbrains.amper.cli.test.core.TypoTest
```

The tests of `amper-cli-test`, `amper-wrapper-test` and `amper-mobile-test` first build the distribution with the native
executables, so they need what [that build](#with-the-native-executables) needs. Those of `amper-backend-test` don't.
On Ubuntu, those of `amper-cli-test` also need the package `libcurl4-openssl-dev`: `CinteropTest` compiles against its
headers.

A pull request runs none of them, and [the nightly](#what-github-runs) only some. Run the others yourself: those of
`amper-backend-test`, and on a Mac those that need macOS, which include all of `amper-mobile-test`.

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

As we perform various experiments around the build tool experience, the release branch becomes outdated quickly. Thus, while appreciated, external contributions to the code base will probably bring little value. Until the project development stabilizes, we encourage you to provide feedback instead.
