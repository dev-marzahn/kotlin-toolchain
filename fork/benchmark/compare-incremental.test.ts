import { expect, test } from "bun:test";
import { readdirSync, readFileSync } from "node:fs";
import { fakeToolchains, keptLogs, longLog, Sandbox } from "./fakeKotlin";

async function compare(toolchain: string, ...args: string[]) {
  using sandbox = new Sandbox();
  return await sandbox.run("compare-incremental.ts", toolchain, ...args);
}

test("a toolchain that recompiles every change passes", async () => {
  const run = await compare(fakeToolchains.correct);
  expect(run.stderr).toBe("");
  expect(run.exitCode).toBe(0);
});

test("stale and missing output is named with its edit", async () => {
  const run = await compare(fakeToolchains.neverRecompiles);
  expect(run.exitCode).toBe(1);
  expect(run.stdout).toMatch(/^function body: .*\n  different: .*ServingsLabel\.kt$/m);
  expect(run.stdout).toMatch(/^new file: .*\n(  different: .*\n)*  missing: .*ExactAmounts\.kt$/m);
});

test.each(["losesDexAfterAnEdit", "losesEverythingAfterAnEdit"] as const)(
  "lost output is named as missing and the other edits still run: %s",
  async (toolchain) => {
    const run = await compare(fakeToolchains[toolchain]);
    expect(run.exitCode).toBe(1);
    expect(run.stdout).toMatch(/^function body: .*\n(  .*\n)*  missing: .*app\.dex\.zip$/m);
    expect(run.stdout).toMatch(/^Koin module: .*\n(  .*\n)*  missing: .*app\.dex\.zip$/m);
  },
);

test("a clean build without compiled output is named with its edit", async () => {
  const run = await compare(fakeToolchains.compilesNothingAgain);
  expect(run.exitCode).toBe(1);
  expect(run.stdout).toMatch(/^function body: the clean build left no compiled output in /m);
  expect(run.stdout).toMatch(/^Koin module: the clean build left no compiled output in /m);
});

test("output of a deleted file is named as left over", async () => {
  const run = await compare(fakeToolchains.neverDeletes);
  expect(run.exitCode).toBe(1);
  expect(run.stdout).toMatch(/^deleted file: .*\n  left over: .*ExactAmounts\.kt$/m);
});

test("a build that fails after an edit is named with its output", async () => {
  const run = await compare(fakeToolchains.failsAfterAnEdit);
  expect(run.exitCode).toBe(1);
  expect(run.stdout).toMatch(/^function body: the incremental build failed with exit code 3\nCompilation broke$/m);
});

test("the whole log of every failed build outlives the comparison", async () => {
  using sandbox = new Sandbox();
  const run = await sandbox.run("compare-incremental.ts", fakeToolchains.failsWithALongLogAfterAnEdit);
  const logs = keptLogs(run.stdout);
  expect(logs.length).toBeGreaterThan(1);
  expect(new Set(logs).size).toBe(logs.length);
  for (const log of logs) expect(readFileSync(log, "utf8")).toBe(longLog);
});

test("a failing first build ends the comparison", async () => {
  const run = await compare(fakeToolchains.alwaysFails);
  expect(run.exitCode).toBe(1);
  expect(run.stderr).toContain("The first build failed with exit code 3\nCompilation broke");
});

test("a first build without compiled output fails and leaves no files", async () => {
  using sandbox = new Sandbox();
  const run = await sandbox.run("compare-incremental.ts", fakeToolchains.compilesNothing);
  expect(run.exitCode).toBe(1);
  expect(run.stderr).toStartWith("The first build left no compiled output in ");
  expect(readdirSync(sandbox.temporaryDirectory)).toEqual([]);
});

test("an unknown option is refused", async () => {
  const run = await compare(fakeToolchains.correct, "--quick");
  expect(run.exitCode).toBe(2);
  expect(run.stderr).toStartWith("Unknown option '--quick'");
});
