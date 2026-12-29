import { expect, test } from "bun:test";
import { readdirSync } from "node:fs";
import { fakeToolchains, Sandbox } from "./fakeKotlin";

async function measure(toolchain: string, ...args: string[]) {
  using sandbox = new Sandbox();
  return await sandbox.run("measure-builds.ts", toolchain, ...args);
}

function processesInGroup(group: number): string[] {
  const processes = Bun.spawnSync(["ps", "-axo", "pgid=,stat=,pid=,command="]).stdout.toString().trimEnd().split("\n");
  return processes.filter((line) => {
    const [processGroup, state] = line.trim().split(/\s+/);
    return Number(processGroup) === group && !state.startsWith("Z");
  });
}

test("each number of copies gets a line", async () => {
  const run = await measure(fakeToolchains.correct, "edit", "--copies", "1,2");
  expect(run.exitCode).toBe(0);
  expect(run.stdout).toMatch(/^1 at once: .* 0 failed, 0 left running/m);
  expect(run.stdout).toMatch(/^2 at once: .* 0 failed, 0 left running/m);
});

test("a process that outlives its build is counted", async () => {
  const run = await measure(fakeToolchains.leavesAProcess, "clean");
  expect(run.stdout).toMatch(/^1 at once: .* 1 left running/m);
});

test("failed builds are counted and shown", async () => {
  const failsWhenMeasured = `[ -e warm ] && echo "Compilation broke" && exit 3\ntouch warm`;
  const run = await measure(failsWhenMeasured, "clean", "--copies", "2");
  expect(run.exitCode).toBe(1);
  expect(run.stdout).toMatch(/^2 at once: .* 2 failed/m);
  expect(run.stderr).toStartWith("A measured build failed with exit code 3\nCompilation broke");
});

test("a failed first build is told apart from a measured one", async () => {
  const run = await measure(fakeToolchains.alwaysFails, "clean");
  expect(run.exitCode).toBe(1);
  expect(run.stdout).toBe("");
  expect(run.stderr).toStartWith("The first build failed with exit code 3\nCompilation broke");
});

test("low memory ends the first build and the benchmark", async () => {
  const run = await measure(fakeToolchains.neverEnds, "clean", "--copies", "3", "--min-free", "101");
  expect(run.exitCode).toBe(1);
  expect(run.stdout).toBe("");
  expect(run.stderr).toContain("free memory");
});

test("low memory in a measured build ends the benchmark after its line", async () => {
  using sandbox = new Sandbox({ preload: ["fakeFreeMemory.ts"] });
  const run = await sandbox.run("measure-builds.ts", fakeToolchains.runsLowWhenMeasured, "clean", "--copies", "1,2");
  expect(run.exitCode).toBe(1);
  expect(run.stdout).toMatch(/^1 at once: .* 1 failed, 0 left running.*\n$/);
  expect(run.stderr).toStartWith("Stopped: less than 12% of free memory was left");
});

test("an interrupted run leaves no process and no files", async () => {
  using sandbox = new Sandbox();
  const child = sandbox.start("measure-builds.ts", fakeToolchains.keepsForking, "clean");
  const build = await sandbox.startedBuild(child);
  child.kill("SIGINT");
  expect(await child.exited).toBe(130);
  expect(processesInGroup(build)).toEqual([]);
  expect(readdirSync(sandbox.temporaryDirectory)).toEqual([]);
});

test.each([
  { args: ["clean", "--files", "3"], message: "--files takes at least " },
  { args: ["clean", "--quick"], message: "Unknown option '--quick'" },
  { args: ["toString"], message: "Usage: " },
])("wrong arguments are refused: $args", async ({ args, message }) => {
  const run = await measure(fakeToolchains.correct, ...args);
  expect(run.exitCode).toBe(2);
  expect(run.stderr).toStartWith(message);
});
