import { appendFileSync, statfsSync } from "node:fs";
import { exitWith, findLauncher, parseCommandLine, positiveNumber } from "../benchmark/commandLine";
import { checks } from "./checks";
import { buildDistribution, builtLauncher, missingExecutables } from "./distribution";
import { runTestClass } from "./integrationTests";
import { describeMachine } from "./machine";
import type { Report } from "./report";
import { chooseTestClasses } from "./testClasses";
import { TimeLimit } from "./timeLimit";

const usage = `Usage: bun fork/native/build-and-check.ts [<option>...] [<check>...]

Builds the distribution with the native executables and runs every check with
it, or only the given ones. A check fails when a build needs the JVM.
Then runs the chosen test classes of amper-cli-test and amper-wrapper-test with
the same distribution, one after the other. It runs none unless an option
chooses them. A class is reported as skipped when this machine can run none of
its tests.
Exits with 1 when the build, a check or a test fails, or when a test class is
left out because the time is up. A failure doesn't stop the checks and test
classes after it, unless it is the build's.
The build needs GRAALVM_HOME, the checks an Android SDK.

  --launcher <kotlin>  check the distribution of this launcher, build none and
                       run no test classes
  --test-classes <classes>
                       run these test classes, separated by spaces or commas,
                       with or without their package
  --tests-changed-since <commit>
                       run the test classes in files added or changed since this
                       commit
  --end-after <minutes>
                       when the script has run this long, stop the build or the
                       test class that is running and start no other test class

  glibc                name the glibc version the executables need (only on Linux)
  apps                 build the desktop and the Android app and run their tests
  kotlin-native        build a Kotlin/Native app for this machine and run it
  incremental          compare the output of incremental and clean builds
  clean                measure a clean build of 900 Kotlin files
  edit                 measure a build after an edit of one function body
  test                 measure a run of the tests`;

type Result = "passed" | "failed" | "skipped" | "not run";

const { values: options, positionals } = parseCommandLine(usage, {
  allowPositionals: true,
  options: {
    launcher: { type: "string" },
    "test-classes": { type: "string", default: "" },
    "tests-changed-since": { type: "string" },
    "end-after": { type: "string" },
  },
});
const unknown = positionals.filter((name) => !checks.has(name));
if (unknown.length > 0) exitWith(`There is no check ${unknown.join(" and no check ")}\n\n${usage}`);
const selected = [...checks].filter(([name]) => positionals.length === 0 || positionals.includes(name));

const namedTestClasses = options["test-classes"].split(/[\s,]+/).filter((name) => name !== "");
const testClasses = await chooseTestClasses(namedTestClasses, options["tests-changed-since"]);
if (options.launcher !== undefined && testClasses.length > 0) {
  exitWith("The test classes need the distribution that this script builds, so they don't run with --launcher");
}
const endAfter = options["end-after"];
const timeLimit = new TimeLimit(endAfter === undefined ? Infinity : positiveNumber("--end-after", endAfter));

const summary: string[] = [];
let exitCode = 0;
addToSummary(describeMachine());
addToSummary(`chosen test classes: ${testClasses.map(({ name }) => name).join(", ") || "none"}`);

const launcher = options.launcher === undefined ? await buildLauncher() : findNativeLauncher(options.launcher);
for (const [name, check] of selected) {
  if (launcher) await run(name, (report) => check(launcher, report));
  else summarize(name, "not run", []);
}
for (const testClass of testClasses) {
  if (!launcher) summarize(testClass.name, "not run", []);
  else if (timeLimit.isReached()) summarize(testClass.name, "not run", ["no time left"]);
  else await run(testClass.name, (report) => runTestClass(testClass, timeLimit, report));
}
console.log(`\n${summary.join("\n")}`);
process.exit(exitCode);

async function buildLauncher(): Promise<string | undefined> {
  const result = await run("build", (report) => buildDistribution(timeLimit, report));
  return result === "passed" ? builtLauncher : undefined;
}

function findNativeLauncher(path: string): string {
  const launcher = findLauncher(path);
  const missing = missingExecutables(launcher);
  return missing.length === 0 ? launcher : exitWith(`The distribution has no ${missing.join(" and no ")}`);
}

async function run(step: string, action: (report: Report) => Promise<Result | void>): Promise<Result> {
  console.log(`\n${step}`);
  const started = performance.now();
  let result: Result;
  const details: string[] = [];
  try {
    result = (await action((detail) => details.push(detail))) ?? "passed";
  } catch (error) {
    console.error(error instanceof Error ? error.message : error);
    result = "failed";
  }
  const seconds = Math.round((performance.now() - started) / 1000);
  summarize(step, result, [`${seconds} s`, ...details, `${freeDiskGigabytes()} GB of disk free`]);
  return result;
}

function summarize(step: string, result: Result, details: string[]): void {
  if (result === "failed" || result === "not run") exitCode = 1;
  addToSummary([`${step} ${result}`, ...details].join(", "));
}

function addToSummary(line: string): void {
  summary.push(line);
  const jobSummary = process.env.GITHUB_STEP_SUMMARY;
  if (jobSummary) appendFileSync(jobSummary, `- ${line}\n`);
}

function freeDiskGigabytes(): number {
  const { bavail, bsize } = statfsSync(import.meta.dir);
  return Math.round((bavail * bsize) / 1024 ** 3);
}
