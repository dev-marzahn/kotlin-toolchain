import { cpSync, mkdirSync, writeFileSync } from "node:fs";
import { basename, delimiter, dirname, join } from "node:path";
import { exitWith } from "../commandLine";
import type { PinnedScript } from "./release";

export type CommandRun = { exitCode: number; output: string };
type RunOptions = { withoutCurl?: boolean; downloadRoot?: string; firstOnPath?: string[]; appData?: string };

const variablesOfEveryWindows = [
  "APPDATA",
  "ComSpec",
  "HOMEDRIVE",
  "HOMEPATH",
  "NUMBER_OF_PROCESSORS",
  "OS",
  "PATHEXT",
  "PROCESSOR_ARCHITECTURE",
  "ProgramData",
  "ProgramFiles",
  "SystemDrive",
  "SystemRoot",
  "TEMP",
  "TMP",
  "USERNAME",
  "USERPROFILE",
  "windir",
];

export class FreshMachine {
  private readonly globalInstallation: string;

  constructor(
    private readonly directory: string,
    readonly projectScript: PinnedScript,
    readonly globalScript: PinnedScript,
    readonly server: string,
  ) {
    this.globalInstallation = dirname(this.addFile("global/kotlin.bat", globalScript.text));
  }

  addProject(path: string): string {
    const project = dirname(this.addFile(`${path}/kotlin.bat`, this.projectScript.text));
    cpSync(join(import.meta.dir, "project"), project, { recursive: true });
    return project;
  }

  addFile(path: string, text: string): string {
    const file = join(this.addFolder(dirname(path)), basename(path));
    writeFileSync(file, text);
    return file;
  }

  addFolder(path: string): string {
    const folder = join(this.directory, path);
    mkdirSync(folder, { recursive: true });
    return folder;
  }

  async run(folder: string, command: string, options: RunOptions = {}): Promise<CommandRun> {
    const child = Bun.spawn([windowsVariable("ComSpec"), "/d", "/s", "/c", command], {
      cwd: folder,
      env: this.environment(options),
      stdio: ["ignore", "pipe", "pipe"],
    });
    const [stdout, stderr, exitCode] = await Promise.all([child.stdout.text(), child.stderr.text(), child.exited]);
    const output = stdout + stderr;
    console.log(`${folder}> ${command}\n${output.trim()}\nExit code: ${exitCode}`);
    return { exitCode, output };
  }

  private environment({
    withoutCurl = false,
    downloadRoot = this.server,
    firstOnPath = [],
    appData = join(this.directory, "AppData"),
  }: RunOptions): NodeJS.ProcessEnv {
    return {
      ...Object.fromEntries(variablesOfEveryWindows.map((name) => [name, process.env[name]])),
      LOCALAPPDATA: appData,
      PATH: [...firstOnPath, this.globalInstallation, ...(withoutCurl ? [] : foldersOfWindows())].join(delimiter),
      KOTLIN_CLI_DOWNLOAD_ROOT: downloadRoot,
    };
  }
}

function foldersOfWindows(): string[] {
  const windows = windowsVariable("SystemRoot");
  return [`${windows}\\system32`, windows, `${windows}\\System32\\WindowsPowerShell\\v1.0`];
}

function windowsVariable(name: "ComSpec" | "SystemRoot"): string {
  return process.env[name] ?? exitWith(`${name} is not set: this check runs only on Windows`);
}
