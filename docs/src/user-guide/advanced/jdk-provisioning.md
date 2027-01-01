---
description: |
  Our philosophy is that you should be able to run your project without manually installing anything on your machine, 
  setting `JAVA_HOME`, or configuring anything. This is why the Kotlin Toolchain is able to provision a JDK automatically for you.
  This page describes how this can be configured to suit your needs.
---
# JDK provisioning

The Kotlin Toolchain needs a JDK (Java Development Kit) for various things in your project:

* compile Kotlin and Java sources
* run tests
* run JVM apps
* ...and more

Our philosophy is that you should be able to run your project without manually installing anything on your machine, 
setting `JAVA_HOME`, or configuring anything. This is why the Kotlin Toolchain is able to provision a JDK automatically for you.

For many projects, it is important to be able to control the JDK version and sometimes even the distribution.
This page describes how this can be configured. 

## Default behavior

By default, the Kotlin Toolchain doesn't constrain the JDK distribution, but it expects a specific major version: **currently 25**.

Since the default [selectionMode](#jdk-selection-mode) is `auto`, the Kotlin Toolchain will look for a JDK 25 in 
`JAVA_HOME`, and if not found, will provision one. An Oracle GraalVM in `JAVA_HOME` is used only if you
[acknowledge its license](#licensing).

## JDK requirements

To compile, test, and run the JVM code of a module, the Kotlin Toolchain uses a JDK that matches the requirements you
configure in the module file. If it can't, the build fails.
If nothing is explicitly configured, the default requirements apply.

The exception is [Compose Hot Reload](../builtin-tech/compose-multiplatform.md#compose-hot-reload), which runs your app on
the JetBrains Runtime of the configured major version, whatever the `distributions` are.
The [selection mode](#jdk-selection-mode) applies to it too: with `javaHome`, `JAVA_HOME` must be a JetBrains Runtime.

You can currently customize 2 criteria:

* the **major version**, at least 17 (e.g., 17, 21, 25)
* the acceptable **distributions** (e.g., Temurin, Zulu)

Here is how it looks:

```yaml title="module.yaml"
settings:
  jvm:
    jdk:
      version: 21  # major JDK version
      distributions: [temurin, zulu]  # optional allowlist of distributions
```

For a module with Kotlin code, the newest JDK that works depends on the Kotlin version:

* **JVM target**: without `settings.jvm.release`, the JDK version is also the JVM target. The highest target is 24 for
  Kotlin 2.2, 25 for Kotlin 2.3 and 26 for Kotlin 2.4. To use a newer JDK with one of these versions, set
  `settings.jvm.release` to a target that the version supports.
* **Native Kotlin compiler**: where the CLI runs [with native compilers](../../cli/index.md#systems), the one for the
  default Kotlin version reads JDK 27 or lower. A native Kotlin compiler that the CLI
  [downloads](../../cli/provisioning.md#tools), as it does on Windows x64, reads JDK 26 or lower.

If the native Kotlin compiler can't read the classes of the JDK, the build fails with an error that names the newest JDK
it can read.

The native Java compiler works only with JDK 25. With any other JDK, the `javac` of that JDK compiles the Java sources of a
module, on the JVM.

With JDK 25 too, the Java sources of a module are compiled on the JVM if the module uses one of these:

* [Java annotation processors](java-annotation-processing.md)
* an option in `settings.java.freeCompilerArgs` that starts with `-J`, `-proc`, `--processor` or `-Xplugin`
* incremental Java compilation (`settings.java.compileIncrementally: true`)

The build doesn't mention that it compiles Java sources on the JVM. If you set the environment variable
`KOTLIN_CLI_RUNTIME` to `native`, which forbids the JVM for the CLI and for compiling Kotlin/JVM, Java and Kotlin/Native
code, such a build fails with an error that says why it needs the JVM.

??? question "Can I use an exact JDK version, like `17.0.2+8`?"

    Yes, but not via the provisioning settings. It is unclear how to reliably work with such a configuration, because 
    exact versions/patches differ between vendors and even between OSes for the same vendor.

    If you want to control the exact version, you can use the `JAVA_HOME` environment variable to point to a specific 
    JDK, and make sure the JDK requirement settings match this JDK. You can also disable the provisioning by setting 
    `settings.jvm.jdk.selectionMode: javaHome` to ensure `JAVA_HOME` is used, and not a fallback. Read below about how 
    the JDK discovery works.

??? question "Why a list of distributions?"

    Some vendors don’t publish all versions of their distributions on all platforms.
    Because of this, even if you have a preference for one JDK distribution, you may have to accept another one as 
    fallback so that other developers can work on platforms that your preferred JDK doesn't support.

    For example, Amazon Corretto doesn't support Windows ARM64 machines at the moment, so you might want to set a 
    fallback to Microsoft's JDK for this case:

    ```yaml
    settings:
      jvm:
        jdk:
          distributions: [corretto, microsoft]
    ```

## JDK selection mode

Based on the requirements we've seen above, the Kotlin Toolchain will make sure that a matching JDK is available for the build.

There are 3 ways it can do this, which you can choose from via `settings.jvm.jdk.selectionMode`:

* `auto` (default): the Kotlin Toolchain will use the JDK from `JAVA_HOME` if it matches the requirements, otherwise it will 
  provision a JDK.
* `alwaysProvision`: the Kotlin Toolchain will always provision a JDK, even if `JAVA_HOME` matches the requirements.
  This setting improves the consistency between builds across machines.
* `javaHome`: the Kotlin Toolchain will exclusively use `JAVA_HOME`, and thus fail the build if `JAVA_HOME` does not match the
  requirements. In this mode, auto-provisioning is effectively disabled.

### How requirements are checked

When the Kotlin Toolchain is configured to attempt using `JAVA_HOME`, it reads the `release` file present in all modern JDKs, which
contains the JDK version and vendor. From that file, the Kotlin Toolchain checks that:

* the major version matches the requested one
* the distribution is one of the allowed `distributions`, if you set them
* you [acknowledged the license](#licensing) of the distribution, if it requires one

All distributions of the [default list](#provisioning-mechanism) are recognized, including GraalVM Community Edition and
Oracle GraalVM. Any other JDK, such as Oracle JDK, satisfies the requirements only if you don't set `distributions`.

If a check fails or the `release` file is not present (for instance, in an old JDK), the requirements are considered
unsatisfied, and the consequence depends on the selection mode (in `auto` mode, the Kotlin Toolchain will provision a JDK;
in `javaHome` mode, the build will fail).

## Provisioning mechanism

When the Kotlin Toolchain decides to provision a JDK, it fetches metadata about JDKs, and finds the latest available JDK for the 
requested major version on your current OS/architecture, for each of the accepted distributions (if specified).

Among all JDKs found, the Kotlin Toolchain will prefer the distribution that appears first in `settings.jvm.jdk.distributions` or in
the default list. The default list is ordered this way:

- Eclipse Temurin, a.k.a. Adoptium
- Azul Zulu
- Amazon Corretto
- JetBrains Runtime
- Oracle OpenJDK
- Microsoft
- Alibaba Dragonwell
- BellSoft Liberica
- SapMachine
- IBM Semeru Open Edition
- GraalVM Community Edition
- Oracle GraalVM (:warning: requires license)

## Licensing

Some JDK vendors require a commercial license for using some of their distributions in production.
Among the distributions that the Kotlin Toolchain recognizes, only Oracle GraalVM requires one. Until you acknowledge its
license:

* If you list it in `settings.jvm.jdk.distributions`, the build fails.
* If you don't set `distributions`, an Oracle GraalVM in `JAVA_HOME` doesn't satisfy the requirements. In `auto` mode, the
  Kotlin Toolchain provisions another JDK. In `javaHome` mode, the build fails.

If you want to use the Kotlin Toolchain with such a distribution, you must make sure you understand the terms of the license, and have
the appropriate contracts or agreements with the vendor.

If you do, acknowledge the license by adding the distribution name to `settings.jvm.jdk.acknowledgedLicenses` (see 
examples below).

The acknowledgement applies to the JDK of the module. The JDK for compiling native, web and common Kotlin code is selected
with the default settings, so an Oracle GraalVM in `JAVA_HOME` is never used for it.

The license of a JDK in `JAVA_HOME` that isn't recognized, such as Oracle JDK, is not checked.

## Examples

### Specific major version

With the following configuration, the Kotlin Toolchain will use the `JAVA_HOME` JDK if it's any JDK 17
except Oracle GraalVM, whose [license](#licensing) isn't acknowledged here.
If not, it will provision the latest patch of JDK 17 from the first distribution of the default list that has one for
your platform. On most platforms, this is Temurin 17.

```yaml title="module.yaml"
settings:
  jvm:
    jdk:
      version: 17
```

### Limited distributions

With the following configuration, the Kotlin Toolchain will use the `JAVA_HOME` JDK if it's Amazon Corretto or Microsoft JDK 21.
If not, provision the latest patch of Amazon Corretto 21, or fall back to Microsoft 21 if not found (for example on a
Windows ARM64 machine).

```yaml title="module.yaml"
settings:
  jvm:
    jdk:
      version: 21
      distributions: [corretto, microsoft]
```

### One specific commercial distribution

Require Oracle GraalVM 21 and acknowledge its license. The Kotlin Toolchain uses the `JAVA_HOME` JDK if it's an Oracle
GraalVM 21. If not, it provisions one.

```yaml title="module.yaml"
settings:
  jvm:
    jdk:
      version: 21
      distributions: [oracleGraalVM]
      acknowledgedLicenses: [oracleGraalVM]
```

### One specific full JDK version

Set `JAVA_HOME` to a specific build of Amazon Corretto 21, and ensure the Kotlin Toolchain uses it:

```yaml title="module.yaml"
settings:
  jvm:
    jdk:
      version: 21
      distributions: [corretto]
      selectionMode: javaHome # (1)!
```

1.   Ensures the Kotlin Toolchain never provisions another JDK, just fail if the machine is misconfigured

### Ignoring `JAVA_HOME`

Always use a Corretto 21 from the Kotlin Toolchain-managed cache (provision it the first time), regardless of 
`JAVA_HOME`.

```yaml title="module.yaml"
settings:
  jvm:
    jdk:
      version: 21
      distributions: [corretto]
      selectionMode: alwaysProvision
```
