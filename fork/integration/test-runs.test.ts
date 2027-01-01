import { expect, test } from "bun:test";
import type { IntegrationTestClass } from "./test-classes";
import { affectedRuns, cheapRun, secondsPerRun, type TestRun } from "./test-runs";

const app = testClass("com.example.AppTest", ["builds", "runs", "links"]);
const library = testClass("com.example.LibraryTest", ["publishes"]);
const costlyTests = { [app.name]: { links: [20] }, [library.name]: { publishes: [30] } };

function testClass(name: string, tests: string[], module = "amper-cli-test"): IntegrationTestClass {
  return { name, module, tests, file: `${name}.kt`, source: "", projects: [] };
}

function testsRunBy({ leftOutClasses, leftOutTests }: TestRun, every: IntegrationTestClass[]): string[] {
  const classes = every.filter(({ name }) => !leftOutClasses.some((leftOut) => leftOut.name === name));
  return everyTestOf(classes).filter((id) => !leftOutTests.includes(id));
}

function everyTestOf(classes: IntegrationTestClass[]): string[] {
  return classes.flatMap(({ name, tests }) => tests.map((test) => `${name}#${test}`));
}

test("the cheap run names every costly test that it leaves out, also of a class that has no other", () => {
  const run = cheapRun([app, library], costlyTests);
  expect(run.leftOutTests).toEqual(["com.example.AppTest#links", "com.example.LibraryTest#publishes"]);
  expect(testsRunBy(run, [app, library])).toEqual(["com.example.AppTest#builds", "com.example.AppTest#runs"]);
});

test("a test or class that the scripts don't know runs", () => {
  const grown = [testClass(library.name, [...library.tests, "signs"]), testClass("com.example.NewTest", ["starts"])];
  const newTests = ["com.example.LibraryTest#signs", "com.example.NewTest#starts"];
  expect(testsRunBy(cheapRun([library], costlyTests), grown)).toEqual(newTests);
  expect(testsRunBy(affectedRuns([library], [app, library], costlyTests)[0]!, grown)).toEqual(
    expect.arrayContaining(newTests),
  );
});

test("affected tests that fit into one run are not split, and the classes that the change can't affect are left out", () => {
  const runs = affectedRuns([app], [app, library], costlyTests);
  expect(runs).toHaveLength(1);
  expect(testsRunBy(runs[0]!, [app, library])).toEqual(everyTestOf([app]));
});

test("tests that don't fit into one run are split, and each runs once", () => {
  const names = Array.from({ length: 40 }, (_, index) => `test ${index}`);
  const large = testClass("com.example.LargeTest", [...names, "cheap"]);
  const classes = [large, app, library];
  const costly = { ...costlyTests, [large.name]: Object.fromEntries(names.map((name) => [name, [60]])) };
  const runs = affectedRuns(classes, classes, costly);
  expect(runs.length).toBeGreaterThan(1);
  for (const { seconds } of runs) expect(seconds).toBeLessThanOrEqual(secondsPerRun);
  expect(runs.flatMap((run) => testsRunBy(run, classes)).toSorted()).toEqual(everyTestOf(classes).toSorted());
});

test("the cases of a parameterized test run beside each other", () => {
  const [inCases] = affectedRuns([library], [library], { [library.name]: { publishes: [40, 40, 40, 40] } });
  const [inOneCase] = affectedRuns([library], [library], { [library.name]: { publishes: [160] } });
  expect(inCases!.seconds).toBeLessThan(inOneCase!.seconds);
});

test("tests that share the simulator run one after the other", () => {
  const costly = { [library.name]: { publishes: [40, 40, 40, 40] } };
  const simulator = testClass(library.name, library.tests, "amper-mobile-test");
  const [onSimulator] = affectedRuns([simulator], [simulator], costly);
  const [elsewhere] = affectedRuns([library], [library], costly);
  expect(onSimulator!.seconds).toBeGreaterThan(elsewhere!.seconds);
});
