import { expect, test } from "bun:test";
import { costlyTests } from "./costly-tests";
import { readIntegrationTestClasses } from "./test-classes";
import { affectedRuns, cheapRun, secondsPerRun } from "./test-runs";

const everyClass = await readIntegrationTestClasses();
const testsByClass = new Map(everyClass.map(({ name, tests }) => [name, tests]));

test.each(Object.entries(costlyTests))("each costly test listed for %s exists", (className, secondsByTest) => {
  const gone = Object.keys(secondsByTest).filter((name) => !testsByClass.get(className)?.includes(name));
  expect(gone, `these tests are no longer in ${className}: update fork/integration/costly-tests.ts`).toEqual([]);
});

test("the cheap tests fit into one run", () => {
  const { seconds } = cheapRun(everyClass, costlyTests);
  expect(seconds, "add the slowest cheap tests to fork/integration/costly-tests.ts").toBeLessThanOrEqual(secondsPerRun);
});

test("every costly test fits into a run", () => {
  for (const { seconds } of affectedRuns(everyClass, everyClass, costlyTests)) {
    expect(seconds).toBeLessThanOrEqual(secondsPerRun);
  }
});
