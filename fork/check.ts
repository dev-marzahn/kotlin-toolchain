import { $ } from "bun";
import { join } from "node:path";
import { modules } from "../project.yaml";
import { planCheck, planEveryTest } from "./check-plan";
import { exitWith, parseCommandLine, positiveNumber } from "./commandLine";
import { slowTestClasses } from "./slow-tests";

const usage = `Usage: bun fork/check.ts [--every-test | --changed-modules <n>] [--only build|tests]

  --every-test           Check every module, with the slow test classes that a check of a change leaves out
  --changed-modules <n>  Test at most n of the changed modules, those with the most changed files
  --only build           Run the first part of the check: the tests of the scripts and the build
  --only tests           Run the second part: the Kotlin tests, with the compilation that they need`;

const repositoryRoot = join(import.meta.dir, "..");
const matchNoWholeClassAndSkipTestsMissingInAModule = "--include-classes=?";
$.cwd(repositoryRoot);

const { values: options } = parseCommandLine(usage, {
  options: { "every-test": { type: "boolean" }, "changed-modules": { type: "string" }, only: { type: "string" } },
});
const { "changed-modules": limit } = options;
if (options["every-test"] && limit !== undefined) {
  exitWith(`--every-test and --changed-modules don't go together\n\n${usage}`);
}
const partsToRun = selectParts(options.only);
const changedModuleLimit = limit === undefined ? Infinity : positiveNumber("--changed-modules", limit);
const plan = options["every-test"]
  ? planEveryTest(modules)
  : planCheck(await filesChangedSince(await baseCommit()), modules, slowTestClasses, changedModuleLimit);
for (const runPart of partsToRun) await runPart();
console.log("Check passed");

function selectParts(only: string | undefined): (() => Promise<void>)[] {
  switch (only) {
    case undefined:
      return [build, test];
    case "build":
      return [build];
    case "tests":
      return [test];
    default:
      return exitWith(`--only takes build or tests, not ${only}\n\n${usage}`);
  }
}

async function build(): Promise<void> {
  if (plan.scriptTests.length > 0) await run("The tests of the scripts", ["bun", "test", ...plan.scriptTests]);
  if (plan.builtModules.length > 0) {
    await run("The build", ["./kotlin", "build", ...plan.builtModules.map((module) => `--module=${module}`)]);
  }
}

async function test(): Promise<void> {
  for (const name of plan.leftOutModules) console.log(`Left out: every test of ${name}`);
  for (const name of plan.leftOutClasses) console.log(`Left out: ${name}`);
  if (plan.testedModules.length > 0) {
    await run("The fast tests", [
      "./kotlin",
      "test",
      "--exclude-tag=slow",
      ...[...plan.leftOutClasses, ...plan.compiledOnly.classes].map((name) => `--exclude-classes=${name}`),
      ...[...plan.testedModules, ...plan.compiledOnly.modules].map((module) => `--include-module=${module}`),
    ]);
  }
  if (plan.keptTests.tests.length > 0) {
    await run("The kept tests of the left out classes", [
      "./kotlin",
      "test",
      matchNoWholeClassAndSkipTestsMissingInAModule,
      ...plan.keptTests.modules.map((module) => `--include-module=${module}`),
      ...plan.keptTests.tests.map((name) => `--include-test=${name}`),
    ]);
  }
}

async function baseCommit(): Promise<string> {
  return process.env.BASE_SHA || (await $`git merge-base HEAD origin/no-gradle`.text()).trim();
}

async function filesChangedSince(base: string): Promise<string[]> {
  const [tracked, untracked] = await Promise.all([
    $`git diff --name-only --no-renames -z ${base} --`.text(),
    $`git ls-files --others --exclude-standard -z`.text(),
  ]);
  return (tracked + untracked).split("\0").filter((file) => file !== "");
}

async function run(step: string, command: string[]): Promise<void> {
  console.log(`\n${step}: ${command.join(" ")}`);
  const exitCode = await Bun.spawn(command, { cwd: repositoryRoot, stdio: ["ignore", "inherit", "inherit"] }).exited;
  if (exitCode === 0) return;
  console.error(`\n${step} failed with exit code ${exitCode}`);
  process.exit(1);
}
