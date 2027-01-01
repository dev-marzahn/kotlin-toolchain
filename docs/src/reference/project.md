---
description: An exhaustive reference of the project file format.
---
# Project file reference

## `catalogs`

The `catalogs` section imports version catalogs that are published to a Maven repository.
Read more about [imported catalogs](../user-guide/dependencies.md#imported-catalogs).

Each key is the name of a catalog. Module files and templates use its libraries as `$<name>.<key>` and its versions as
`$<name>.versions.<key>`. A name:

- starts with a letter, and contains only letters, digits, `-` and `_`
- can't be `libs`, which is the [project catalog](../user-guide/dependencies.md#project-catalog)
- can't be `compose`, `kotlin`, `ktor` or `spring`, which are the
  [toolchain catalogs](../user-guide/dependencies.md#toolchain-catalogs), even if the project doesn't use them

Each catalog has the following attributes:

| Attribute                      | Required | Description                                                                                                                                                              |
|--------------------------------|----------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `from: string`                 | yes      | The Maven coordinates of the catalog, as `groupId:artifactId:version`. The version has to be exact: ranges, `1.+`, `latest.release` and `-SNAPSHOT` versions are errors. |
| `repository: string \| object` | yes      | The Maven repository that contains the catalog: its URL, or an object with `url` and `credentials`, as in the [`repositories` of a module](module.md#repositories).      |

The other attributes of a module's repository, `id`, `publish` and `resolve`, have no effect here.

Examples:

```yaml title="Short form"
catalogs:
  company:
    from: com.example:company-catalog:1.2.0
    repository: https://repo.example.com/maven
```

```yaml title="Specifying credentials"
catalogs:
  company:
    from: com.example:company-catalog:1.2.0
    repository:
      url: https://repo.example.com/maven
      credentials:
        file: local.properties
        usernameKey: my.username
        passwordKey: my.password
```

## `modules`

The `modules` section defines which modules are part of this Kotlin project.

Each list element must be the path to a module directory[^1], relative to the project root. 
If a `module.yaml` is present in the project root, that root module is always included implicitly and doesn’t need to 
be listed.

[^1]: That is, a directory that directly contains a `module.yaml`

Example:

```yaml
# include the `app` and `lib1` modules explicitly:
modules:
  - app
  - libs/lib1
```

!!! info "Sorting alphabetically is recommended"

    This reduces the chance of Git conflicts and makes it easier to visually locate a module in the list.

You can also use [glob patterns](https://en.wikipedia.org/wiki/Glob_(programming)) to include multiple module
directories at once. Only directories that contain a `module.yaml` file are taken into account:

```yaml
# include all direct subfolders in the `plugins` dir that contain `module.yaml` files:
modules:
  - plugins/*
```

Globs may contain the following special characters:

- `*` matches zero or more characters of a path name component without crossing directory boundaries
- `?` matches exactly one character of a path name component
- `[abc]` matches exactly one character of the given set (here `a`, `b`, or `c`). A dash (`-`) can be used to match a range, such as `[a-z]`. A leading `!` negates the set: `[!abc]` matches exactly one character that is *not* in the given set.
- `{a,b}` matches one of the comma-separated subpatterns given in the braces (here `a` or `b`)

!!! failure "Using `**` to recursively match directories at multiple depth levels is not supported."

!!! info "No `//` in `modules:`"
    Values in the `modules` list are path globs relative to the project root.
    Prefixing them with `//` is neither supported nor necessary.

## `plugins`

The `plugins` section lists plugin dependencies that should be made available to project modules.
Listing a plugin here does not enable it by itself; it only makes it available so that modules can opt in (by enabling 
the plugin).

A plugin module referenced here must also be included in the project's [`modules`](#modules) list, otherwise an error 
is reported.

Example:
```yaml
plugins:
  - //my-plugin
  - //plugins/my-another-plugin
```

!!! info
    Only plugin modules of the project go here. [`publishedPlugins`](#publishedplugins) lists those from a Maven repository.
    Entries use the same notation as [module dependencies](../user-guide/dependencies.md#module-dependencies).

To enable and configure a plugin for a specific module, use the `plugins` block in that module:

```yaml title="app/module.yaml"
plugins:
  my-plugin:
    enabled: true
    # plugin-specific settings here
```

Learn more about the [plugin structure](../user-guide/plugins/topics/structure.md).

## `publishedPlugins`

The `publishedPlugins` section lists plugins from Maven repositories, which modules enable like those in
[`plugins`](#plugins). Read more about [published plugins](../user-guide/plugins/topics/publishing.md).

Each element has the attributes `from`, the coordinates of the plugin, and `repository`, the Maven repository that
contains it. Both take the same values as those of a [catalog](#catalogs).

```yaml
publishedPlugins:
  - from: com.example:code-check:1.2.0
    repository: https://repo.example.com/maven
```
