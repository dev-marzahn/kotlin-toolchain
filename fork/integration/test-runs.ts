import type { CostlyTests } from "./costly-tests";
import type { IntegrationTestClass } from "./test-classes";

export type TestRun = {
  classes: IntegrationTestClass[];
  leftOutClasses: IntegrationTestClass[];
  leftOutTests: string[];
  seconds: number;
};

type Work = { testClass: IntegrationTestClass; tests: string[]; secondsOfCases: number[] };

const testsAtOnceInSlot = 5;
const secondsToStart = 45;
const secondsOfCheapTest = 2;
const modulesWithOneTestAtOnce = ["amper-mobile-test"];
export const secondsPerRun = 285;

export function cheapRun(everyClass: IntegrationTestClass[], costlyTests: CostlyTests): TestRun {
  return {
    classes: everyClass,
    leftOutClasses: [],
    leftOutTests: Object.entries(costlyTests).flatMap(([name, secondsByTest]) => idsOf(name, Object.keys(secondsByTest))),
    seconds: secondsOf(everyClass.flatMap((testClass) => cheapWork(testClass, costlyTests))),
  };
}

export function affectedRuns(
  affected: IntegrationTestClass[],
  everyClass: IntegrationTestClass[],
  costlyTests: CostlyTests,
): TestRun[] {
  const work = affected.flatMap((testClass) => [...cheapWork(testClass, costlyTests), ...costlyWork(testClass, costlyTests)]);
  return pack(work).map((workOfRun) => toRun(workOfRun, everyClass));
}

function cheapWork(testClass: IntegrationTestClass, costlyTests: CostlyTests): Work[] {
  const costly = Object.keys(costlyTests[testClass.name] ?? {});
  const tests = testClass.tests.filter((test) => !costly.includes(test));
  return tests.length === 0 ? [] : [{ testClass, tests, secondsOfCases: tests.map(() => secondsOfCheapTest) }];
}

function costlyWork(testClass: IntegrationTestClass, costlyTests: CostlyTests): Work[] {
  const tests = Object.entries(costlyTests[testClass.name] ?? {});
  return tests.map(([test, secondsOfCases]) => ({ testClass, tests: [test], secondsOfCases }));
}

function pack(work: Work[]): Work[][] {
  const runs: Work[][] = [];
  for (const item of work.toSorted((a, b) => secondsOf([b]) - secondsOf([a]))) {
    const run = runs.find((items) => secondsOf([...items, item]) <= secondsPerRun);
    if (run === undefined) runs.push([item]);
    else run.push(item);
  }
  return runs;
}

function secondsOf(work: Work[]): number {
  const workByModule = Map.groupBy(work, ({ testClass }) => testClass.module);
  const secondsByModule = [...workByModule].map(([module, items]) => secondsOfModule(module, items));
  return Math.ceil(secondsToStart + sum(secondsByModule));
}

function secondsOfModule(module: string, work: Work[]): number {
  const cases = work.flatMap(({ secondsOfCases }) => secondsOfCases);
  const testsAtOnce = modulesWithOneTestAtOnce.includes(module) ? 1 : testsAtOnceInSlot;
  return Math.max(sum(cases) / testsAtOnce, ...cases);
}

function sum(numbers: number[]): number {
  return numbers.reduce((total, number) => total + number, 0);
}

function toRun(work: Work[], everyClass: IntegrationTestClass[]): TestRun {
  const workByClass = Map.groupBy(work, ({ testClass }) => testClass);
  return {
    classes: [...workByClass.keys()],
    leftOutClasses: everyClass.filter((testClass) => !workByClass.has(testClass)),
    leftOutTests: [...workByClass].flatMap(([{ name, tests }, items]) => {
      const testsInRun = items.flatMap((item) => item.tests);
      return idsOf(name, tests.filter((test) => !testsInRun.includes(test)));
    }),
    seconds: secondsOf(work),
  };
}

function idsOf(className: string, tests: string[]): string[] {
  return tests.map((test) => `${className}#${test}`);
}
