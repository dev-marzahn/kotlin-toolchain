import { copyFileSync, existsSync, mkdirSync, readFileSync } from "node:fs";
import { delimiter, dirname, join } from "node:path";
import { PinnedScript } from "./release";

export const faults = {
  ignoresTheProjectsPin: "rem uses its own version everywhere",
  misreadsTheProjectsReleaseTag: "rem downloads a project's version from the wrong release",
  buildsNothing: "rem exits with 0 without building",
  takesEveryFailureForAMissingVersion: "rem says that the version does not exist",
};

if (import.meta.main) process.exit(await runKotlinBat(process.argv.at(-1) ?? ""));

async function runKotlinBat(command: string): Promise<number> {
  const [program, action] = command.split(" ");
  const isGlobal = program === "kotlin";
  const started = isGlobal
    ? foldersOnPath().map(scriptIn).find((script) => existsSync(script))
    : scriptIn(process.cwd());
  if (!started) throw new Error(`There is no ${program}`);
  const hasFault = (fault: string) => readFileSync(started, "utf8").includes(fault);

  const pinning = isGlobal && !hasFault(faults.ignoresTheProjectsPin) ? findPinningScript(started) : started;
  const text = readFileSync(pinning, "utf8");
  const missingPin = findMissingPin(text);
  if (missingPin) {
    console.error(`failed to detect the distribution ${missingPin} in '${pinning}'`);
    return 1;
  }
  const { version, archivePath } = new PinnedScript(text);
  const misreadsTag = pinning !== started && hasFault(faults.misreadsTheProjectsReleaseTag);
  const url = `${process.env.KOTLIN_CLI_DOWNLOAD_ROOT}${misreadsTag ? "/wrong" : ""}${archivePath}`;
  if (!(await install(version, url, hasFault(faults.takesEveryFailureForAMissingVersion)))) return 1;

  if (action === "--version") console.log(`Kotlin Toolchain version ${version}`);
  if (action === "init") copyFileSync(pinning, scriptIn(process.cwd()));
  if (action === "run" && !hasFault(faults.buildsNothing)) console.log("Hello from a project built on Windows");
  return 0;
}

function findMissingPin(text: string): "version" | "checksum" | undefined {
  if (!text.includes("kotlin_cli_version")) return "version";
  if (!text.includes("kotlin_cli_sha256")) return "checksum";
}

async function install(version: string, url: string, everyFailureIsAMissingVersion: boolean): Promise<boolean> {
  const installation = join(process.env.LOCALAPPDATA ?? "", version);
  if (existsSync(installation)) return true;
  console.log(`Downloading Kotlin Toolchain distribution v${version}...`);
  const status = await fetch(url).then((response) => response.status, () => undefined);
  if (status === 200) {
    mkdirSync(installation, { recursive: true });
    return true;
  }
  if (isCurlOnPath()) console.error("curl: (22) failed");
  const isMissing = status === 404 || everyFailureIsAMissingVersion;
  console.error(isMissing ? missingVersion(version, url) : unreachableServer(version, url));
  return false;
}

function missingVersion(version: string, url: string): string {
  return `ERROR: Kotlin Toolchain distribution v${version} is not available: ${url} does not exist. To update, replace the scripts kotlin and kotlin.bat`;
}

function unreachableServer(version: string, url: string): string {
  return `ERROR: Could not download Kotlin Toolchain distribution v${version} from ${url}`;
}

function findPinningScript(started: string): string {
  for (let folder = process.cwd(); folder !== dirname(folder); folder = dirname(folder)) {
    const script = scriptIn(folder);
    const hasProject = existsSync(join(folder, "project.yaml"));
    if (existsSync(script)) {
      if (hasProject || existsSync(join(folder, "module.yaml"))) return script;
      console.error(`WARNING: Found wrapper script '${script}', but no project.yaml or module.yaml near it.`);
    } else if (hasProject) {
      const { version } = new PinnedScript(readFileSync(started, "utf8"));
      console.error(
        `WARNING: Found a project.yaml in '${folder}', but the wrapper script is missing; using Kotlin Toolchain v${version}.`,
      );
      return started;
    }
  }
  return started;
}

function isCurlOnPath(): boolean {
  return foldersOnPath().some((folder) => folder.endsWith("\\system32"));
}

function foldersOnPath(): string[] {
  return process.env.PATH?.split(delimiter) ?? [];
}

function scriptIn(folder: string): string {
  return join(folder, "kotlin.bat");
}
