---
description: Checks are tasks that validate your application or the code base and report any issues found.
---
# Checks

Checks are tasks that validate your application or the code base and report any issues found.

## Running checks

To run checks, use the `check` command. Without arguments, it runs the checks registered in the plugins and these
built-in ones:

- `tests` runs the tests, like the `test` command.
- `lint` runs [Android Lint](../../product-types/android-app.md#checking-with-android-lint), if the project has an Android
  module. To leave it out, use `--skip lint`.

To run only a subset of checks, pass them as arguments to the `check` command:

```shell
$ ./kotlin check detekt apiCheck
```

!!! note
    To get the name of the checks available in the project run `./kotlin show checks`.

If you want to run all the checks except some, you can use the `--skip` option:

```shell
$ ./kotlin check --skip tests  # Will run all the checks except the built-in 'tests' checker
```

`tests` and `lint` check the `debug` variant. To [choose another one](../../../cli/index.md#choosing-a-variant), use `-v`,
as in `./kotlin check -v release`. The checks of plugins ignore this option.

It is also possible to run checks only for some modules by passing the module name in the `--module` option (can be repeated):

```shell
$ ./kotlin check --module api --module core  # Will only run checks in the 'api' and 'core' modules
# or
$ ./kotlin check -m api -m core
```

## Create checks

To create a check, you need to [write a task](tasks.md) and register it as a check. 

To register a task as a check, add it to the `checks` section of the `plugin.yaml`:

```yaml title="plugin.yaml"
tasks:
  codeStyle:
    action: !kotlinJavaLint
      sources: ${module.kotlinJavaSources}

checks:
  - codeStyle  # Can be called via `./kotlin check codeStyle`

  # You can customize the name of the check using the full form
  - name: myLint  # Can be called via `./kotlin check myLint`
    performedBy: codeStyle
```

!!! note
    To fail a check, the underlying task should throw an exception during the task execution.

In a project with an Android module, `check lint` and `check --skip lint` fail if a plugin names its check `lint` too.
