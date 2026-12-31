import { chmodSync, copyFileSync, cpSync, existsSync, mkdtempSync, realpathSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";
import { atExit } from "../benchmark/atExit";
import { exitWith, parseCommandLine } from "../commandLine";
import { serveRelease } from "../releaseServer";
import { type Build, containerOf, macWithoutSettings } from "./machines";

const usage = `Usage: bun fork/release/check-kotlin.ts <folder> --tag <tag> --version <version> [--image <image>]

Checks that the script kotlin of a version installs it and builds and runs an
app for the JVM and a Kotlin/Native app with the native executables, before the
version is published. The folder holds the script and the archive for the
machine. This machine serves the archive itself.

  --tag <tag>          the tag of the release that the script downloads from
  --version <version>  the version that the script has to install
  --image <image>      build in a container of this Docker image, a Linux for
                       x64 that has curl or is an Ubuntu, which gets it;
                       without --image, build on this Mac`;

const { values: options, positionals } = parseCommandLine(usage, {
  allowPositionals: true,
  options: { tag: { type: "string" }, version: { type: "string" }, image: { type: "string" } },
});
const { tag, version, image } = options;
if (positionals.length !== 1 || !tag || !version) exitWith(usage);
const folder = resolve(positionals[0]);
const script = join(folder, "kotlin");
if (!existsSync(script)) exitWith(`There is no ${script}`);

const workspace = realpathSync(mkdtempSync(join(tmpdir(), "kotlin-script-")));
atExit(() => rmSync(workspace, { recursive: true, force: true, maxRetries: 5 }));
const project = addProject(workspace, script);
const machine = image ? containerOf(image, project) : macWithoutSettings(workspace);
const server = serveRelease({ folder, tag, hostname: "0.0.0.0" });

const { exitCode, output } = await run(machine.buildWith(`http://${machine.nameOfThisHost}:${server.port}`));
if (exitCode !== 0) fail(`The build failed with exit code ${exitCode}`);
for (const text of [`Downloading Kotlin Toolchain distribution v${version}...`, ...machine.expectedTexts]) {
  if (!output.includes(text)) fail(`The output lacks "${text}"`);
}
console.log("\nThe script installed the version and built the project");
process.exit(0);

function addProject(parent: string, script: string): string {
  const project = join(parent, "project");
  cpSync(join(import.meta.dir, "../native/project"), project, { recursive: true });
  copyFileSync(script, join(project, "kotlin"));
  chmodSync(join(project, "kotlin"), 0o755);
  return project;
}

async function run({ command, environment }: Build): Promise<{ exitCode: number; output: string }> {
  const child = Bun.spawn(command, { cwd: project, env: environment, stdio: ["ignore", "pipe", "inherit"] });
  let output = "";
  for await (const text of child.stdout.pipeThrough(new TextDecoderStream())) {
    process.stdout.write(text);
    output += text;
  }
  return { exitCode: await child.exited, output };
}

function fail(reason: string): never {
  console.error(`\n${reason}`);
  process.exit(1);
}
