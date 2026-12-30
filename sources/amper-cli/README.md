See the [instructions how to use Amper CLI](../../docs/src/cli/index.md)

## Troubleshooting

### Debug logs

Each command that builds or inspects a project, such as `build`, `test` or `show modules`, writes its logs to a folder of
its own, `build/logs/amper_<date>_<time>_<process IDs>_<command>`.
Please refer to the `debug.log` and `info.log` files there.

### OpenTelemetry traces

Amper provides information what exactly was executed and when.
It is written to `telemetry/kotlin_cli_traces.jsonl` in the same folder as the logs.

Traces format is very useful to understand exact compiler options or how tasks run in parallel.

To open and analyze traces, run the following command in the project's folder. It downloads and starts
[jaeger](https://www.jaegertracing.io), imports the traces from `build/logs` and opens `http://127.0.0.1:16686` in the
browser:

```
./kotlin tool jaeger
```

### Profiling

Amper has an embedded profiling feature, so you can enable the 
[async-profiler](https://github.com/async-profiler/async-profiler)
right from the command line and collect a .jfr profiling snapshot in the current folder.
It doesn't work on Windows. It works only when the CLI runs on the JVM, so set the environment variable
`KOTLIN_CLI_RUNTIME` to `jvm`:

```
KOTLIN_CLI_RUNTIME=jvm ./kotlin --profile build
```

### Reporting issues
If something breaks in this fork, open a pull request here that fixes it, as [CONTRIBUTING.md](../../CONTRIBUTING.md)
says. Report it to JetBrains, in their [YouTrack](https://youtrack.jetbrains.com/issues/KTC) tracker, only if it also
happens with their release. Provide as much information as possible, such as:
- Your operating system and architecture
- The Amper version
- The Amper project files
- The console output and error messages
- (optional, but advised) logs from `build/logs` directory
- The steps to reproduce the issue

## Running Amper CLI from sources

It is possible to use Kotlin CLI built from sources, please check out the Kotlin Toolchain project and use 
`./kotlin-from-sources` instead of `./kotlin` (or `./kotlin-from-sources.bat` instead of `./kotlin.bat`).
The build output and logs of your project then go to its `build-from-sources` folder instead of `build`.
