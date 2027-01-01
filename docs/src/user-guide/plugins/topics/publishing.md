---
description: Publish a Kotlin Toolchain plugin to a Maven repository, and use it in other projects.
---
# Publishing and using plugins

A plugin that is published to a Maven repository can be used in any project, without its sources.

!!! warning "A published plugin works only with the toolchain version it was built with"
    A project with another version of the Kotlin Toolchain fails with an error that names both versions. After an update
    of the toolchain, publish a new version of the plugin with it.

## Publishing a plugin

Configure publishing in the plugin's `module.yaml` [as for a library](../../publishing/libraries.md):

```yaml title="code-check/module.yaml"
product: jvm/amper-plugin

repositories:
  - id: team
    url: https://repo.example.com/maven
    publish: true

settings:
  publishing:
    enabled: true
    group: com.example
    version: 1.2.0
```

Then run `./kotlin publish team`. If the plugin depends on other modules of the project, publish those too.

The `plugin.yaml` is published with its [catalog](../../dependencies.md#library-catalogs) references replaced by the
libraries and versions they stand for. It can't contain a path or a module of the plugin's own project, such as
`../rules`. References such as `${module.rootDir}` are fine: they stand for the project that uses the plugin.

### Adding a module template

A file `module-template.yaml` next to the `plugin.yaml` is published with the plugin. It applies to every module that
enables the published plugin:

```yaml title="code-check/module-template.yaml"
dependencies:
  - org.slf4j:slf4j-api:2.0.17

settings:
  kotlin:
    allWarningsAsErrors: true
```

It can contain what any [template](../../templates.md) can, except `apply`, `plugins` and paths. What the module or its
own templates set wins over it. Lists, such as `dependencies`, add up.

The `dependencies` of the template become dependencies of the module, so they are looked up in the repositories of the
module, not in that of the plugin. If they come from another repository than the
[default ones](../../dependencies.md#default-repositories), list it under `repositories` in `module-template.yaml`. A
repository that needs [credentials](../../dependencies.md#authentication) has to be listed in each module instead, because
the template can't contain the path of the credentials file.

References to the project's catalogs are replaced as in `plugin.yaml`. Those to the
[toolchain catalogs](../../dependencies.md#toolchain-catalogs), such as `$kotlin.reflect`, stay and use the versions of
the module that enables the plugin.

The template has no effect in the plugin's own project, where the plugin is a local one.

## Using a published plugin

Name the plugin in [`publishedPlugins`](../../../reference/project.md#publishedplugins), then enable it like a local
plugin, by its ID:

```yaml title="project.yaml"
modules:
  - app

publishedPlugins:
  - from: com.example:code-check:1.2.0
    repository: https://repo.example.com/maven
```

```yaml title="app/module.yaml"
product: jvm/app

plugins:
  code-check: enabled
```

The libraries that the plugin needs, and those that its `plugin.yaml` names, come from the plugin's repository or from the
repositories of the project's modules. The plugin and its libraries are downloaded once to the
[shared cache](../../../cli/provisioning.md#shared-cache-location).

To try a plugin before you publish it for others, publish it to the
[local Maven repository](../../publishing/libraries.md#publishing-to-the-local-maven-repository) and use
`repository: mavenLocal`. Give it a version that you haven't downloaded from another repository. The plugin is then read
from the local Maven repository, without a download. Otherwise, the downloaded file in the shared cache can be used
instead.

If the project has a trusted key for the group of the plugin, the build fails with `has no signature`, because
`./kotlin publish mavenLocal` doesn't sign. See [what to do](../../dependencies.md#messages) to test the plugin anyway.

### Checking the signatures of a plugin

If the project has a [trusted key](../../dependencies.md#checking-signatures) for the group of the plugin or of one of its
libraries, their signatures are checked with it. A plugin or library that is refused stops the build before any task runs,
with an error at the plugin's line in `project.yaml`.

## Messages

When you publish a plugin:

| Message                                                         | Meaning                                                                                     |
|-----------------------------------------------------------------|---------------------------------------------------------------------------------------------|
| `A published plugin can't use a path or module of its own project` | Remove the path from `plugin.yaml` or the template. Publish a module and use its coordinates. |
| `The module template of a published plugin can't have ...`      | Remove `apply` or `plugins` from `module-template.yaml`.                                    |

When you use one:

| Message                                               | Meaning                                                                                                      |
|-------------------------------------------------------|--------------------------------------------------------------------------------------------------------------|
| `... does not name a published plugin`                | `from` isn't of the form `group:artifact:version`.                                                           |
| `The version of ... is not exact`                     | Ranges, `1.+`, `latest.release` and `-SNAPSHOT` versions can't be used.                                      |
| `The repository ... does not have the plugin`         | The version or the repository is wrong.                                                                      |
| `Cannot download the plugin`                          | The repository didn't answer or refused the credentials.                                                     |
| `The repository ... has no matching checksum`         | The download is damaged, or the repository has no checksum for it.                                           |
| `The project refuses the plugin ... from the repository ...` | The plugin didn't pass the [check](#checking-the-signatures-of-a-plugin) with the project's trusted keys. The rest of the message says why, see [what to do](../../dependencies.md#messages). |
| `The file for ... is not a plugin`                    | The coordinates are those of a library.                                                                      |
| `The plugin ... was built with version ...`           | Use a version of the plugin that was built with the toolchain version of the project.                        |
| `Unable to resolve dependencies for the plugin ...`   | The errors above it name the library. If it isn't in the repositories, publish it, or add its repository to a module of the project. If its signature is refused, see [what to do](../../dependencies.md#messages). |
| `The plugin ... has the ID ..., which ... already has` | Two plugins of the project have the same [ID](structure.md). Remove one.                                    |
| `Plugin ... is not enabled, but has some explicit configuration` | A module has settings for the plugin, but not `enabled: true`.                                    |
| `Only a new version of ... can change this setting`   | The plugin asks for something that the module doesn't have, such as a JVM JAR. Disable the plugin there.     |
