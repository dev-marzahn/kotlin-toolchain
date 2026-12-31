import { cpSync, readFileSync } from "node:fs";
import { platform } from "node:os";
import { join } from "node:path";
import { atExit } from "../benchmark/atExit";
import { type KotlinRun, Workspace } from "../benchmark/workspace";
import { executablesOf } from "./distribution";
import { newestGlibcNeededBy } from "./glibc";
import type { Report } from "./report";

type Check = (launcher: string, report: Report) => Promise<void>;
type ScriptRun = { exitCode: number; output: string };

const withoutJvm = { ...process.env, KOTLIN_CLI_RUNTIME: "native", KOTLIN_CLI_JAVA_OPTIONS: "" };
const kotlinFiles = "900";
const linuxChecks: [string, Check][] = [["glibc", reportNeededGlibc]];

export const checks = new Map<string, Check>([
  ...(platform() === "linux" ? linuxChecks : []),
  ["apps", buildAndTestApps],
  ["plugin", buildWithPlugin],
  ["kotlin-native", runKotlinNativeApp],
  ["incremental", compareIncremental],
  ["clean", measure("clean")],
  ["edit", measure("edit")],
  ["test", measure("test")],
]);

async function reportNeededGlibc(launcher: string, report: Report): Promise<void> {
  report(`the executables need glibc ${newestGlibcNeededBy(executablesOf(launcher))}`);
}

async function buildAndTestApps(launcher: string, report: Report): Promise<void> {
  using workspace = new Workspace(launcher, withoutJvm);
  const project = workspace.addProject("apps");
  const build = await runSuccessfully(workspace, project, "build");
  report(`build ${build.seconds.toFixed(1)} s`);
  const tests = await runSuccessfully(workspace, project, "test");
  report(`tests ${tests.seconds.toFixed(1)} s`);
}

async function buildWithPlugin(launcher: string, report: Report): Promise<void> {
  using workspace = new Workspace(launcher, withoutJvm);
  const project = workspace.addProject("plugin", { withPlugin: true });
  const build = await runSuccessfully(workspace, project, "build");
  report(`build ${build.seconds.toFixed(1)} s`);
  const check = await runSuccessfully(workspace, project, "check", "codeStyle");
  report(`check ${check.seconds.toFixed(1)} s`);
}

async function runKotlinNativeApp(launcher: string, report: Report): Promise<void> {
  using workspace = new Workspace(launcher, withoutJvm);
  const project = join(workspace.directory, "kotlin-native");
  cpSync(join(import.meta.dir, "project"), project, { recursive: true });
  const app = platform() === "darwin" ? "macos-app" : "linux-app";
  const { log } = await runSuccessfully(workspace, project, "run", "-m", app);
  const greeting = /^Hello from Kotlin\/Native on .+$/m.exec(readFileSync(log, "utf8"));
  if (!greeting) throw new Error("The Kotlin/Native app was built but did not print its greeting");
  report(`the app printed "${greeting[0]}"`);
}

async function compareIncremental(launcher: string): Promise<void> {
  const { exitCode } = await runScript("compare-incremental.ts", launcher);
  if (exitCode !== 0) throw new Error(`The comparison failed with exit code ${exitCode}`);
}

function measure(task: "clean" | "edit" | "test"): Check {
  return async (launcher, report) => {
    const { exitCode, output } = await runScript("measure-builds.ts", launcher, task, "--files", kotlinFiles);
    if (output) report(output);
    if (exitCode !== 0) throw new Error(`The measurement failed with exit code ${exitCode}`);
  };
}

async function runSuccessfully(workspace: Workspace, project: string, ...command: string[]): Promise<KotlinRun> {
  const name = `kotlin ${command.join(" ")}`;
  const run = await workspace.run(name, command, project);
  const leftRunning = workspace.stopLeftRunning();
  const failure = workspace.reportFailure(run);
  if (failure) throw new Error(failure);
  if (leftRunning.length > 0) throw new Error(`${name} left ${leftRunning.length} processes running`);
  return run;
}

async function runScript(script: string, ...args: string[]): Promise<ScriptRun> {
  const child = Bun.spawn(["bun", join(import.meta.dir, "../benchmark", script), ...args], {
    env: withoutJvm,
    stdio: ["ignore", "pipe", "inherit"],
  });
  atExit(() => child.kill());
  let output = "";
  for await (const text of child.stdout.pipeThrough(new TextDecoderStream())) {
    process.stdout.write(text);
    output += text;
  }
  return { exitCode: await child.exited, output: output.trim() };
}
