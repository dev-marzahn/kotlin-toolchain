The best way to contribute to Amper right now is to try it and share your feedback. Your input will help immensely in defining the future direction of the project.

Submit your ideas in the [tracker](https://youtrack.jetbrains.com/issues/AMPER) or join the [Slack channel](https://kotlinlang.slack.com/archives/C062WG3A7T8) for discussions.

As we perform various experiments around the build tool experience, the release branch becomes outdated quickly. Thus, while appreciated, external contributions to the code base will probably bring little value. Until the project development stabilizes, we encourage you to provide feedback instead.

## Building the distribution

The distribution contains three native executables: `kotlin-cli`, `kotlin-compiler` (Kotlin/JVM and Java) and
`konan-compiler` (Kotlin/Native). Building them needs GraalVM 25 and about 20 GB of free memory:

```bash
GRAALVM_HOME=/path/to/graalvm ./kotlin do buildNativeDistribution
```

The result is in `build/tasks/_amper-cli_buildNative@amper-distribution/dist`.

The `native-image` folder of `amper-cli`, `amper-native-compiler` and `amper-konan-compiler` holds the reachability
metadata of each executable. If that folder contains a `profile.iprof.gz`, it is used for profile-guided optimization,
which needs Oracle GraalVM. When you update the bundled Kotlin version, record the metadata and the profile again.
