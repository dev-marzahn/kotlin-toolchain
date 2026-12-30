import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import type { CommandRun, FreshMachine } from "./freshMachine";
import type { PinnedScript } from "./release";

type Check = (machine: FreshMachine) => Promise<void>;

const greeting = "Hello from a project built on Windows";
const unreachableServer = "http://127.0.0.1:1/R%20&%20D";

export const checks: [string, Check][] = [
  ["a project's kotlin.bat builds and runs it", buildWithOwnScript],
  ["a global kotlin.bat builds a project with the version it pins", buildWithGlobalScript],
  ["a global kotlin.bat creates a project that pins the version that ran", createWithGlobalScript],
  ["a missing version is named, with curl.exe", reportMissingVersion({ withoutCurl: false })],
  ["a missing version is named, without curl.exe", reportMissingVersion({ withoutCurl: true })],
  ["an unreachable server is named, with curl.exe", reportUnreachableServer({ withoutCurl: false })],
  ["an unreachable server is named, without curl.exe", reportUnreachableServer({ withoutCurl: true })],
  ["a global kotlin.bat names the scripts and projects it skips", warnAboutSkippedFolders],
  ["a global kotlin.bat names a project's script without a version", refuseScriptWithout("version", "@echo off\r\n")],
  [
    "a global kotlin.bat names a project's script without a checksum",
    refuseScriptWithout("checksum", "@echo off\r\nset kotlin_cli_version=0.0.2\r\n"),
  ],
  ["a project's kotlin.bat installs its version where another tar comes first on the PATH", installNextToAnotherTar],
];

async function buildWithOwnScript(machine: FreshMachine): Promise<void> {
  const run = await machine.run(machine.addProject("project"), ".\\kotlin.bat run");
  expectResult(run, 0, downloadOf(machine.projectScript), greeting);
}

async function buildWithGlobalScript(machine: FreshMachine): Promise<void> {
  const project = machine.addProject("project for the global script");
  const run = await machine.run(join(project, "src"), "kotlin run", {
    appData: machine.addFolder("AppData of the global script"),
  });
  expectResult(run, 0, downloadOf(machine.projectScript), greeting);
}

async function createWithGlobalScript(machine: FreshMachine): Promise<void> {
  machine.addProject("parent");
  const created = machine.addFolder("parent/created");
  expectResult(await machine.run(created, "kotlin init --from-template jvm-cli --no-ai --no-git"), 0);
  if (readFileSync(join(created, "kotlin.bat"), "utf8") !== machine.projectScript.text) {
    throw new Error("The kotlin.bat of the created project is not the one whose version ran");
  }
}

function reportMissingVersion(options: { withoutCurl: boolean }): Check {
  return async (machine) => {
    const { version, archivePath } = machine.globalScript;
    const run = await machine.run(machine.addFolder("outside"), "kotlin build", options);
    expectResult(
      run,
      1,
      `ERROR: Kotlin Toolchain distribution v${version} is not available: ${machine.server}${archivePath} does not exist.`,
      "To update, replace the scripts kotlin and kotlin.bat",
    );
    expectDownloader(run, options);
  };
}

function reportUnreachableServer(options: { withoutCurl: boolean }): Check {
  return async (machine) => {
    const { version, archivePath } = machine.globalScript;
    const outside = machine.addFolder("outside");
    const run = await machine.run(outside, "kotlin build", { ...options, downloadRoot: unreachableServer });
    expectResult(
      run,
      1,
      `ERROR: Could not download Kotlin Toolchain distribution v${version} from ${unreachableServer}${archivePath}`,
    );
    expectDownloader(run, options);
  };
}

async function warnAboutSkippedFolders(machine: FreshMachine): Promise<void> {
  const project = dirname(machine.addFile("unpinned/project.yaml", "modules: []\n"));
  const script = machine.addFile("unpinned/tools/kotlin.bat", machine.projectScript.text);
  const run = await machine.run(machine.addFolder("unpinned/tools/src"), "kotlin build");
  expectResult(
    run,
    1,
    `WARNING: Found wrapper script '${script}', but no project.yaml or module.yaml near it.`,
    `WARNING: Found a project.yaml in '${project}', but the wrapper script is missing; using Kotlin Toolchain v${machine.globalScript.version}.`,
  );
}

function refuseScriptWithout(missingPin: "version" | "checksum", text: string): Check {
  return async (machine) => {
    const project = `without a ${missingPin}`;
    machine.addFile(`${project}/module.yaml`, "product: jvm/app\n");
    const script = machine.addFile(`${project}/kotlin.bat`, text);
    const run = await machine.run(machine.addFolder(`${project}/src`), "kotlin build");
    expectResult(run, 1, `failed to detect the distribution ${missingPin} in '${script}'`);
  };
}

async function installNextToAnotherTar(machine: FreshMachine): Promise<void> {
  const anotherTar = machine.addFile("tools/tar.bat", "@echo This tar can't read C: 1>&2 & exit /b 2\r\n");
  const run = await machine.run(machine.addProject("project next to another tar"), ".\\kotlin.bat --version", {
    firstOnPath: [dirname(anotherTar)],
    appData: machine.addFolder("AppData next to another tar"),
  });
  expectResult(run, 0, `Kotlin Toolchain version ${machine.projectScript.version}`);
}

function downloadOf({ version }: PinnedScript): string {
  return `Downloading Kotlin Toolchain distribution v${version}...`;
}

function expectResult({ exitCode, output }: CommandRun, expectedExitCode: number, ...expectedTexts: string[]): void {
  if (exitCode !== expectedExitCode) throw new Error(`The exit code is ${exitCode}, not ${expectedExitCode}`);
  for (const text of expectedTexts) {
    if (!output.includes(text)) throw new Error(`The output lacks "${text}"`);
  }
}

function expectDownloader({ output }: CommandRun, { withoutCurl }: { withoutCurl: boolean }): void {
  const usedCurl = output.includes("curl: (");
  if (usedCurl === withoutCurl) throw new Error(`curl.exe was ${usedCurl ? "" : "not "}used`);
}
