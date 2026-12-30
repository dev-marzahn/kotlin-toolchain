---
description: The Kotlin CLI is a command-line tool to build, run, test, and package your project without an IDE.
---
# :octicons-terminal-16: Kotlin CLI

The Kotlin CLI is a command-line tool to build, run, test, package, and publish your projects without an IDE.
It is useful both locally and in CI/CD pipelines.

## Installation

This page describes a fork of JetBrains' Kotlin Toolchain. JetBrains doesn't make or endorse it. JetBrains' installer,
SDKMAN and the IDE install JetBrains' version instead.

A project contains two scripts, `kotlin` for macOS and Linux and `kotlin.bat` for Windows. Each names one version of the
fork, which it downloads on its first run. Commit both. The commands below take them from the newest release on
[the fork's releases page](https://github.com/dev-marzahn/kotlin-toolchain/releases). If the page lists only a canary or a
nightly, there is no release yet: replace `latest/download` in the commands with `download/nightly` or `download/canary`,
and read [which version to use](#which-version-to-use) first.

### In a new project

On macOS and Linux, run this in an empty folder:

```shell
curl -fLO https://github.com/dev-marzahn/kotlin-toolchain/releases/latest/download/kotlin
curl -fLO https://github.com/dev-marzahn/kotlin-toolchain/releases/latest/download/kotlin.bat
chmod +x kotlin
./kotlin init
```

On Windows:

```powershell
curl.exe -fLO https://github.com/dev-marzahn/kotlin-toolchain/releases/latest/download/kotlin
curl.exe -fLO https://github.com/dev-marzahn/kotlin-toolchain/releases/latest/download/kotlin.bat
.\kotlin.bat init
git add kotlin kotlin.bat
git update-index --chmod=+x kotlin
```

The last two commands need Git. Without the last one, Git on Windows commits `kotlin` as a file that macOS and Linux refuse
to run.

`init` asks what kind of project to create.

### In a project that uses JetBrains' version

Replace both scripts. `./kotlin update` of JetBrains' script doesn't install the fork. On macOS and Linux, run this in the
folder that contains them:

```shell
curl -fLO https://github.com/dev-marzahn/kotlin-toolchain/releases/latest/download/kotlin
curl -fLO https://github.com/dev-marzahn/kotlin-toolchain/releases/latest/download/kotlin.bat
chmod +x kotlin
./kotlin build
```

On Windows, use the first two commands for a new project, then `.\kotlin.bat build`.

### For all projects

With the script in a folder on your `PATH`, you can run `kotlin` from anywhere, as this documentation does. On macOS and
Linux:

```shell
mkdir -p ~/.local/bin
curl -fL -o ~/.local/bin/kotlin https://github.com/dev-marzahn/kotlin-toolchain/releases/latest/download/kotlin
chmod +x ~/.local/bin/kotlin
```

If your shell doesn't find `kotlin`, add `~/.local/bin` to your `PATH`. On Windows, download `kotlin.bat` to a folder on
your `PATH`. In a project that has its own scripts, `kotlin` uses
[the version that they name](provisioning.md#project-local-version-detection).

### Which version to use

| Version | What it is | How long you can download it |
| --- | --- | --- |
| Release, such as `100.0.0` | a nightly that was chosen and built again as a release | it stays |
| Nightly | the state of the fork that passed all nightly tests | until the next nightly |
| Canary | the state of the fork after its latest merge, without the nightly tests | until the next canary |

Use a release in a project. Use a nightly or a canary only to try something: the next one replaces it, and a project that
names the old one then stops building on every machine that hasn't downloaded it, such as a new computer or CI.

The scripts of a release name that release, also if you got them from `latest`. For a particular release, replace
`latest/download` with its tag, such as `download/v100.0.0`. To change the version later, see
[Updating](#updating-the-kotlin-toolchain-to-a-newer-version).

### Systems

Releases, nightlies and canaries run on the same systems:

| System | How the CLI runs |
| --- | --- |
| Linux x64 with glibc 2.34 or newer, such as Red Hat Enterprise Linux 9 or Ubuntu 22.04 | as a native executable, with native compilers |
| Linux x64 with an older glibc | on the JVM |
| macOS | on the JVM; the fork has no executables for the Mac |
| Windows, and Linux on ARM64 | on the JVM |

The script downloads the Java that it needs. That Java needs glibc, so the CLI doesn't start on a Linux without it, such as
Alpine.

### Checking a download

The scripts contain the checksum of the archive that they download, and don't run an archive with another one. To check the
scripts themselves, use the file `SHA256SUMS` of the same version, in the folder with the scripts. On Linux:

```shell
curl -fLO https://github.com/dev-marzahn/kotlin-toolchain/releases/latest/download/SHA256SUMS
sha256sum --check --ignore-missing SHA256SUMS
```

On macOS:

```shell
curl -fLO https://github.com/dev-marzahn/kotlin-toolchain/releases/latest/download/SHA256SUMS
shasum -a 256 --check --ignore-missing SHA256SUMS
```

On Windows, compare the two lists that this prints. Upper and lower case don't matter:

```powershell
curl.exe -fLO https://github.com/dev-marzahn/kotlin-toolchain/releases/latest/download/SHA256SUMS
Get-Content SHA256SUMS
Get-FileHash kotlin, kotlin.bat | Format-List
```

GitHub also attests the files of a release, but not those of a nightly or a canary. With the
[GitHub CLI](https://cli.github.com), after `gh auth login`, this shows whether the fork's workflow published a file:

```shell
gh attestation verify kotlin --repo dev-marzahn/kotlin-toolchain --signer-repo dev-marzahn/conventions
```

### Licenses

The fork's code and JetBrains' code in it are under the Apache License 2.0. Each archive also contains software of others,
under their licenses:

- `NOTICE.txt` and the folder `licenses` in the archive name them and contain their texts.
- `CHANGES.txt` says what the fork changed.
- The native executables for Linux contain parts of Oracle GraalVM, under the GraalVM Free Terms and Conditions. You may
  pass them on only free of charge and under the same terms.

**iOS apps need a library that isn't open source.** To build one, the CLI downloads JetBrains' Xcode library from JetBrains'
server. Its license allows its use only as an integrated component of JetBrains products, under the
[JetBrains User Agreement](https://www.jetbrains.com/legal/docs/toolbox/user/). The fork is no JetBrains product. The
library isn't in the archives, and projects without an iOS app don't download it.

### If something breaks

[Open a pull request](https://github.com/dev-marzahn/kotlin-toolchain/blob/no-gradle/CONTRIBUTING.md) that fixes it. Report
it to JetBrains only if it also happens with their release.

## Exploring Kotlin CLI commands

The root `kotlin` command and all subcommands support the `-h` (or `--help`) option to explore what is possible:

```shell
kotlin --help       # shows the available commands and general options
kotlin build --help # shows the options for the 'build' command specifically
```

Here are the most commonly used commands:

- `kotlin new` to create a new Kotlin project
- `kotlin build` to compile and link all code in the project
- `kotlin run` to run your application
- `kotlin test` to run tests in the project
- `kotlin check` to run the tests and all other [checks](../user-guide/plugins/topics/checks.md)
- `kotlin show (modules|settings|dependencies|checks|commands)` to introspect the project's configuration
- `kotlin clean` to remove the project's build output and caches
- `kotlin publish` to publish modules to a repository

!!! example "Try it out!"

    Create a new project using the `kotlin new` command and select the *JVM console application* template.

    Then build and run the application using `kotlin run`.

## Choosing a variant

The `build`, `run`, `test`, `check` and `package` commands take a variant's name with `-v` (or `--variant`): `debug`,
`release`, or one that you [added to an Android application](../user-guide/product-types/android-app.md#variants).
Without `-v`, `package` uses `release` and the others use `debug`. For `build` and `package`, you can repeat the option:

```shell
kotlin build -v debug -v smoke
```

Only the Android application that adds a variant has it, and the modules of
[device tests](../user-guide/product-types/android-test.md) for that application. All other modules have at most `debug`
and `release`:

- If no selected module has the added variant, the command fails and lists the variants you can choose from.
- If only some selected modules have it, the command warns about those that have only other variants. It skips their tasks
  for these variants, unless a selected task needs them. For example, `package -v smoke` skips the executable JAR of a JVM
  application, but `-v smoke` compiles the Android libraries that the application depends on for `debug` or `release`,
  whichever `smoke` goes back to.
- Tasks that don't depend on a variant, such as compiling and testing for the JVM, run in every selected module.
  If the command runs only such tasks, it ignores `-v debug` or `-v release` with a warning.

`kotlin show dependencies` takes the name of one variant with `-v` and shows the dependencies of that variant of an
Android application or of a module of device tests. Without `-v`, it shows those of `debug` if an application has
`variants` in its module file. Like the other commands, it fails if the name isn't `debug`, `release` or a variant of a
selected module. Otherwise, it ignores `-v` with a warning for the selected modules that are neither Android applications
nor device tests, or don't have the variant.


## Tab-completion

If you’re using `bash`, `zsh`, or `fish`, you can generate a completion script to source as part of your shell’s
configuration, to get tab completion for Kotlin CLI commands.

First, generate the completion script using the `generate-completion` command, specifying the shell you use:

=== "bash"

    ```shell
    kotlin generate-completion bash > ~/kotlin-completion.sh
    ```

=== "zsh"

    ```shell
    kotlin generate-completion zsh > ~/kotlin-completion.sh
    ```

=== "fish"

    ```shell
    kotlin generate-completion fish > ~/kotlin-completion.sh
    ```

Then load the script in your shell (this can be added to `.bashrc`, `.zshrc`, or similar configuration files to load it
automatically):

```shell
source ~/kotlin-completion.sh
```

You should now have tab completion available for Kotlin CLI subcommands, options, and option values.

## Updating the Kotlin Toolchain to a newer version

Run `kotlin update` in a project to replace its `kotlin` and `kotlin.bat` scripts with those of the newest stable release.
Outside a project, or with `--self`, the command updates the script that runs it instead, usually your globally installed
`kotlin`.

The command looks for versions among [this fork's releases](https://github.com/dev-marzahn/kotlin-toolchain/releases). It
never installs a version that JetBrains published. If the release you ask for doesn't exist, the command says so and changes
nothing.

To choose another version, use one of these options:

- `--target-version 100.0.0` installs that release, which can also be an older one.
- `--dev` installs the current nightly. The next nightly replaces it, and the old one can then no longer be downloaded: the
  project still builds on machines that already have it, but not on others.

Without either option, a project on a nightly goes to the newest stable release, even if that is older than the nightly.

The command runs the new version once before it replaces the scripts. If the download or that run fails, the scripts stay
as they are.

See `kotlin update -h` for all options. To download from another address than GitHub, see
[Customizing the Kotlin Toolchain distribution URL](provisioning.md#customizing-the-kotlin-toolchain-distribution-url).

!!! tip "Don't forget to regenerate your tab-completion script, if you have one."
