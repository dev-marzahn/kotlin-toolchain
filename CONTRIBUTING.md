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
kind. A [version](#making-a-version) contains both.

Building them needs:

- Oracle GraalVM 25.0.4, under the GraalVM Free Terms and Conditions. The build stops with any other version or license;
- the C toolchain that its `native-image` links with: on macOS the Xcode command line tools (`xcode-select --install`),
  on Ubuntu the packages `build-essential` and `zlib1g-dev`, on other Linux distributions the
  [prerequisites that GraalVM lists](https://www.graalvm.org/latest/reference-manual/native-image/#prerequisites);
- about 15 GB of free memory, of which one run of `native-image` takes up to 11 GB. The runs follow each other. GitHub's
  Linux runner, which has 16 GB in total, gets 8 GB of swap for it.

```bash
GRAALVM_HOME=/path/to/graalvm ./kotlin do buildNativeDistribution
```

The result is in `build/tasks/_amper-cli_buildNative@amper-distribution/dist`. To check it too, use the command under
[Checking the native executables](#checking-the-native-executables) instead.

This builds the executables for development: `native-image` runs with `-Ob`, which builds faster and makes slower
executables. If `KOTLIN_TOOLCHAIN_VERSION` is set, it builds those of [a version](#the-archives-and-scripts-of-a-version),
with full optimization.

Builds for development share their executables between all worktrees, in the folder `native-executables` of the
toolchain's cache: `~/Library/Caches/JetBrains/Kotlin` on macOS, `~/.cache/JetBrains/Kotlin` on Linux, or the folder that
`KOTLIN_SHARED_CACHE_DIR` names. A build takes each executable from there if nothing that goes into it changed: its
libraries, metadata and options, and GraalVM. Otherwise it builds the executable and adds it. For each executable the
build prints which of the two it did. One build uses the folder at a time, so another one waits. Of each executable,
the folder keeps the 5 builds that were used last, and none that wasn't used for 14 days. To empty the folder, delete it
while no build runs:

```bash
rm -r ~/Library/Caches/JetBrains/Kotlin/native-executables
```

A build adds each executable when it is finished. So if a build is stopped, the next one goes on with the executables that
are left.

The build of a version neither takes executables from this folder nor adds any.

On a Mac with an M4 Max and 48 GB of memory, with `BUILD_SLOT_CPUS=5` and other programs running, a build for development
took the times below. Only the rebuild of all three executables, which mostly follows a new Kotlin version, may take more
than 5 minutes.

| What changed since the executables in the folder were built | Time |
| --- | --- |
| the folder is empty, or both compilers and `kotlin-cli` changed, in a worktree that was never built | 5 min 30 s |
| `konan-compiler` and `kotlin-cli`, in a worktree that was never built | 3 min 40 s |
| only `kotlin-cli`, in a worktree that was never built | 2 min 50 s |
| nothing but a file that is not code, in a built worktree | 6 s |

To keep cores free for other work, set `BUILD_SLOT_CPUS` to the number of threads that each run of `native-image` may
use. It limits neither the memory nor the rest of the build, such as compiling Kotlin. Without it, `native-image` chooses
the number itself and can use every core.

An executable contains only the code that `native-image` finds from its main class. What the code looks up by name while
it runs, by reflection, a service loader, JNI or as a resource, must be listed. If it isn't, the lookup fails only when the
code runs. The list of an executable comes from these places:

| Where | What it lists |
| --- | --- |
| the `native-image` folder of `amper-cli`, `amper-native-compiler` and `amper-konan-compiler` | reachability metadata, recorded from runs or written by hand |
| `serializerMetadata.kt` in `build-sources/amper-distribution/src` | the serializers of the toolchain's own classes in `kotlin-cli`, which each build finds itself |
| `preservedPackages` in `addNativeCli.kt` and `nativeCompilers.kt`, in the same folder | packages that are kept whole |

Keep a package whole only if its code finds classes by a rule that recorded runs can miss. A whole package makes the
executable larger and its build slower. The compilers keep these:

- both keep the packages of the PSI, the compiler's model of source files, that contain its services and the interfaces of
  its listeners;
- `konan-compiler` also keeps the packages that call native libraries: `clang`, `llvm`, `kotlinx.cinterop` with its
  subpackages, `org.jetbrains.kotlin.backend.konan.llvm` and `org.jetbrains.kotlin.native.interop.indexer`. It also keeps
  `org.jetbrains.kotlin.cli.common.arguments`, whose classes hold the compiler's arguments.

When a compiler reads an extension point, it loads the point's class by name, even if no extension is registered for it.
If such a class is not in a package that is kept, it must be in the metadata. The metadata in
`sources/amper-native-compiler/native-image/kotlin` applies to both compilers.

After an update of the bundled Kotlin version or of a library in an executable, its metadata must be recorded again, and
the profile of `kotlin-compiler` too. [Step 7 of a merge](#7-record-the-metadata-of-kotlin-cli) says how to do it for
`kotlin-cli`. This file has no instructions for recording the two compilers.

To find out what an executable lacks, for example after you add or update a library, build executables that report it:

```bash
export NATIVE_IMAGE_OPTIONS="--exact-reachability-metadata -R:MissingRegistrationReportingMode=Warn"
GRAALVM_HOME=/path/to/graalvm ./kotlin do buildNativeDistribution
unset NATIVE_IMAGE_OPTIONS
```

Then use this distribution for everything that runs the library's code, error messages included. `kotlin-cli` prints
each missing entry as a `Missing...RegistrationError` with the place that looked it up. Those of the compilers can also be
in the `debug.log` of the build, in the project's `build/logs`. An entry that the code can do without needs nothing: for
example, the JDK looks up `MacOSXFileSystem#isRoutable`, and everything works without it. Add every other one to the
metadata. Code that no run reached reports nothing, so also search the library for reflection and service loaders.

The next build without `NATIVE_IMAGE_OPTIONS` puts the usual executables back. The folder that the worktrees share never
mixes up the two.

If the `native-image` folder of an executable contains a `profile.iprof.gz`, the build of a version uses it for
profile-guided optimization, which only Oracle GraalVM supports.

### Using a build in another project

Run `bin/launcher.sh` of either result from the project's folder, with the arguments you would give to `./kotlin`:

```bash
/path/to/kotlin-toolchain/build/tasks/_amper-cli_buildUnpacked@amper-distribution/dist/bin/launcher.sh build
```

If an iOS app has no `module.xcodeproj`, the build generates one that contains the path to the launcher, so don't commit
that one. A project created with `init` or `new` through the launcher gets no `kotlin` and `kotlin.bat`.

### The archives and scripts of a version

A project's `kotlin` and `kotlin.bat` name one version of the toolchain. They download its archive for the machine they
run on and check the archive's checksum. A version has three archives, which [a workflow](#making-a-version) builds and
publishes. These commands build them yourself:

| Archive | For | Command |
| --- | --- | --- |
| `kotlin-cli-<version>-macos-aarch64.tgz` | macOS on Apple Silicon, with the native executables | `packNativeArchive`, on such a Mac |
| `kotlin-cli-<version>-linux-x64.tgz` | Linux x64, with the native executables | `packNativeArchive`, on such a machine |
| `kotlin-cli-<version>-jvm.tgz` | every other system, runs on the JVM | `packJvmArchive`, on any machine |

`KOTLIN_TOOLCHAIN_VERSION` sets the version, which looks like `100.0.0`. `packNativeArchive` needs what
[the native executables](#with-the-native-executables) need:

```bash
export KOTLIN_TOOLCHAIN_VERSION=100.0.0
./kotlin do packJvmArchive
GRAALVM_HOME=/path/to/graalvm ./kotlin do packNativeArchive
```

Each command writes its archive to `build/tasks/_amper-cli_<command>@amper-distribution`. `packNativeArchive` makes
only the archive of the system it runs on.

If `KOTLIN_TOOLCHAIN_LAST_VERSION_DIR` names a folder with the unpacked native archive of an earlier version,
`packNativeArchive` takes `kotlin-compiler` and `konan-compiler` from it, each only if nothing that goes into it changed:
its libraries, metadata, profile and options, and GraalVM. The archive lists these in `compilers/<name>/inputs.txt`.
Otherwise the command builds the compiler and prints what changed. It uses this folder only if `KOTLIN_TOOLCHAIN_VERSION`
is set.

Copy the archives to one folder, from which `generateReleaseScripts` takes the checksums for the scripts. It fails if one
of the three is missing. To try a version without the archive of another system, put any file there under the missing
name. Then use the scripts only on systems whose archive is real.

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

The first installs the version with `kotlin` on a Mac, then builds and runs an app for the JVM and a Kotlin/Native app with
the native executables. With `--image almalinux:9` it does that in a container of that image for Linux x64. The second
checks `kotlin.bat` and runs on Windows.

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
also names files that only JetBrains changed. If you merged from another remote,
[update the fork's `main`](#1-update-the-forks-main) and fetch it.

## Checking a change

The check needs [Bun](https://bun.sh):

```bash
bun fork/check.ts
```

It compares your work, uncommitted files included, with the commit where your branch left `origin/no-gradle`. Set
`BASE_SHA` to compare with another commit. Then it runs:

- the tests of the scripts: all of them if a file under `fork/` changed, otherwise only those that check the lists in
  `fork/slow-tests.ts`, `fork/check-plan.ts`, `fork/integration/costly-tests.ts` and `fork/integration/affected-tests.ts`
  against the modules and tests;
- `./kotlin build` for every module but `amper-cli` and `amper-backend-test`, which depends on it;
- the fast tests of each module with a changed file, of `repository-restrictions`, which hold the repository's own
  rules, and of `amper-cli`. A change to `libs.versions.toml` also runs those of `amper-distribution`, which read it.
  Any other changed file that belongs to no module adds no tests. This step also compiles `amper-backend-test`, without
  running its tests.

`--only build` runs the first two steps, and `--only tests` the last one. Together they compile every module with its
tests. A change to Markdown files alone builds and tests nothing.

`--changed-modules <n>` tests at most that many of the changed modules, those with the most changed files.
`repository-restrictions` and `amper-cli` don't count, and every module is still compiled. `libs.versions.toml` counts
as a changed file of `amper-distribution`, so the limit can leave out the tests of that module too. GitHub sets this
limit because the tests of many modules, for example after a merge from JetBrains, take longer than 5 minutes. Without
the option, the check tests all changed modules: run it before you open a pull request.

The check leaves out:

- the [integration tests](#integration-tests) and every test tagged `slow`;
- the [slow test classes](#slow-test-classes);
- the tests of modules that only depend on a changed one, and after an upgrade in `libs.versions.toml` those of the
  modules that use the library;
- the native executables, which have [their own command](#checking-the-native-executables);
- [the comparison and the benchmark](#comparing-and-measuring-builds).

The log names each changed module and each slow test class of a tested module that it leaves out. Run what your change
needs of these yourself, a module's tests with `./kotlin test -m <module> --include-classes <class>`, where `<class>`
includes the package. `bun fork/check.ts --every-test` runs the fast tests of every module, slow test classes included.

### Slow test classes

The check leaves out the test classes that `fork/slow-tests.ts` lists, even after a change to their module, to keep the
checks of a pull request under 5 minutes. Most of the classes download libraries, Android SDK packages or JDKs, or
compile small projects.

`AndroidLintTest` is the only class of `amper-android-lint-test`, so a change to that module runs none of its tests. If
you rename or remove one of the listed classes, update the file, or the check fails.

After a change to what one of the classes tests, run the class yourself:

```bash
./kotlin test -m dr --include-classes org.jetbrains.amper.frontend.dr.resolver.DependencyInsightsTest
```

### What GitHub runs

On every pull request to `no-gradle`, GitHub runs these checks next to each other. A pull request can't be merged until
all of them pass:

| Check | What it runs |
| --- | --- |
| `check / Run fastCheck` | `bun fork/check.ts --only build` |
| `tests / Run fastCheck` | `bun fork/check.ts --only tests --changed-modules 4` |
| `pr-size / Count changed lines` | a limit on the number of changed lines, which the `oversize` label lifts |

None of them builds the native executables or runs an integration test.

The workflow "Nightly" runs these jobs next to each other every night on `no-gradle`, on Linux x64. It builds no native
executable and publishes nothing:

| Job | What it runs |
| --- | --- |
| `Check of every module` | `bun fork/check.ts --every-test`: the build, all tests of the scripts and the fast tests of every module, with the [slow test classes](#slow-test-classes) |
| `Integration tests of core, compose and dependencies` | the tests of `amper-cli-test` in these packages |
| `Integration tests of testing and publication` | the tests of `amper-cli-test` in these packages |
| `Integration tests of android and smoke` | the tests of `amper-cli-test` in these packages |
| `Integration tests of everything else` | the tests of `amper-cli-test` in all other packages, and those of `amper-wrapper-test` |

The integration tests run on the JVM distribution, and those that can't run on Linux are skipped. The packages in the
names are those under `org.jetbrains.amper.cli.test`, each with its subpackages. `Integration tests of everything else`
excludes the packages that the other jobs name, so it also runs a new package, without a change to the workflow. When you
change the packages of a job in `.github/workflows/nightly.yml`, keep that list of excluded packages the same as those of
the other jobs together: a package missing from it runs twice, and one that only it names never runs.

The nightly skips a commit that already passed one. You can also start it by hand, for example to test your branch before
you merge it. A run started by hand never skips the commit:

```bash
gh workflow run nightly.yml --repo dev-marzahn/kotlin-toolchain --ref <branch>
```

Without `--ref` it tests `no-gradle`. Only one nightly runs at a time, whatever its branch, and only one more can wait:
starting another cancels the waiting one, which can be the scheduled run.

The run's summary names the failed and skipped Kotlin tests of every job. Failures of the scripts' tests are only in the
log of `Check of every module`.

### Making a version

The fork's maintainer makes a version by starting the workflow "Version". Nothing else starts it.

1. Look at the last [nightly](#what-github-runs) of `no-gradle`. The workflow doesn't run its tests again, so make a version
   only of a commit that passed it.
2. Choose a version of the form `X.Y.Z`, `100.0.0` or higher, that has no tag yet.
3. Start the workflow. It builds the newest commit of `no-gradle` at that moment:

   ```bash
   gh workflow run version.yml --repo dev-marzahn/kotlin-toolchain --ref no-gradle -f version=100.0.0
   ```

4. Open the run on GitHub. Its title names the version and the commit. Approve it once, with "Review deployments" for the
   environment `release`. Nothing is built before that.
5. Don't merge a change to a workflow file until the run has ended: GitHub can then refuse to tag the older commit.

After the approval, the run does this, and stops at the first job that fails:

| Job | What it does |
| --- | --- |
| `Archive for Linux x64` | builds the archive, runs [every check of the native executables](#checking-the-native-executables) and the [integration tests](#integration-tests) that need them |
| `Archive for the JVM and scripts to check` | builds the archive, and `kotlin` and `kotlin.bat` with a stand-in for the Mac's checksum |
| `Build a project in …`, `Check kotlin.bat on Windows` | [check the scripts](#the-archives-and-scripts-of-a-version) in AlmaLinux 9, Ubuntu 22.04, 24.04 and 26.04, and on Windows |
| `Archive for the Mac and final scripts` | builds the archive and the final scripts, installs the version with `kotlin`, builds apps with it and runs the integration tests that need both a Mac and the native executables |
| `Publish the version` | publishes the release `v<version>` with the three archives, `kotlin`, `kotlin.bat`, `SHA256SUMS` and notes, and [attests](docs/src/cli/index.md#checking-a-download) the files |

The job for the Mac runs on a machine of [Blacksmith](https://www.blacksmith.sh), which costs 20 of the 3,000 free minutes
that a month has for each minute of the job. A job that builds both compilers takes about 16 minutes and costs about 320; one
that takes them from the last version takes about 12 and costs about 240. It is stopped after 25 minutes, so it costs 500
at most. It starts only when everything before it has passed. All other jobs run on GitHub's free machines.

A run that fails or that you cancel before its last step publishes nothing and leaves no tag. Start the failed jobs again
from the run's page, or start the workflow again with the same version. If the job for the Mac runs again, it costs its
minutes again.

After the run has published the version, add its scripts to the repository in a pull request:

```bash
version=100.0.0
released=sources/amper-wrapper/testResources/released-scripts/v$version
gh release download "v$version" --repo dev-marzahn/kotlin-toolchain --dir "$released" \
  --pattern kotlin --pattern kotlin.bat --pattern SHA256SUMS &&
  (cd "$released" && shasum -a 256 --check --ignore-missing SHA256SUMS && rm SHA256SUMS) &&
  chmod +x "$released/kotlin" &&
  for example in examples/*/; do cp "$released/kotlin" "$released/kotlin.bat" "$example"; done
```

If a checksum doesn't match, the examples stay as they are. Delete the version's folder in `released-scripts` and run the
commands again.

- `released-scripts` holds the scripts of every released version, unchanged. `ReleasedScriptsTest` checks that each of them
  can start the archives of later versions. Never remove or edit one: projects use them.
- Every example has the scripts of the newest version. `ExampleScriptsTest` fails if one has others.

Then build each example on a Mac with `./kotlin build`, from its folder.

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
| `plugin` | builds the same apps with a plugin that checks code, and runs its check |
| `kotlin-native` | builds a Kotlin/Native app for the machine's system and runs it |
| `incremental` | compares [incremental output against clean builds](#incremental-output-against-clean-builds) |
| `clean`, `edit`, `test` | [measure a build](#one-build) or a test run of a larger test project |

The checks set `KOTLIN_CLI_RUNTIME=native`. With it, a build that needs the JVM for the CLI or for the Kotlin/JVM, Java or
Kotlin/Native compiler fails and says why, instead of using the JVM. Other compilers and code generators, such as those
for Kotlin/JS, Kotlin/Wasm and Kotlin metadata, KSP, and the tasks of a project's own plugins, run on the JVM without
failing the build. A project with Maven plugins needs the JVM for the CLI. Every check but `glibc` and `incremental` also
fails if a process is left running.

A failed check doesn't stop the others, but if the build fails, none runs. The command ends with one line per step and
exits with 1 if any failed or was not run. To run only some checks, name them. To check a distribution that is already
built, pass its launcher:

```bash
bun fork/native/build-and-check.ts --launcher build/tasks/_amper-cli_buildNative@amper-distribution/dist/bin/launcher.sh apps kotlin-native
```

### Integration tests

The integration tests are in the modules in `sources/test-integration`. This runs one test class, named with its package:

```bash
./kotlin test -m amper-cli-test --include-classes org.jetbrains.amper.cli.test.core.TypoTest
```

The tests of `amper-cli-test`, `amper-wrapper-test` and `amper-mobile-test` first build a distribution and run the CLI from
it. On a Mac with Apple Silicon it is the one [with the native executables](#with-the-native-executables), so set
`GRAALVM_HOME` there. On every other system it is the one that runs on the JVM. To choose the
distribution yourself, set `KOTLIN_TOOLCHAIN_TEST_EXECUTABLES`: `true` for the native executables, `false` for the JVM.

The tests that check the native executables have the tag `executables`, and those of them that make no sense without them
are skipped on the JVM distribution:

```bash
export GRAALVM_HOME=/path/to/graalvm KOTLIN_TOOLCHAIN_TEST_EXECUTABLES=true
./kotlin test --include-module=amper-cli-test --include-module=amper-wrapper-test --include-tag=executables
```

On Ubuntu, the tests of `amper-cli-test` also need the package `libcurl4-openssl-dev`: `CinteropTest` compiles against its
headers.

#### Before you merge

A pull request runs no integration test, and [the nightly](#what-github-runs) only those that run on Linux, on the JVM,
without `amper-backend-test`. Two commands run them on a Mac. They need [Bun](https://bun.sh), and `GRAALVM_HOME` as above:

```bash
bun fork/integration-tests.ts cheap
bun fork/integration-tests.ts affected
```

| Command | What it runs | What it leaves out |
| --- | --- | --- |
| `cheap` | every integration test that `fork/integration/costly-tests.ts` doesn't list, in less than 5 minutes | the listed tests, each of which takes more than 5 seconds |
| `affected` | the integration tests that your change can affect, costly ones included | the test classes that it can't affect |

Both print what they leave out. The times are those with 5 cores, filled caches and built native executables. After a change
to the CLI, [build the executables](#with-the-native-executables) first.

`affected` compares your work with the same commit as [the check](#checking-a-change), and `BASE_SHA` changes it here too.
If the tests need more than 5 minutes, it runs none of them. It splits them into parts of less than 5 minutes and prints
the command for each:

```bash
bun fork/integration-tests.ts affected --part 1
```

It chooses the tests by the changed files:

- A test class runs when its own file changed. A change to another file in the tests runs the classes in its folder, or
  those of the whole module if the folder has none.
- A test project runs the classes that name it. A change in `examples` also runs the class that builds every example.
- `features` in `fork/integration/affected-tests.ts` lists the sources of single features, such as Android or publishing.
  A change to one of them runs each class that mentions the feature in its own file or in the settings of its test
  projects. It also runs the classes that name no test project, such as those that create one with `init`.
- These run no test: Markdown files, unit tests with their data, and what `sourcesOfNoTest` lists in the same file, such
  as `docs`, `fork` and the build plugins that only check or document code.
- Every other file runs all tests.

A new test needs no entry in `costly-tests.ts`: `cheap` runs it, and so does `affected` if the change can affect it. Add
it, with the seconds of each of its cases, if it takes more than 5 seconds. The check fails when the listed tests no longer
exist, or when the others together no longer fit into 5 minutes. It also fails when `affected-tests.ts` names a source that
is gone: after moving one, update its entry.

This runs every integration test, in about an hour on a Mac:

```bash
./kotlin test -m amper-cli-test -m amper-wrapper-test -m amper-backend-test -m amper-mobile-test
```

#### Cores and caches

The tests of `amper-cli-test` run next to each other, as many at once as the machine has cores. To give them fewer, set
`BUILD_SLOT_CPUS` to the number of cores. Each JVM that they start sees two processors and uses only the JVM's fast
compiler, C1, so that the tests together use about that many cores. The native executables have no such limit, so a run with
many Kotlin/Native compilations can use more.

All worktrees share what the tests download, in the folder `integration test caches` of the toolchain's cache. Several
worktrees can run tests at the same time. A test that needs an empty cache has its own. To empty the folder on a Mac, delete
it while no test runs:

```bash
rm -r ~/Library/Caches/JetBrains/Kotlin/"integration test caches"
```

## Comparing and measuring builds

Both scripts build copies of the test project in `fork/benchmark/project`, in a temporary folder that they remove
afterwards. They need Bun and an Android SDK, in `ANDROID_HOME` or in Android Studio's default folder. Their first
argument is the `launcher.sh` of the distribution to test. The commands below use the one with the native executables.
The scripts don't build it: after a change, build it again first.

The executables of a version are faster than those [for development](#with-the-native-executables). To measure what a
version needs, build the distribution with `KOTLIN_TOOLCHAIN_VERSION` set.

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

This prints the time, CPU time and peak memory of a clean build, and how many processes it left running. To measure the
distribution without the native executables, pass its launcher instead. These can stand in place of `clean`:

- `no-change` measures a build without a change since the last one;
- `edit` measures the build after an edit of one function body;
- `test` measures a run of the tests;
- `check` measures a run of the plugin's check after such an edit. It needs `--with-plugin`.

`--with-plugin` adds the plugin in `fork/benchmark/plugin` to the project. It checks the code that the modules compile for
the JVM, so not the code that is only for Android, and no build runs its check. With and without it, `clean`, `no-change`
and `edit` show what a plugin costs a build that runs none of its tasks.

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

## Merging from JetBrains

The fork merges JetBrains' `main` every second Monday, whatever it contains that day. The fork's maintainer starts the
merge, and starts one early for a fix that the fork needs.

The fork merges `main` and not the releases. A release branch is `main` on the day it was cut, plus a few commits of its
own. Releases would bring the same changes weeks apart, in larger merges with more conflicts.

Do the merge on a Mac: only there can you build a DMG and use Swift packages, which
[recording the metadata](#7-record-the-metadata-of-kotlin-cli) needs. You also need what
[checking the native executables](#checking-the-native-executables) needs. Run all commands from the root of the
repository. They use two variables: set them again in each new terminal.

```bash
export GRAALVM_HOME=/path/to/graalvm
export MERGE_DIR=~/kotlin-toolchain-merge
mkdir -p "$MERGE_DIR"
```

`MERGE_DIR` must be outside the repository. In a folder without a `project.yaml` or `module.yaml`, the CLI uses the project
around it, so a wrong path would build the toolchain instead of a test project.

### 1. Update the fork's `main`

```bash
gh repo sync dev-marzahn/kotlin-toolchain --source JetBrains/kotlin-toolchain --branch main
git fetch origin main:refs/remotes/origin/main no-gradle:refs/remotes/origin/no-gradle
git switch --no-track -c merge-jetbrains origin/no-gradle
```

### 2. Look at the conflicts

This tries the merge without changing a file. It prints the ID of the resulting tree, then the files that conflict:

```bash
git merge-tree --write-tree --name-only --no-messages HEAD origin/main
```

If many files conflict, find out whether one large refactoring causes it. This lists JetBrains' commits to a file:

```bash
git log --oneline HEAD..origin/main -- <file>
```

If so, split the merge into three: up to the commit before the refactoring, through its last commit, and the rest. Each
part is a merge commit of its own, so that you resolve the conflicts of the refactoring apart from the others. To see
what a part conflicts with, put its last commit in place of `origin/main` in the first command.

### 3. Compare features

Check whether JetBrains now has something that the fork built itself. Read the list of their commits:

```bash
git log --oneline HEAD..origin/main
```

Compare it, and their code where a commit looks related, with each entry of [`CHANGES.txt`](CHANGES.txt) and with the
fork's open work:

```bash
gh pr list --repo dev-marzahn/kotlin-toolchain
```

- If their version does what the fork needs, drop the fork's version. Do that in a pull request of its own after the
  merge, never in the merge.
- If it does part of it, say what is missing.

Write the result in the description of the merge's pull request, also when there is nothing.

### 4. Keep a build from before the merge

Build the distribution with the native executables and measure it, then keep it and the dependencies of the two compilers.
Later steps compare with them and use the compilers:

```bash
bun fork/native/build-and-check.ts clean edit
rm -rf "$MERGE_DIR/before"
cp -R build/tasks/_amper-cli_buildNative@amper-distribution/dist "$MERGE_DIR/before"
./kotlin show dependencies -m amper-native-compiler -m amper-konan-compiler > "$MERGE_DIR/compilers-before.txt"
```

Write down the times and the peak memory that the command prints.

### 5. Merge and resolve

```bash
git merge --no-ff --no-commit origin/main
```

For a part of a split merge, name its last commit in place of `origin/main`.

- **A file that the fork deleted stays deleted**, even though it conflicts each time JetBrains edits it. This lists
  these files:

  ```bash
  git status --porcelain | sed -n 's/^DU //p'
  ```

  Read what JetBrains changed in each with `git log -p HEAD..MERGE_HEAD -- <file>`. If the fork does the same work in a
  file of its own, make the change there if it applies. Then delete the file again with `git rm <file>`.
- **What only serves JetBrains' Android build through Gradle stays out.**
- **The examples keep the fork's `kotlin` and `kotlin.bat`.** JetBrains changes these scripts with almost every build of
  theirs, so they conflict in most merges. This takes the fork's again, also where Git merged JetBrains' changes without a
  conflict:

  ```bash
  git checkout HEAD -- 'examples/*/kotlin' 'examples/*/kotlin.bat'
  ```

  If JetBrains added an example, copy both scripts into it from another one. The `kotlin` and `kotlin.bat` in the root of
  the repository are JetBrains', which build the fork: take their version.
- **For every other conflict**, take JetBrains' version and put the fork's change back in.
- **The fork's own files move to JetBrains' new APIs.** Git reports no conflict when a file that only the fork has uses
  something that JetBrains removed, such as a function or a setting in `module.yaml`. The build does:

  ```bash
  ./kotlin build
  ```

The resolution belongs in the merge commit. Commit the merge when `./kotlin build` passes:

```bash
git add --all
git commit -m "Merge JetBrains' main up to $(git rev-parse --short MERGE_HEAD)"
```

If you split the merge, start this step again with the next part.

### 6. Build without the native executables

```bash
./kotlin do buildUnpackedDistribution
```

The build stops if a new library has no known license. Add [its entry](#the-licenses-of-the-parts) now, before the long
builds. Then compare the libraries with those from before the merge:

```bash
diff <(ls "$MERGE_DIR/before/lib") <(ls build/tasks/_amper-cli_buildUnpacked@amper-distribution/dist/lib)
```

- Remove the license entry of a library that is gone, unless another module of the distribution or a compiler still
  contains it.
- When a library goes, another that it brought along can change its version. Compare the sizes of those with a different
  version.
- If JetBrains removed a library, check that the fork's own dependencies don't bring it back. For example, this lists the
  jars with classes of the IntelliJ platform:

  ```bash
  for jar in build/tasks/_amper-cli_buildUnpacked@amper-distribution/dist/lib/*.jar; do
    if unzip -l "$jar" | grep -q ' com/intellij/'; then echo "$jar"; fi
  done
  ```

  `./kotlin show dependencies -m amper-cli --filter=<group>:<artifact>` says where a library comes from. If the fork
  doesn't need it, take it out of the `module.yaml` that brings it in.

Build again after the last of these changes, then commit them, apart from the merge:

```bash
./kotlin do buildUnpackedDistribution
git add --all
git commit -m "<what the commit changes>"
```

Do this before the next step, so that the metadata is recorded and the native executables are checked without the
libraries you removed.

### 7. Record the metadata of `kotlin-cli`

If you come here without a merge, first set [the two variables](#merging-from-jetbrains), do
[step 4](#4-keep-a-build-from-before-the-merge) on the code from before your change, and run
`./kotlin do buildUnpackedDistribution` on the changed code.

First check that the two compilers are the same as before the merge. These commands print nothing if they are:

```bash
git diff origin/no-gradle -- sources/frontend-api/src/org/jetbrains/amper/frontend/schema/DefaultVersions.kt | grep '^[+-].*val kotlin ='
./kotlin show dependencies -m amper-native-compiler -m amper-konan-compiler | diff "$MERGE_DIR/compilers-before.txt" -
```

If one prints something, stop here. The compilers then need their own metadata recorded, and `kotlin-compiler`
its profile, before you can record `kotlin-cli`, and this file has no instructions for that. Don't go on with the
compilers from before the merge: the CLI doesn't check their version, so it would use the old compiler as the new one.

Record the metadata of `kotlin-cli` before you build the native executables, if the merge changed a library in the CLI,
or if a check of the executables later reports that something is missing from it.

You record with a distribution whose `kotlin-cli` is a script. It runs the CLI on GraalVM's JVM, with the agent that
writes down what the CLI loads by reflection, JNI and resources. The compilers stay native, so nothing of them gets into
the CLI's metadata:

```bash
rm -rf "$MERGE_DIR/dist" "$MERGE_DIR/recorded" "$MERGE_DIR/projects" "$MERGE_DIR/merged"
cp -R build/tasks/_amper-cli_buildUnpacked@amper-distribution/dist "$MERGE_DIR/dist"
cp -R "$MERGE_DIR/before/compilers" "$MERGE_DIR/dist/compilers"
cat > "$MERGE_DIR/dist/bin/kotlin-cli" <<'EOF'
#!/bin/sh
dist=$(dirname "$(dirname "$(realpath "$0")")")
exec "$GRAALVM_HOME/bin/java" \
  "-agentlib:native-image-agent=config-output-dir=$dist/../recorded/{pid}-{datetime}" \
  -Dorg.graalvm.nativeimage.imagecode=runtime \
  @"$dist/kotlin-cli.args" \
  -cp "$dist/lib/*" org.jetbrains.amper.cli.MainKt "$@"
EOF
chmod +x "$MERGE_DIR/dist/bin/kotlin-cli"
```

`imagecode=runtime` makes the CLI behave as it does in an executable. Now use this distribution for everything that the
CLI does. It takes about 15 minutes:

```bash
bun fork/native/build-and-check.ts --launcher "$MERGE_DIR/dist/bin/launcher.sh" apps kotlin-native

record() {
  project=$1
  shift
  copy="$MERGE_DIR/projects/$project"
  if [ ! -d "$copy" ]; then
    mkdir -p "$(dirname "$copy")"
    cp -R "$project" "$copy"
  fi
  (cd "$copy" && "$MERGE_DIR/dist/bin/launcher.sh" "$@") || echo "FAILED: $* in $project"
}
tests=sources/test-integration/test-projects

record examples/compose-android build
record examples/compose-android package
record examples/compose-desktop build
record examples/compose-desktop package
record $tests/compose-desktop-dmg build
record $tests/compose-desktop-dmg package
record $tests/android/variants build
record $tests/android/lint check
record $tests/android/desugaring build -v release
record $tests/ksp-jvm-autoservice build
record $tests/ksp-android-room build
record $tests/java-kotlin-mixed build
record $tests/version-catalog-root build
record $tests/version-catalog-root show dependencies --all-modules
record $tests/version-catalog-root show settings --all-modules
record $tests/version-catalog-root show tasks
record $tests/version-catalog-root show modules
record $tests/js-app build
record $tests/wasm-js-app build
record $tests/jvm-multimodule-tests test
record $tests/jvm-hello-world run
record $tests/jvm-hello-world clean
record $tests/compose-resources-demo build -p jvm
record $tests/spring-boot-kotlin build
SWIFTPM_RESOLUTION_DUMP_PATH="$MERGE_DIR/swiftpm.json" \
  record $tests/swiftpm-dr/direct-swiftpm-dependency task :direct-swiftpm-dependency:dumpSwiftPMDependencyResolution
record $tests/swiftpm-publication task :swiftpm-publication:prepareMavenPublishables
record $tests/maven-convert/multi-module tool convert-project
record $tests/extensibility/custom-checks build
record $tests/extensibility/custom-checks check
record $tests/extensibility/custom-checks show settings --all-modules
record $tests/extensibility/custom-commands show commands
record $tests/extensibility/single-local-plugin run -m app1
record $tests/extensibility/sources build
record $tests/extensibility/task-process task :app:describe@plugin
```

None of these may print `FAILED`. A run that needs the JVM for the CLI, such as one of a project with Maven plugins, records
nothing and leaves an empty folder in `$MERGE_DIR/recorded`.

The errors of a broken file need metadata too, so each of the following runs of the CLI must fail, with a message that
names the file, or the tasks in the case of `task-process`. After the message, the runs with `record` print `FAILED`:

```bash
cp -R $tests/project-file-with-errors "$MERGE_DIR/projects/"
(cd "$MERGE_DIR/projects/project-file-with-errors/project" && "$MERGE_DIR/dist/bin/launcher.sh" show modules)

record_broken() {
  rm -rf "$MERGE_DIR/projects/broken"
  mkdir -p "$MERGE_DIR/projects/broken"
  printf 'product: jvm/app\n' > "$MERGE_DIR/projects/broken/module.yaml"
  printf "$2" > "$MERGE_DIR/projects/broken/$1"
  (cd "$MERGE_DIR/projects/broken" && "$MERGE_DIR/dist/bin/launcher.sh" build)
}

record_broken module.yaml 'product: jvm/app\nsettings:\n  kotlin:\n    optIns: [ * ]\n'
record_broken module.yaml 'product: jvm/app\ndependencies: [ a:b:1\n'
record_broken module.yaml 'product: jvm/app\nsettings:\n\tkotlin: 1\n'
record_broken module.yaml ''
record_broken libs.versions.toml '[versions\na = 1\n'

record $tests/extensibility/task-process check
for project in incomplete-plugins invalid-plugins invalid-references unregistered-plugin-error; do
  record $tests/extensibility/$project build
done
```

Merge the recordings into the metadata of the executable:

```bash
"$GRAALVM_HOME/bin/native-image-configure" generate \
  $(find "$MERGE_DIR/recorded" -name reachability-metadata.json -exec dirname {} \; | sed 's/^/--input-dir=/') \
  --output-dir="$MERGE_DIR/merged"
cp "$MERGE_DIR/merged/reachability-metadata.json" sources/amper-cli/native-image/recorded/
```

Two lists are written by hand: the message bundles in
`sources/amper-cli/native-image/resources/reachability-metadata.json`, and `preservedPackages` in
`build-sources/amper-distribution/src/addNativeCli.kt`. Remove the entries whose library is gone. For a library that is
new or was updated, [find out what the executable lacks](#with-the-native-executables).

### 8. Update the golden files

```bash
./kotlin do updateGoldFiles
```

Golden files that only the fork has never conflict, so only their tests show that the merge changed the output. The
command can succeed although a test failed, so check that it prints "All gold file tests passed." Then read the changes:
each must come from something that JetBrains or the fork changed.

### 9. Check, then commit

```bash
bun fork/native/build-and-check.ts
bun fork/check.ts
```

If the first command reports something missing from the metadata of `kotlin-cli`, go back to
[recording it](#7-record-the-metadata-of-kotlin-cli). Run the [slow test classes](#slow-test-classes) of the modules that
the merge changed too.

Then run the integration tests that neither the pull request nor the [nightly](#what-github-runs) runs, on a Mac with Apple
Silicon. `KOTLIN_TOOLCHAIN_TEST_EXECUTABLES` must not be `false`: those that need the native executables are then skipped,
and the run still passes. They are two whole modules and the tests that need the native executables:

```bash
./kotlin test -m amper-backend-test
./kotlin test -m amper-mobile-test
./kotlin test --include-module=amper-cli-test --include-module=amper-wrapper-test --include-tag=executables
```

and the tests of `amper-cli-test` that need macOS. This lists the files that contain them. Run
[each class](#integration-tests) in the same terminal:

```bash
grep -rl '@MacOnly' sources/test-integration/amper-cli-test/test
```

If you fix something, run the checks again that the fix can affect. When everything passes, commit the metadata, the
golden files and the fixes:

```bash
git add --all
git commit -m "<what the commit changes>"
```

### 10. Land it as a merge commit

Merge what `no-gradle` got in the meantime:

```bash
git fetch origin no-gradle:refs/remotes/origin/no-gradle
git merge --no-ff -m "Merge the branch no-gradle" origin/no-gradle
```

If this prints "Already up to date." or brings only changes to Markdown files, go on to the pull request. Otherwise the
code that lands is not the code you checked:

1. [Record the metadata](#7-record-the-metadata-of-kotlin-cli) again if `no-gradle` brought a change that needs it.
2. Run `bun fork/native/build-and-check.ts` and `bun fork/check.ts` again.
3. Of the slow test classes and integration tests of [step 9](#9-check-then-commit), run those again that the changes from
   `no-gradle` can affect.
4. Commit what these steps changed.

Then open the pull request:

```bash
git push -u origin merge-jetbrains
gh pr create --repo dev-marzahn/kotlin-toolchain --base no-gradle --label oversize
```

JetBrains' changes alone exceed the size limit, which the `oversize` label lifts. Put these in the description: the last
commit you merged, what you left out, the result of [comparing features](#3-compare-features), and the times and memory
before and after.

If `no-gradle` moves on again before you land it, start this step again, without `gh pr create`. When the checks of the
pull request pass, land it:

```bash
gh pr merge merge-jetbrains --repo dev-marzahn/kotlin-toolchain --merge
```

Never squash or rebase this pull request. A squash loses the link to JetBrains' commits: Git would merge them all again
the next time, with the same conflicts.

### When you are done

- `build-and-check.ts` ends with `passed` for the build and every check. `apps` and `kotlin-native` passing means that
  an Android, a desktop and a Kotlin/Native app build without the JVM and leave no process running. `plugin` passing
  means that the same Android and desktop apps build with a plugin without the JVM for the CLI, and that the plugin's
  check runs and leaves no process running.
- `incremental` prints `0 differ` after each edit: the incremental build left the same files as a clean one.
- The times and peak memory of `clean` and `edit` are close to those from before the merge, measured under a similar load.
  Find the cause of a build that is more than 5% slower.
- `bun fork/check.ts` ends with `Check passed`, and all checks of the pull request pass on GitHub.
- The integration tests of [step 9](#9-check-then-commit) pass.
- After landing, this prints the JetBrains commit you merged last:

  ```bash
  git fetch origin no-gradle:refs/remotes/origin/no-gradle
  git merge-base origin/no-gradle origin/main
  ```

You can then delete `MERGE_DIR`. The next [nightly](#what-github-runs) runs the tests of `amper-cli-test` and
`amper-wrapper-test` that can run on Linux: look at its result too.

## Contributing to JetBrains' project

The rest of this file is JetBrains' text and is about their project, formerly called Amper, not about this fork.

The best way to contribute to Amper right now is to try it and share your feedback. Your input will help immensely in defining the future direction of the project.

As we perform various experiments around the build tool experience, the release branch becomes outdated quickly. Thus, while appreciated, external contributions to the code base will probably bring little value. Until the project development stabilizes, we encourage you to provide feedback instead.
