import { expect, setDefaultTimeout, test } from "bun:test";
import { readFileSync } from "node:fs";
import { fakeToolchains, Sandbox } from "../benchmark/fakeKotlin";
import { FakeRepository, testCases } from "./fakeRepository";

setDefaultTimeout(30_000);

const build = "do buildNativeDistribution";
const testRun = (name: string, module = "amper-cli-test") =>
  `test --include-module=${module} --include-classes=org.example.${name}`;

test("the test classes that a commit adds or changes run after one build of the executables", async () => {
  using sandbox = new Sandbox();
  const repository = new FakeRepository(sandbox);
  for (const name of ["ChangedTest", "DeletedTest", "UntouchedTest"]) repository.addTestClass(name);
  repository.commit();
  repository.changeTestClass("ChangedTest");
  repository.deleteTestClass("DeletedTest");
  repository.addTestClass("NewTest", { module: "amper-wrapper-test" });
  repository.addSupportFile("SomeTestBase", "abstract class SomeTestBase {\n    @Test\n    fun inherited() {}\n}\n");
  repository.addSupportFile("helpers", "class Helper {\n    fun help() {}\n}\n");
  repository.commit();
  const run = await repository.buildAndCheck("--tests-changed-since", "HEAD^1");
  expect(run.exitCode).toBe(0);
  expect(repository.invocations()).toEqual([build, testRun("ChangedTest"), testRun("NewTest", "amper-wrapper-test")]);
  expect(run.summary).toEqual([
    expect.stringMatching(/^build passed, /),
    expect.stringMatching(/^kotlin-native passed, /),
    expect.stringMatching(/^ChangedTest passed, .* 1 passed, 0 failed, 0 skipped, /),
    expect.stringMatching(/^NewTest passed, /),
  ]);
});

test("a failed check and a failed test each fail the run by name, and the next test class still runs", async () => {
  using sandbox = new Sandbox();
  const repository = new FakeRepository(sandbox, "exit 1");
  repository.addTestClass("BrokenTest", { report: testCases.passes + testCases.fails });
  repository.addTestClass("WorkingTest");
  const run = await repository.buildAndCheck("--test-classes", "WorkingTest org.example.BrokenTest");
  expect(run.exitCode).toBe(1);
  expect(run.summary).toEqual([
    expect.stringMatching(/^build passed, /),
    expect.stringMatching(/^kotlin-native failed, /),
    expect.stringMatching(/^BrokenTest failed, .* 1 passed, 1 failed, 0 skipped, failed: handles "quotes"\(\), /),
    expect.stringMatching(/^WorkingTest passed, /),
  ]);
});

test("a test class is only skipped, not passed, when none of its tests ran", async () => {
  using sandbox = new Sandbox();
  const repository = new FakeRepository(sandbox);
  repository.addTestClass("MacTest", { report: testCases.isSkipped });
  repository.addTestClass("PartlyMacTest", { report: testCases.isSkipped + testCases.passes });
  const run = await repository.buildAndCheck("--test-classes", "MacTest PartlyMacTest");
  expect(run.exitCode).toBe(0);
  expect(run.summary.slice(2)).toEqual([
    expect.stringMatching(/^MacTest skipped, .* 0 passed, 0 failed, 1 skipped, /),
    expect.stringMatching(/^PartlyMacTest passed, .* 1 passed, 0 failed, 1 skipped, /),
  ]);
});

test("a test run that ends before its tests fails, and is not given the results of the run before", async () => {
  using sandbox = new Sandbox();
  const repository = new FakeRepository(sandbox);
  repository.addTestClass("FirstTest");
  repository.addTestClass("SecondTest", { script: "exit 1" });
  const run = await repository.buildAndCheck("--test-classes", "FirstTest,SecondTest");
  expect(run.exitCode).toBe(1);
  expect(run.stderr).toContain("The test run failed with exit code 1");
  expect(run.summary.at(-1)).toMatch(/^SecondTest failed, .* 0 passed, 0 failed, 0 skipped, /);
});

test("when the time is up, the running test class is stopped and the next ones are left out by name", async () => {
  using sandbox = new Sandbox({ preload: ["../native/fakeClock.ts"] });
  const repository = new FakeRepository(sandbox);
  repository.addTestClass("EndlessTest", { script: `touch "$TMPDIR/../time-is-up"; sleep 60` });
  repository.addTestClass("LaterTest");
  const run = await repository.buildAndCheck("--test-classes", "EndlessTest LaterTest", "--end-after", "105");
  expect(run.exitCode).toBe(1);
  expect(repository.invocations()).toEqual([build, testRun("EndlessTest")]);
  expect(run.summary.slice(2)).toEqual([
    expect.stringMatching(/^EndlessTest failed, .* stopped after 105 minutes of the whole run, /),
    "LaterTest not run, no time left",
  ]);
});

test("a run that is killed during a check leaves the results so far and the chosen test classes", async () => {
  using sandbox = new Sandbox();
  const repository = new FakeRepository(sandbox, fakeToolchains.keepsForking);
  repository.addTestClass("FirstTest");
  repository.addTestClass("SecondTest");
  const run = repository.startBuildAndCheck("--test-classes", "FirstTest SecondTest");
  await sandbox.startedBuild(run);
  run.interrupt();
  await run.finished;
  expect(readFileSync(sandbox.jobSummary, "utf8").trimEnd().split("\n").slice(1)).toEqual([
    "- chosen test classes: FirstTest, SecondTest",
    expect.stringMatching(/^- build passed, /),
  ]);
});

test("a test class that does not exist is refused before the build", async () => {
  using sandbox = new Sandbox();
  const repository = new FakeRepository(sandbox);
  repository.addTestClass("SomeTest");
  const run = await repository.buildAndCheck("--test-classes", "SomeTest MisspelledTest");
  expect(run.exitCode).toBe(2);
  expect(run.stdout).toBe("");
  expect(run.stderr).toContain("There is no test class MisspelledTest");
});
