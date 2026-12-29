import { expect, test } from "bun:test";
import { planCheck } from "./check-plan";

const modulePaths = [
  "repository-restrictions",
  "sources/amper-cli",
  "sources/core",
  "sources/core/core-resources",
  "sources/test-integration/amper-cli-test",
];
const everyFastModule = ["repository-restrictions", "amper-cli", "core", "core-resources"];

test("a change to Markdown only checks nothing", () => {
  const plan = planCheck(["README.md", "sources/core/README.md", "fork/notes.md"], modulePaths);
  expect(plan).toEqual({ testsScripts: false, testedModules: [] });
});

test("the modules that hold a changed file are tested, and the repository's rules with them", () => {
  const { testedModules } = planCheck(["sources/core/src/A.kt", "sources/core/src/B.kt", "README.md"], modulePaths);
  expect(testedModules).toEqual(["repository-restrictions", "core"]);
});

test("a file in a nested module belongs to the nested module alone", () => {
  const { testedModules } = planCheck(["sources/core/core-resources/module.yaml"], modulePaths);
  expect(testedModules).toEqual(["repository-restrictions", "core-resources"]);
});

test.each([
  "libs.versions.toml",
  "project.yaml",
  "sources/common.module-template.yaml",
  "sources/a-deleted-module/src/A.kt",
])("a change to %s, which no module holds, tests every module but the integration tests", (file) => {
  expect(planCheck([file], modulePaths).testedModules).toEqual(everyFastModule);
});

test.each([
  "sources/test-integration/amper-cli-test/test/A.kt",
  "sources/test-integration/test-projects/app/module.yaml",
  "examples/app/module.yaml",
])("a change to %s, which no fast test reads, checks the repository's rules only", (file) => {
  expect(planCheck([file], modulePaths).testedModules).toEqual(["repository-restrictions"]);
});

test("a change to a script under fork/ runs the scripts' tests", () => {
  expect(planCheck(["fork/check.ts"], modulePaths).testsScripts).toBe(true);
  expect(planCheck(["sources/core/src/A.kt"], modulePaths).testsScripts).toBe(false);
});
