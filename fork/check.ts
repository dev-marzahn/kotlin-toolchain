import { $ } from "bun";
import { join } from "node:path";
import { modules } from "../project.yaml";
import { planCheck, planEveryTest } from "./check-plan";
import { parseCommandLine } from "./commandLine";
import { slowTestClasses } from "./slow-tests";

const usage = `Usage: bun fork/check.ts [--every-test]

  --every-test  Check every module, with the slow test classes that a check of a change leaves out`;

const repositoryRoot = join(import.meta.dir, "..");
const matchNoWholeClassAndSkipTestsMissingInAModule = "--include-classes=?";
$.cwd(repositoryRoot);

const { values: options } = parseCommandLine(usage, { options: { "every-test": { type: "boolean" } } });
const { scriptTests, testedModules, leftOutClasses, keptTests } = options["every-test"]
  ? planEveryTest(modules)
  : planCheck(await filesChangedSince(await baseCommit()), modules, slowTestClasses);

for (const name of leftOutClasses) console.log(`Left out: ${name}`);
if (scriptTests.length > 0) await run("The tests of the scripts", ["bun", "test", ...scriptTests]);
if (testedModules.length > 0) {
  await run("The build", ["./kotlin", "build"]);
  await run("The fast tests", [
    "./kotlin",
    "test",
    "--exclude-tag=slow",
    ...leftOutClasses.map((name) => `--exclude-classes=${name}`),
    ...testedModules.map((module) => `--include-module=${module}`),
  ]);
}
if (keptTests.tests.length > 0) {
  await run("The kept tests of the left out classes", [
    "./kotlin",
    "test",
    matchNoWholeClassAndSkipTestsMissingInAModule,
    ...keptTests.modules.map((module) => `--include-module=${module}`),
    ...keptTests.tests.map((test) => `--include-test=${test}`),
  ]);
}
console.log("Check passed");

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
