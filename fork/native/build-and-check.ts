import { appendFileSync, statfsSync } from "node:fs";
import { exitWith, findLauncher, parseCommandLine } from "../benchmark/commandLine";
import { checks } from "./checks";
import { buildDistribution, builtLauncher, missingExecutables } from "./distribution";
import { describeMachine } from "./machine";
import type { Report } from "./report";

const usage = `Usage: bun fork/native/build-and-check.ts [--launcher <kotlin>] [<check>...]

Builds the distribution with the native executables and runs every check with
it, or only the given ones. A check fails when a build needs the JVM.
Exits with 1 when the build or a check fails. The other checks run anyway.
The build needs GRAALVM_HOME, the checks an Android SDK.

  --launcher <kotlin>  check the distribution of this launcher, build none

  glibc                name the glibc version the executables need (only on Linux)
  apps                 build the desktop and the Android app and run their tests
  kotlin-native        build a Kotlin/Native app for this machine and run it
  incremental          compare the output of incremental and clean builds
  clean                measure a clean build of 900 Kotlin files
  edit                 measure a build after an edit of one function body
  test                 measure a run of the tests`;

type Result = "passed" | "failed" | "not run";

const { values: options, positionals } = parseCommandLine(usage, {
  allowPositionals: true,
  options: { launcher: { type: "string" } },
});
const unknown = positionals.filter((name) => !checks.has(name));
if (unknown.length > 0) exitWith(`There is no check ${unknown.join(" and no check ")}\n\n${usage}`);
const selected = [...checks].filter(([name]) => positionals.length === 0 || positionals.includes(name));

const summary = [describeMachine()];
let allPassed = true;

const launcher = options.launcher === undefined ? await buildLauncher() : findNativeLauncher(options.launcher);
for (const [name, check] of selected) {
  if (launcher) await run(name, (report) => check(launcher, report));
  else summarize(name, "not run", []);
}
printSummary();
process.exit(allPassed ? 0 : 1);

async function buildLauncher(): Promise<string | undefined> {
  return (await run("build", buildDistribution)) === "passed" ? builtLauncher : undefined;
}

function findNativeLauncher(path: string): string {
  const launcher = findLauncher(path);
  const missing = missingExecutables(launcher);
  return missing.length === 0 ? launcher : exitWith(`The distribution has no ${missing.join(" and no ")}`);
}

async function run(step: string, action: (report: Report) => Promise<void>): Promise<Result> {
  console.log(`\n${step}`);
  const started = performance.now();
  let result: Result = "passed";
  const details: string[] = [];
  try {
    await action((detail) => details.push(detail));
  } catch (error) {
    console.error(error instanceof Error ? error.message : error);
    result = "failed";
  }
  const seconds = Math.round((performance.now() - started) / 1000);
  summarize(step, result, [`${seconds} s`, ...details, `${freeDiskGigabytes()} GB of disk free`]);
  return result;
}

function summarize(step: string, result: Result, details: string[]): void {
  allPassed &&= result === "passed";
  summary.push([`${step} ${result}`, ...details].join(", "));
}

function freeDiskGigabytes(): number {
  const { bavail, bsize } = statfsSync(import.meta.dir);
  return Math.round((bavail * bsize) / 1024 ** 3);
}

function printSummary(): void {
  console.log(`\n${summary.join("\n")}`);
  const jobSummary = process.env.GITHUB_STEP_SUMMARY;
  if (jobSummary) appendFileSync(jobSummary, summary.map((line) => `- ${line}\n`).join(""));
}
