import { expect, test } from "bun:test";
import { chmodSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname } from "node:path";
import { fakeToolchains, Sandbox } from "../benchmark/fakeKotlin";
import { executablesOf } from "./distribution";

const greets = `[ "$1" = run ] && echo "Hello from Kotlin/Native on a machine"`;
const refusesTheJvmForTheApps = `
[ "$1" = build ] && [ "\${KOTLIN_CLI_RUNTIME:-}" = native ] && echo "The JVM is needed: a reason" && exit 1
${greets}
exit 0
`;
const leavesAProcessAfterTheTests = `
[ "$1" = test ] && sleep 60 &
${greets}
exit 0
`;
const failsTheTests = `[ "$1" = test ] && echo "A test failed" && exit 1\nexit 0`;

function addExecutables(launcher: string): void {
  for (const executable of executablesOf(launcher)) {
    mkdirSync(dirname(executable), { recursive: true });
    writeFileSync(executable, "");
    chmodSync(executable, 0o755);
  }
}

async function runChecks(toolchain: string, ...checks: string[]) {
  using sandbox = new Sandbox();
  const launcher = sandbox.install(toolchain);
  addExecutables(launcher);
  const run = await sandbox.startScript("../native/build-and-check.ts", "--launcher", launcher, ...checks).finished;
  return { ...run, jobSummary: readFileSync(sandbox.jobSummary, "utf8") };
}

test("a check that needs the JVM fails with the reason, and the next check still runs", async () => {
  const run = await runChecks(refusesTheJvmForTheApps, "apps", "kotlin-native");
  expect(run.exitCode).toBe(1);
  expect(run.stderr).toContain("The JVM is needed: a reason");
  expect(run.stdout).toMatch(/^apps failed, .*\nkotlin-native passed, /m);
});

test("a process left running fails its check by name, and not the next check", async () => {
  const run = await runChecks(leavesAProcessAfterTheTests, "apps", "kotlin-native");
  expect(run.exitCode).toBe(1);
  expect(run.stderr).toMatch(/^Left running: \d+ sleep 60$/m);
  expect(run.stdout).toMatch(/^apps failed, .*\nkotlin-native passed, /m);
});

test("a failed test run is not reported as a failed build", async () => {
  const run = await runChecks(failsTheTests, "apps");
  expect(run.exitCode).toBe(1);
  expect(run.stderr).toStartWith("kotlin test failed with exit code 1\nA test failed\n");
});

test("the job summary shows the time and the memory of a measured build", async () => {
  const run = await runChecks("exit 0", "edit");
  expect(run.exitCode).toBe(0);
  expect(run.jobSummary).toMatch(/^- edit passed, .* s in total, .* peak .* GB/m);
});

test("the job summary shows the time and the memory of a build that left a process running", async () => {
  const run = await runChecks(fakeToolchains.leavesAProcess, "edit");
  expect(run.exitCode).toBe(1);
  expect(run.jobSummary).toMatch(/^- edit failed, .* s in total, .* peak .* GB, .* 1 left running/m);
});

test("a distribution that would run on the JVM is refused", async () => {
  using sandbox = new Sandbox();
  const launcher = sandbox.install("exit 0");
  const run = await sandbox.startScript("../native/build-and-check.ts", "--launcher", launcher, "edit").finished;
  expect(run.exitCode).toBe(2);
  expect(run.stderr).toContain("The distribution has no ");
});
