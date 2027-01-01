import { basename } from "node:path";
import type { SlowTestClass } from "./slow-tests";

export type CheckPlan = {
  scriptTests: string[];
  builtModules: string[];
  testedModules: string[];
  compiledOnly: { modules: string[]; classes: string[] };
  leftOutModules: string[];
  leftOutClasses: string[];
  keptTests: { modules: string[]; tests: string[] };
};

const scriptsFolder = "fork/";
const everyScriptTest = "./fork";
const testsOfTheLists = ["./fork/slow-tests.test.ts", "./fork/last-modules.test.ts"];
const integrationTestsFolder = "sources/test-integration/";
const rulesModule = "repository-restrictions";
const cliModule = "sources/amper-cli";
const modulesAlwaysTested = [rulesModule, cliModule];
export const dependentsCompiledLast = [
  { modulePath: `${integrationTestsFolder}amper-backend-test`, everyClass: "org.jetbrains.amper.backend.test.*" },
];
export const modulesCompiledLast = [cliModule, ...dependentsCompiledLast.map(({ modulePath }) => modulePath)];
const readersOfRootFiles = new Map([["libs.versions.toml", "build-sources/amper-distribution"]]);

export function planEveryTest(modulePaths: string[]): CheckPlan {
  return {
    scriptTests: [everyScriptTest],
    builtModules: moduleNames(modulePaths),
    testedModules: moduleNames(modulePaths.filter((path) => !isIntegrationTest(path))),
    compiledOnly: { modules: [], classes: [] },
    leftOutModules: [],
    leftOutClasses: [],
    keptTests: testsToKeep([]),
  };
}

export function planCheck(
  changedFiles: string[],
  modulePaths: string[],
  slowTestClasses: SlowTestClass[],
  changedModuleLimit: number,
): CheckPlan {
  const checkedFiles = changedFiles.filter((file) => !file.endsWith(".md"));
  if (checkedFiles.length === 0) {
    return {
      scriptTests: [],
      builtModules: [],
      testedModules: [],
      compiledOnly: { modules: [], classes: [] },
      leftOutModules: [],
      leftOutClasses: [],
      keptTests: testsToKeep([]),
    };
  }

  const changedModules = modulesByChangedFiles(checkedFiles, modulePaths);
  const furtherModules = changedModules.filter((path) => !isIntegrationTest(path) && !modulesAlwaysTested.includes(path));
  const testedPaths = [...modulesAlwaysTested, ...furtherModules.slice(0, changedModuleLimit)];
  const compiledOnly = dependentsCompiledLast.filter(({ modulePath }) => !testedPaths.includes(modulePath));
  const classesOf = (paths: string[]) => slowTestClasses.filter(({ modulePath }) => paths.includes(modulePath));
  return {
    scriptTests: checkedFiles.some((file) => file.startsWith(scriptsFolder)) ? [everyScriptTest] : testsOfTheLists,
    builtModules: moduleNames(modulePaths.filter((path) => !modulesCompiledLast.includes(path))),
    testedModules: moduleNames(testedPaths),
    compiledOnly: {
      modules: moduleNames(compiledOnly.map(({ modulePath }) => modulePath)),
      classes: compiledOnly.map(({ everyClass }) => everyClass),
    },
    leftOutModules: moduleNames(changedModules.filter((path) => !testedPaths.includes(path))),
    leftOutClasses: classesOf(testedPaths).map(({ name }) => name),
    keptTests: testsToKeep(classesOf(testedPaths.filter((path) => changedModules.includes(path)))),
  };
}

function testsToKeep(slowClasses: SlowTestClass[]): CheckPlan["keptTests"] {
  const classesWithKeptTests = slowClasses.filter(({ keptTests }) => keptTests.length > 0);
  return {
    modules: [...new Set(moduleNames(classesWithKeptTests.map(({ modulePath }) => modulePath)))],
    tests: classesWithKeptTests.flatMap(({ name, keptTests }) => keptTests.map((test) => `${name}.${test}`)),
  };
}

function moduleNames(modulePaths: string[]): string[] {
  return modulePaths.map((path) => basename(path));
}

function isIntegrationTest(modulePath: string): boolean {
  return modulePath.startsWith(integrationTestsFolder);
}

function modulesByChangedFiles(changedFiles: string[], modulePaths: string[]): string[] {
  const holders = changedFiles.flatMap((file) => moduleOf(file, modulePaths) ?? []);
  const filesPerModule = [...Map.groupBy(holders, (path) => path)];
  return filesPerModule.sort(([, a], [, b]) => b.length - a.length).map(([path]) => path);
}

function moduleOf(file: string, modulePaths: string[]): string | undefined {
  const holders = modulePaths.filter((path) => file.startsWith(`${path}/`));
  const innermost = holders.sort((a, b) => b.length - a.length).at(0);
  return innermost ?? readersOfRootFiles.get(file);
}
