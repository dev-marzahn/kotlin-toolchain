---
description: The Kotlin CLI is a command-line tool to build, run, test, and package your project without an IDE.
---
# :octicons-terminal-16: Kotlin CLI

The Kotlin CLI is a command-line tool to build, run, test, package, and publish your projects without an IDE.
It is useful both locally and in CI/CD pipelines.

## Installation


--8<-- "includes/cli-install.md"

!!! note

    The first time you run the Kotlin CLI, it will take some time to download the Kotlin Toolchain distribution.
    Subsequent runs will be faster, as the downloaded files will be cached locally.

### Alternative: use SDKMAN

If you already have SDKMAN installed, you can use it to install the CLI:

```shell
sdk selfupdate
sdk update
sdk install kotlintoolchain
```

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
