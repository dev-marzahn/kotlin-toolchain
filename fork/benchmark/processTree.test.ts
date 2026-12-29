import { expect, test } from "bun:test";
import { type Process, ProcessTree } from "./processTree";

const running = (pid: number, parent: number, group: number): Process => ({
  pid,
  parent,
  group,
  residentKilobytes: 0,
  cpuSeconds: 0,
});

function pidsAfterEach(build: number, snapshots: Process[][]): number[][] {
  const remaining = [...snapshots];
  const tree = new ProcessTree(() => remaining.shift() ?? []);
  tree.add(build);
  return snapshots.map(() => tree.refresh().map(({ pid }) => pid));
}

test("descendants of a build belong to it, also in a group of their own", () => {
  const snapshot = [running(12, 11, 11), running(11, 10, 11), running(10, 1, 10), running(20, 1, 20)];
  expect(pidsAfterEach(10, [snapshot])).toEqual([[12, 11, 10]]);
});

test("what a build left running still belongs to it after the build ended", () => {
  const building = [running(10, 1, 10), running(11, 10, 10)];
  const ended = [running(11, 1, 10), running(12, 1, 10)];
  expect(pidsAfterEach(10, [building, ended])).toEqual([
    [10, 11],
    [11, 12],
  ]);
});

test("a process that gets the pid of an ended one does not belong to the build", () => {
  const building = [running(10, 1, 10), running(11, 10, 10)];
  const reused = [running(10, 1, 10), running(11, 10, 11), running(12, 11, 11)];
  expect(pidsAfterEach(10, [building, [], reused])).toEqual([[10, 11], [], []]);
});

test("stopping a build fails with the pids of the processes that keep running", () => {
  const abovePidLimits = 1_000_000_000;
  const tree = new ProcessTree(() => [
    running(abovePidLimits, 1, abovePidLimits),
    running(abovePidLimits + 1, abovePidLimits, abovePidLimits),
  ]);
  tree.add(abovePidLimits);
  expect(() => tree.stop()).toThrow("still running: 1000000000, 1000000001");
});
