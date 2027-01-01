import { $ } from "bun";
import { readChangedFiles } from "./changed-files";
import { exitWith, parseCommandLine, positiveNumber } from "./commandLine";
import { affectedTestClasses, areaOf } from "./integration/affected-tests";
import { costlyTests } from "./integration/costly-tests";
import { type IntegrationTestClass, readIntegrationTestClasses, repositoryRoot } from "./integration/test-classes";
import { affectedRuns, cheapRun, type TestRun } from "./integration/test-runs";

const usage = `Usage: bun fork/integration-tests.ts cheap
       bun fork/integration-tests.ts affected [--part <n>]

  cheap       Run every integration test but the costly ones, in under 5 minutes
  affected    Run the integration tests that your change can affect, costly ones included
  --part <n>  Run only this part, if the affected tests need more than 5 minutes together`;

$.cwd(repositoryRoot);

const { values: options, positionals } = parseCommandLine(usage, {
  options: { part: { type: "string" } },
  allowPositionals: true,
});
const everyClass = await readIntegrationTestClasses();
const run = await selectRun(positionals.join(" "), options.part);
if (run !== undefined) await start(run);

async function selectRun(command: string, part: string | undefined): Promise<TestRun | undefined> {
  if (command === "affected") return selectAffectedRun(part === undefined ? undefined : positiveNumber("--part", part));
  if (command === "cheap" && part === undefined) return selectCheapRun();
  return exitWith(usage);
}

function selectCheapRun(): TestRun {
  const run = cheapRun(everyClass, costlyTests);
  for (const test of run.leftOutTests) console.log(`Left out, costly: ${test}`);
  return run;
}

async function selectAffectedRun(part: number | undefined): Promise<TestRun | undefined> {
  const affected = affectedTestClasses(await readChangedFiles(), everyClass);
  printUnaffected(everyClass.filter((testClass) => !affected.includes(testClass)));
  const runs = affectedRuns(affected, everyClass, costlyTests);
  if (runs.length === 0) {
    console.log("The change affects no integration test");
    return undefined;
  }
  if (part === undefined && runs.length > 1) return exitWith(describeParts(runs));
  const run = runs[(part ?? 1) - 1] ?? exitWith(`The affected tests have only ${runs.length} parts, no part ${part}`);
  if (runs.length > 1) console.log(`\nPart ${part} of ${runs.length}. The other parts run the rest of the affected tests`);
  return run;
}

function printUnaffected(classes: IntegrationTestClass[]): void {
  for (const [area, left] of Map.groupBy(classes, areaOf)) {
    const names = left.map(({ name }) => name.split(".").at(-1));
    console.log(`Left out, not affected by the change: ${names.join(", ")} (${area})`);
  }
}

function describeParts(runs: TestRun[]): string {
  const minutes = Math.ceil(runs.reduce((sum, { seconds }) => sum + seconds, 0) / 60);
  const commands = runs.map(
    ({ seconds, classes }, index) =>
      `  bun fork/integration-tests.ts affected --part ${index + 1}    about ${seconds} s, ${classes.length} test classes`,
  );
  return `\nNo test ran: the affected tests need about ${minutes} minutes, more than 5. Run each part on its own:\n${commands.join("\n")}
The first also builds the native executables if the change affects them. To do that before, run ./kotlin do buildNativeDistribution`;
}

async function start({ classes, leftOutClasses, leftOutTests, seconds }: TestRun): Promise<void> {
  console.log(`\nRunning tests of ${classes.length} classes, about ${seconds} s`);
  const env = { ...process.env, KOTLIN_TOOLCHAIN_TESTS_LEFT_OUT: leftOutTests.join("\n") };
  const failedModules: string[] = [];
  for (const module of new Set(classes.map((testClass) => testClass.module))) {
    const excluded = leftOutClasses.filter((testClass) => testClass.module === module);
    const filters = excluded.flatMap(({ name }) => [`--exclude-classes=${name}`, `--exclude-classes=${name}/*`]);
    const command = ["./kotlin", "test", "-m", module, ...filters];
    const exitCode = await Bun.spawn(command, { cwd: repositoryRoot, env, stdio: ["ignore", "inherit", "inherit"] }).exited;
    if (exitCode !== 0) failedModules.push(module);
  }
  if (failedModules.length > 0) {
    console.error(`\nIntegration tests failed in ${failedModules.join(", ")}`);
    process.exit(1);
  }
  console.log("\nIntegration tests passed");
}
