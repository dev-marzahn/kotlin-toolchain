---
description: |
  Learn everything about dependencies in the Kotlin Toolchain: Maven coordinates, scopes, library catalogs, repository configuration,
  and more.
---
# Dependencies

Dependencies are pieces of code (e.g., libraries or other modules) that your module depends on.

## Declaring dependencies

Dependencies are declared in the `dependencies` list of the `module.yaml` file:

```yaml
dependencies:
  - //my-other-module #(1)!
  - org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.1 #(2)!
  - $libs.apache.commons.lang3 #(3)!
  - $compose.ui #(4)!
```

1. Dependency on another module of the project (see [Module dependencies](#module-dependencies)).
2. Dependency on an external Maven library, with the provided coordinates (see [External Maven dependencies](#external-maven-dependencies)).
3. Dependency on a library from the project's [Library Catalog](#library-catalogs).
4. Dependency on a library from a built-in [Library Catalog](#library-catalogs)
   (in this case, the `$compose` catalog brought by the Compose "toolchain").

### Module dependencies

To depend on another module of your project, use the [path](basics.md#path-notation) to that module.
Such a path usually starts with `//` and is relative to the project root directory (where `project.yaml` is located).

For example, here the `app` module declares a dependency on the `nested-lib` and `ui/utils` modules:

<div class="grid" markdown>
<div>
```yaml hl_lines="4 5" title="app/module.yaml"
product: jvm/app

dependencies:
- //app/nested-lib
- //ui/utils
```

```yaml title="project.yaml"
modules:
  - app
  - app/nested-lib
  - ui/utils
```
</div>
<div>
``` title="Project structure"
root/
├─ app/
│  ├─ nested-lib/
│  │  ├─ src/
│  │  ╰─ module.yaml
│  ├─ src/
│  ╰─ module.yaml
├─ ui/
│  ╰─ utils/
│     ├─ src/
│     ╰─ module.yaml
╰─ project.yaml
‎ 
```
</div>
</div>

!!! note

    Dependencies between modules are only allowed within the project scope.
    That is, they must be listed in the `project.yaml` file and cannot be outside the project root directory.

??? info "Using relative paths for dependencies (not recommended)"
    If there is a need to use a relative path to depend on a module,
    explicit path notation is required, i.e., the path has to start with the dot (`.`).
    For example: `./my-nested-module` instead of `my-nested-module`.
    The latter would be recognized as an external dependency.
    Sibling or parent paths, e.g., `../my-sibling-module` are also supported.

    However it's preferrable to always use `//` paths for module dependencies.
    _Using relative paths there may be deprecated and removed in the future._

### External Maven dependencies

Maven dependencies can be added via their coordinates[^1] in the usual `group:artifact:version` notation:

```yaml
dependencies:
  - org.jetbrains.kotlin:kotlin-serialization:1.8.0
  - io.ktor:ktor-client-core:2.2.0
```

Maven dependencies are fetched from a Maven repository[^2] before being cached locally.
Default repositories are provided out of the box, so you don't have to configure anything.
If you need to customize the repositories, see [Managing Maven repositories](#managing-maven-repositories).

[^1]: If you're not familiar with Maven coordinates, check out Maven's 
[POM reference :fontawesome-solid-external-link:](https://maven.apache.org/pom.html#Maven_Coordinates).

[^2]: If you're not familiar with Maven repositories, check out Maven's
[Introduction to repositories :fontawesome-solid-external-link:](https://maven.apache.org/guides/introduction/introduction-to-repositories.html).

#### Classifiers and packaging types

Maven coordinates can be extended with a classifier and a packaging type, using the notation
`group:artifact:version:classifier@packagingType`. Both additions are optional.

A classifier picks one of several artifacts published under the same coordinates, for example, a platform-specific
build. A packaging type picks the kind of artifact to fetch, for example, an executable, an Android library, or an
archive, instead of the default library archive (jar).

The packaging type only plays a role for libraries published in the Maven format alone, and the kind of artifact to
fetch is determined as follows:

* the type you declare in the coordinates wins;
* otherwise, the type the library declares for itself in the pom.xml is used;
* if neither declares one, a regular library archive is expected.

Declaring the type `pom` means that only the library's descriptor is used and no artifact is fetched, which is handy
for libraries that merely aggregate other dependencies. Conversely, a library that declares that type for itself 
in the pom.xml still contributes its regular jar artifact when it publishes one 
(and it is not an error when it doesn't).

Declaring a packaging type doesn't turn the dependency into an artifact-only dependency: 
transitive dependencies keep being resolved as usual.

Libraries published with Gradle metadata describe their artifacts themselves, so declaring a packaging type has no
effect on them.

### Catalog dependencies

See [Library Catalogs](#library-catalogs) below.

### Transitivity and scope

#### Scope

The **_scope_** of a dependency defines whether it is available during compilation (_compile classpath_) and/or 
available at runtime (_runtime classpath_):

| Scope           |     Compilation      |      Runtime       |
|-----------------|:--------------------:|:------------------:|
| `all` (default) |  :white_check_mark:  | :white_check_mark: |
| `compile-only`  |  :white_check_mark:  |        :x:         |
| `runtime-only`  |         :x:          | :white_check_mark: |

By default, the scope is `all`. You can restrict a dependency's scope as follows:

=== "Short form"

    ```yaml
    dependencies:
      - io.ktor:ktor-client-core:2.2.0: compile-only  
      - //ui/utils: runtime-only
    ```

=== "Long form"

    ```yaml
    dependencies:
      - io.ktor:ktor-client-core:2.2.0:
          scope: compile-only 
      - //ui/utils:
          scope: runtime-only 
    ```

!!! note

    The long form is necessary when you also need to mark the dependency as `exported`:

    ```yaml
    dependencies:
      - io.ktor:ktor-client-core:2.2.0:
          exported: true
          scope: compile-only
    ```

#### Transitivity

By default, the dependencies of your module are not added to the compilation of dependent modules.
In the following setup, `app` cannot directly use Ktor classes in its code:

<div class="grid" markdown>
```yaml title="lib/module.yaml"
dependencies:
  - io.ktor:ktor-client-core:2.2.0
```

```yaml title="app/module.yaml"
dependencies:
  - //lib #(1)! 
```

1. The `//lib` dependency is added to the compilation and runtime of the `app` module (scope `all` by default). It
   brings the transitive dependency on `ktor-client-core` at runtime, but doesn't expose it at compile time.
</div>

To make a dependency accessible to all dependent modules during their compilation, you need to explicitly mark it as 
`exported` (this is equivalent to declaring a dependency using the `api()` configuration in Gradle).

=== "Short form"

    ```yaml
    dependencies:
      - io.ktor:ktor-client-core:2.2.0: exported
      - //ui/utils: exported
    ```

=== "Long form"

    ```yaml
    dependencies:
      - io.ktor:ktor-client-core:2.2.0:
          exported: true 
      - //ui/utils:
          exported: true 
    ```

!!! note

    The long form is necessary when you also need to customize the scope

    ```yaml
    dependencies:
      - io.ktor:ktor-client-core:2.2.0:
          exported: true
          scope: compile-only
    ```

??? info "`exported` is like a scope for transitive consumers"

    We can see `exported` as a way to modify the scope of a transitive dependency in the context of the consuming 
    module. For example, say some module named `app` depends on `lib`, which depends on `ktor`. The `ktor` dependency 
    is transitively part of the dependencies of `app`.

     * If `lib` doesn't export `ktor`, the `ktor` dependency effectively has a `scope: runtime-only` in `app`
     * If `lib` marks `ktor` as `exported`, the `ktor` dependency effectively has a `scope: all` in `app`

##### When to use `exported`

Ideally, you should use `exported` dependencies as little as possible.
The rule of thumb is that, if your module uses some types from the dependency in its public API, you should mark it as
`exported`. If not, you should probably avoid it.

For example, if you depend on `ktor-client-core` in your module, and you have the following class:

```kotlin
class MyApi(private val client: HttpClient) {
    // ...
}
```

The `HttpClient` type is used in your public constructor, so your consumers will need to see it at compile time.
You should therefore mark `ktor-client-core` as `exported`.

## Library Catalogs

A library catalog associates keys to library coordinates (including the version), and allows adding the same libraries
as dependencies to multiple modules without having to repeat the coordinates or the versions of the libraries.

The Kotlin Toolchain currently supports the following library catalogs:

- the project catalog, which you write in the project itself
- any number of imported catalogs, which are published to a Maven repository
- several toolchain catalogs (a.k.a built-in catalogs, such as Kotlin or Compose Multiplatform)

### Project catalog

The **project catalog** is the catalog that belongs to the project.

It is defined in a file named `libs.versions.toml`, and is written in the TOML format[^3] of
[Gradle version catalogs](https://docs.gradle.org/current/userguide/version_catalogs.html#sec:version-catalog-declaration).
It can be located at the root of the project or at `gradle/libs.versions.toml` (the default from Gradle, to ease 
migration).

[^3]: See [Unsupported parts of a catalog](#unsupported-parts-of-a-catalog) for what differs from Gradle.

!!! info "Use only one of the two locations"

    You can choose between `libs.versions.toml` and `gradle/libs.versions.toml`, but you cannot use both at the same 
    time.

To use dependencies from the project catalog, use the syntax `$libs.<key>` instead of the coordinates, where `$libs` is
the catalog name of the project catalog, and `<key>` is defined according to the
[Gradle name mapping rules](https://docs.gradle.org/current/userguide/version_catalogs.html#sec:mapping-aliases-to-accessors).

Example:

```toml title="libs.versions.toml"
[versions]
ktor = "3.3.2"

[libraries]
ktor-client-auth = { module = "io.ktor:ktor-client-auth", version.ref = "ktor" }
ktor-client-cio = { module = "io.ktor:ktor-client-cio", version.ref = "ktor" }
ktor-client-contentNegotiation = { module = "io.ktor:ktor-client-content-negotiation", version.ref = "ktor" }
```

```yaml title="app/module.yaml"
dependencies:
  - $libs.ktor.client.auth
  - $libs.ktor.client.cio
  - $libs.ktor.client.contentNegotiation
```

### Imported catalogs

An **imported catalog** is a version catalog that is published to a Maven repository, for example with Gradle's
[`version-catalog` plugin](https://docs.gradle.org/current/userguide/version_catalogs.html#sec:version-catalog-plugin).
Several projects can take their libraries and versions from it.

Import it in `project.yaml`, under a name of your choice:

```yaml title="project.yaml"
modules:
  - app

catalogs:
  company: #(1)!
    from: com.example:company-catalog:1.2.0 #(2)!
    repository: https://repo.example.com/maven #(3)!
```

1. The name that the module files use for the catalog, here `$company`.
2. The Maven coordinates of the catalog, with an exact version.
3. The Maven repository that contains the catalog. It is only used for the catalog, not for the libraries in it.

The [project file reference](../reference/project.md#catalogs) lists the names and versions that are allowed, and how to
set credentials for the repository.

All modules and [templates](templates.md) of the project can then use the libraries of the catalog as `$company.<key>`,
next to those of the project catalog. The keys follow the same rules in both. For example, if the imported catalog
contains `ktor-client-core` and `libs.versions.toml` contains `apache-commons-lang3`:

```yaml title="app/module.yaml"
product: jvm/app

dependencies:
  - $company.ktor.client.core
  - $libs.apache.commons.lang3
```

#### Download of an imported catalog

The first command that reads the modules of the project, such as `./kotlin build`, downloads the catalog to the
[shared cache](../cli/provisioning.md#shared-cache-location). Later commands read it from there and need no network for
it, until you change its version or delete the shared cache. If you [add a trusted key](#adding-a-trusted-key) for the
group of the catalog later, the next command downloads the catalog's signature once.

The download is compared with a checksum from the same repository: SHA-512, SHA-256, SHA-1 or MD5, the first of them that
the repository has. If the checksum doesn't match, or if there is none, the build fails. This detects a damaged download.
To detect that someone replaced both the catalog and its checksum in the repository, add the key of its publisher to the
project. See [Checking signatures](#checking-signatures).

With `repository: mavenLocal`, the catalog is read from your local Maven repository, without a download or a checksum. If
the shared cache has a more recent file with the same coordinates, downloaded from another repository, that file is used
instead.

### Versions from a catalog in settings

A setting in a module file or a template can take its version from the `[versions]` of the project catalog or of an
imported catalog. Write `$<catalog-name>.versions.<key>` as the value:

```toml title="libs.versions.toml"
[versions]
kotlinx-serialization = "1.9.0"
```

```yaml title="app/module.yaml"
settings:
  kotlin:
    version: $company.versions.kotlin #(1)!
    serialization:
      enabled: true
      version: $libs.versions.kotlinx.serialization #(2)!
```

1. The version `kotlin` of the imported catalog `company`.
2. The version `kotlinx-serialization` of the project catalog. As in the keys of libraries, `-` and `_` become `.`.

This works for every setting with a single value, including the settings of [plugins](plugins/overview.md) and
settings that are whole numbers, such as `settings.jvm.jdk.version`. In the catalog, each version has to be a quoted
string, so write `jdk = "21"` and not `jdk = 21`.

The reference has to be the whole value. It isn't replaced inside other text, such as Maven coordinates.

In these settings, only references to `[versions]` are replaced. Any other reference, such as `$libs.plugins.<key>`, is
used as plain text. If the setting accepts any text, there is no error.

Settings that take a library, such as the `processors` of
[Java annotation processing](advanced/java-annotation-processing.md), accept `$<catalog-name>.<key>` like a dependency.

### Unsupported parts of a catalog

The project catalog and imported catalogs can contain everything that Gradle allows, but some parts can't be used:

| Part of the catalog                                  | What happens                                                                                                              |
|------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------|
| `[plugins]`                                          | It is ignored. A dependency on one of its entries is an error.                                                            |
| `[bundles]`                                          | It is ignored. A dependency on a bundle is an error, so list its libraries one by one.                                    |
| Rich versions, such as `{ strictly = "[1.0, 2.0[" }` | They are ignored until they are used. A setting that takes one is an error, and so is a dependency on a library with one. |

For `[plugins]` and `[bundles]`, a setting that takes a library gives the same error as a dependency. Other settings use
the reference [as plain text](#versions-from-a-catalog-in-settings).

### Toolchain catalogs

The **toolchain catalogs** are implicitly defined, and contain libraries that relate to the corresponding toolchain.
The name of such a catalog corresponds to the name of the toolchain in the [settings section](basics.md#settings).
All dependencies in such catalogs usually have the same version, which is the toolchain version.

For example, dependencies for the Compose Multiplatform framework are accessible using the `$compose` catalog name, and
take their versions from the `settings.compose.version` setting.

To use dependencies from toolchain catalogs, use the syntax `$<catalog-name>.<key>` instead of the coordinates, for
example:
```yaml
dependencies:
  - $kotlin.reflect      # dependency from the Kotlin catalog
  - $compose.material3   # dependency from the Compose Multiplatform catalog
```

Catalog dependencies can still have a [scope and visibility](#transitivity-and-scope) even when coming from a catalog:

```yaml
dependencies:
  - $compose.foundation: exported
  - $company.db.engine: runtime-only
```

## Managing Maven repositories

The Kotlin Toolchain needs to fetch Maven dependencies from a Maven repository to use them in your project.
This section describes the default repositories and how to configure more.

### Default repositories

| Name          | ID             | URL                              |
|---------------|----------------|----------------------------------|
| Maven Central | `mavenCentral` | `https://repo1.maven.org/maven2` |
| Google        | `mavenGoogle`  | `https://maven.google.com`       |

### Adding repositories

To add more repositories on top of the default ones, add a `repositories` list to your `module.yaml` file:

```yaml title="module.yaml"
repositories:
  - https://repo.spring.io/ui/native/release #(1)!
  - url: https://dl.google.com/dl/android/maven2/ #(2)!
  - id: jitpack #(3)!
    url: https://jitpack.io
```

1. When using just a string, it is used as both the `url` and `id` of the repository.
2. When only the `url` is set, the `id` defaults to the URL. This is equivalent to just using the URL string without the `url:` key.
3. You can use a custom `id` that is different from the URL by specifying the `id:` key explicitly.

### Overriding or disabling default repositories

Declaring a repository with the `id` of a [default one](#default-repositories) replaces it.
This is how you point Maven Central or Google at a company mirror, or add credentials to them:

```yaml title="module.yaml"
repositories:
  - id: mavenCentral
    url: https://repo.mycompany.com/maven-central-mirror
    credentials:
      file: creds.properties
      usernameKey: username
      passwordKey: password
```

Setting `resolve: false` on such an entry disables the default repository instead of replacing it, so dependencies are
never looked up there:

```yaml title="module.yaml"
repositories:
  - id: mavenGoogle
    url: https://maven.google.com #(1)!
    resolve: false
```

1. The `url` is always required, even for a repository that is only disabled.

### The local Maven repository

Use the special `mavenLocal` URL to resolve dependencies from your local Maven repository:

```yaml title="module.yaml"
repositories:
  - mavenLocal
```

This is handy to consume libraries that you install locally, for example while testing them before a release.
The same URL can also be used to [publish](publishing/libraries.md#publishing-to-the-local-maven-repository) into it.

### Authentication

Private Maven repositories require authentication.
The Kotlin Toolchain only supports username/password authentication via a `.properties` file at the moment.
You can configure it this way:

<div class="grid" markdown>
```yaml title="module.yaml"
repositories:
  - url: https://repo.company.com
    credentials:
      file: ../local.properties #(1)!
      usernameKey: my.username
      passwordKey: my.password
```

1. The relative path to a `.properties` file containing the repository's credentials

```properties title="local.properties"
my.username=joffrey.bion
my.password=YouWishYouKnewIt
```
</div>

## Checking signatures

The files in a Maven repository are often signed with a PGP key of their publisher. A project can list the keys that it
trusts for a Maven group. Every file of that group then has to be signed with one of these keys, or the build fails.
This detects a file that someone replaced in the repository together with its checksum.

### Adding a trusted key

Put the public keys in a folder named `trusted-keys` in the project root. Each file in it is named after a group, followed
by `.asc`:

```shell
my-project/
├─ app/
│  ╰─ module.yaml
├─ trusted-keys/
│  ├─ com.example.asc #(1)!
│  ╰─ com.example.internal.asc
├─ kotlin
├─ kotlin.bat
╰─ project.yaml
```

1. The keys for the group `com.example`. They don't apply to other groups that start with it, such as
   `com.example.internal`.

To add a key:

1. Get the public key from the publisher, and compare its fingerprint with one that the publisher shows somewhere other
   than in the Maven repository.
2. If the key is in your GnuPG keyring, export it as text. Use the fingerprint of the key and the name of the group:
   ```shell
   mkdir -p trusted-keys
   gpg --armor --export 0123456789ABCDEF0123456789ABCDEF01234567 > trusted-keys/com.example.asc
   ```
3. Check which keys the file contains:
   ```shell
   gpg --show-keys trusted-keys/com.example.asc
   ```
4. Commit the folder, so that every checkout of the project uses the same keys.

If a group is signed with several keys, pass all their fingerprints to `gpg --export`. The file then contains all of them,
and each file of the group has to be signed with one of them.

Any other file in the folder is an error, except those with a name that starts with a dot, such as `.DS_Store`. An error in
the folder stops the build before it downloads a dependency.

### Files signed with a subkey

A PGP key consists of a main key and, often, subkeys. Only a signature of the main key counts. A file that is signed with a
subkey is refused with `… is signed with another key than this project expects`, even if `trusted-keys` contains its main
key.

To find out whether the signature names a subkey, list the fingerprints of the key and its subkeys:

```shell
gpg --show-keys --with-subkey-fingerprint trusted-keys/com.example.asc
```

Compare them with the value after `Found:` in the message. It names a subkey if it is the same as a fingerprint below a
line that starts with `sub`. If the value has only 16 digits, it has to be the same as the end of that fingerprint.

A match only shows which key the signature names. The build doesn't check in this case whether the file was changed after
it was signed, or whether the signature is forged. Don't use the file until you have checked it with GnuPG:

1. Get the refused file. If the message ends with `refused file:` and a path, take the file at that path. Otherwise,
   download it from the repository in the message.
2. Download its signature from the same repository. It has the URL of the file, followed by `.asc`.
3. Import the key and check the file:
   ```shell
   gpg --import trusted-keys/com.example.asc
   gpg --verify library-1.0.0.jar.asc library-1.0.0.jar
   ```

Go on only if GnuPG reports `Good signature` and the key after `using` is the subkey that you found. GnuPG also warns that
the key is not certified with a trusted signature, unless you have certified it yourself. If GnuPG reports
`BAD signature`, an error or a revoked key, don't use the file, and keep the group's file in `trusted-keys`.

Adding the key again doesn't help. If the signature is good, you can:

* ask the publisher to sign with the main key, and use a version that is signed that way
* delete the group's file from `trusted-keys`. No file of this group is then checked, in this version or a later one, and
  a file that someone replaced in the repository together with its checksum isn't detected.

### What is checked

For the groups that have a file in `trusted-keys`, the signature is checked for:

* libraries and their metadata, such as POM files, also if they are dependencies of another library
* [imported catalogs](#imported-catalogs)
* [published plugins](plugins/topics/publishing.md)
* dependencies of the [plugins](plugins/overview.md) in the project
* compiler plugins, annotation processors, Maven plugins and other tools that the Kotlin Toolchain gets from a Maven
  repository as dependencies

This applies to downloaded files, to those in the [shared cache](../cli/provisioning.md#shared-cache-location) and to
those in your local Maven repository.

These are not checked:

* groups without a file in `trusted-keys`
* the JUnit console, the Kotlin/Native compiler, JDKs, the Android SDK, and other tools that are downloaded as a
  distribution
* the Kotlin Toolchain itself
* files that a Maven plugin downloads while it runs
* checksums and `maven-metadata.xml` files, because they are published without a signature
* Swift packages

If the dependencies, repositories and keys are the same as in the last build, the signatures of the libraries aren't read
again. The build then only looks at the size and the modification time of each library file. A change that keeps both isn't
detected, nor is a change to the metadata of a library in the shared cache.

### Messages

| Message                                                    | What to do                                                                                                                                                                                                                   |
|------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `… was changed after it was signed`                        | Don't use the file. Ask the publisher for the right one, or use another version. If the message ends with `refused file:` and a path in the shared cache, delete the folder that contains the file. The next build downloads it again and checks it. |
| `… is signed with another key than this project expects`   | Don't use the file until the publisher confirms the key under `Found:` somewhere other than in the repository. Then [add the key](#replacing-a-key). If it is a subkey of a key in the folder, don't use the file either until you have checked it as described in [Files signed with a subkey](#files-signed-with-a-subkey). |
| `… has no signature`                                       | Use a version that is signed, or ask the publisher to add the signature. If the group isn't signed at all, delete its file from `trusted-keys`.                                                                              |
| `… has a signature that can't be read`                     | Ask the publisher for a valid signature, or use another version.                                                                                                                                                             |
| `Unable to download the signature of file …`               | Check the network connection and the repository, then build again.                                                                                                                                                            |
| `The signature of file … is not in the cache`              | Run `./kotlin build` with access to the repository. It downloads the signature.                                                                                                                                              |
| `trusted-keys/… is not a public key`                       | Export the key again, with `--armor` and without `--export-secret-keys`.                                                                                                                                                     |
| `trusted-keys/… is not named <group>.asc`                  | Rename the file to the name of the group followed by `.asc`, or remove it from the folder.                                                                                                                                   |
| `trusted-keys/… is not a file`                             | Replace it with a file that contains the public keys of the group, or remove it from the folder.                                                                                                                             |
| `trusted-keys is not a folder`                             | Rename or delete the file `trusted-keys`, then create the folder and [add the keys](#adding-a-trusted-key).                                                                                                                  |
| `trusted-keys can't be read`, `trusted-keys/… can't be read` | Check that your user may read the folder and the files in it. The message ends with the cause.                                                                                                                             |

Files in the local Maven repository need a signature too: `<file name>.asc` in the same folder. `./kotlin publish mavenLocal`
[doesn't sign](publishing/libraries.md#passing-credentials) the files that it publishes, so a build that takes a library
or plugin of a checked group from there fails with `has no signature`. To test one, move the file of the group out of
`trusted-keys` until you are done.

### Replacing a key

When a publisher changes to a new key, keep the old one as long as you use versions that are signed with it:

1. Get the new key and compare its fingerprint, as for the first one.
2. Export both keys to the file of the group:
   ```shell
   gpg --armor --export <old fingerprint> <new fingerprint> > trusted-keys/com.example.asc
   ```
3. When no version that you use is signed with the old key, export only the new one.

If the old key was stolen, export only the new one. The build then refuses every version that is signed with the old key.

The next build checks the files again whenever a key was added, replaced or removed.

## Using a Maven BOM

To import a BOM, specify its coordinates prefixed by `bom: `

```yaml
dependencies:
  - bom: io.ktor:ktor-bom:2.2.0
  - io.ktor:ktor-client-core 
```

The effects are the following:

* Maven dependencies that are listed in the BOM no longer need a version (e.g., `io.ktor:ktor-client-core`).
  The version from the BOM is used in this case.
* Dependency versions declared in the BOM participate in version conflict resolution.

!!! tip "This also applies to catalog dependencies!"

    If a dependency in the [library catalog](#library-catalogs) is only used in modules that 
    declare a BOM that provides a version for it, then the version can be omitted there:

    <div class="grid" markdown>
    ```yaml title="libs.versions.toml"
    [libraries]
    ktor-client-core = "io.ktor:ktor-client-core"
    ```
    ```yaml title="module.yaml"
    dependencies:
      - bom: io.ktor:ktor-bom:3.2.0
      - $libs.ktor.client.core
    ```
    </div>

## SwiftPM dependencies

[Multiplatform modules](../user-guide/multiplatform.md) with Apple platforms can import Objective-C APIs from
Objective-C and Swift code using SwiftPM dependencies:

```yaml
product: ios/app

dependencies:
  - swiftPackage:
      repository: "https://github.com/firebase/firebase-ios-sdk.git"
      version: "12.17.0"
      products: [ "FirebaseAnalytics" ]
```

The list of products available in the package can often be found in the Package documentation or in the 
[Package.swift file](https://github.com/firebase/firebase-ios-sdk/blob/33a468adfdb75b53f05a37e7c886ca7c962b5c17/Package.swift#L43).

SwiftPM integration is based on importing Clang modules using [native interop](../user-guide/advanced/native-interop.md). 
The import mechanism automatically discovers Clang modules in specified Swift packages and makes all 
available modules accessible to Kotlin code — similar to how API visibility works in Swift and Objective-C.

Imported Objective-C APIs are contained in namespaces that start with the `swiftPMImport` prefix and end with the module 
name:

```kotlin
// app/src/app.kt
import swiftPMImport.app.FIRAnalytics
import swiftPMImport.app.FIRApp
```

### Set platform constraints

Some SwiftPM dependencies may not compile or provide valid APIs for all Apple platforms in your module. For example, the 
Google Maps SDK currently only supports iOS targets. In this case add the SwiftPM dependency to a specific `dependencies`
block:

```yaml
product:
  type: kmp/lib
  platforms: [iosSimulatorArm64, iosArm64, macosArm64]

dependencies@ios:
  - swiftPackage:
      repository: "https://github.com/googlemaps/ios-maps-sdk.git"
      version: "10.6.0"
      products: [ "GoogleMaps" ]
```

The shorthand notation for the version means a [strict version](https://docs.swift.org/swiftpm/documentation/packagedescription/package/dependency/package(url:exact:)/#discussion) 
of dependency will apply. Other types of dependencies can be specified using the `type` property:
```yaml
  - swiftPackage:
      repository: "https://github.com/googlemaps/ios-maps-sdk.git"
      version: 
        value: "10.6.0" # or branch_foo / revision_sha
        type: from # or branch / revision
```

### Importing local Swift packages

The SwiftPM import mechanism also allows importing Swift packages from the local file system.

```yaml
product: ios/app

dependencies:
  - localSwiftPackage:
      path: /path/to/CryptoKitWrapper
      products: [ "CryptoKitWrapper" ]
```

Such packages can be useful to wrap APIs only accessible in Swift:

```swift
// /path/to/CryptoKitWrapper/Sources/CryptoKitWrapper/CryptoKitWrapper.swift
// CryptoKit is a system library with Swift APIs that are not accessible to Objective-C
import CryptoKit
import Foundation

@objc public class CryptoKitWrapper: NSObject {
    @objc public static func sha256(data: NSData) -> NSString {
        return SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined() as NSString
    }
}
```

and called in Kotlin/Native code:

```kotlin
// src@apple/sha256.kt
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.dataUsingEncoding
import swiftPMImport.lib.CryptoKitWrapper

fun sha256(value: String): String {
    @OptIn(ExperimentalForeignApi::class)
    return CryptoKitWrapper.sha256WithData(
        (value as NSString).dataUsingEncoding(NSUTF8StringEncoding)!!
    )
}
```

### Publishing libraries with SwiftPM dependencies

When a [published library](publishing/libraries.md) declares SwiftPM dependencies, they are published alongside its artifacts so
that consumers of the library know which Swift packages they have to fetch and link. Nothing needs to be configured for
this: the SwiftPM dependencies of the library are described in an additional `-swiftpm-metadata.json` artifact, in the
same format as the one published by the Kotlin Gradle Plugin.

Only the SwiftPM dependencies declared by the library itself are published. The ones declared by their own dependencies 
are published by those dependencies and are collected by walking the whole dependency graph.

!!! warning "Libraries depending on local Swift packages can only be published to the local Maven repository"
    [Local Swift packages](#importing-local-swift-packages) are published as the absolute path they had on the
    publishing machine, so only consumers building on that same machine could resolve them reliably. This is why a library that
    depends on local Swift packages can only be published to the local Maven repository (`mavenLocal`), which is
    machine-local as well. Publishing it to any other repository fails with an error, so use remote packages in
    libraries that you share with others.
