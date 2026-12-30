import { expect, test } from "bun:test";
import { type Process, ProcessTree } from "./processTree";

type Listing = { listed: Process[]; missed?: Process[] };

const running = (pid: number, parent: number, group: number): Process => ({
  pid,
  parent,
  group,
  residentKilobytes: 0,
  cpuSeconds: 0,
});

function pidsAfterEachRefresh(build: number, refreshes: number, listings: Listing[]): number[][] {
  const remaining = [...listings];
  let alive: Process[] = [];
  const tree = new ProcessTree(
    () => {
      const { listed, missed = [] } = remaining.shift() ?? { listed: [] };
      alive = [...listed, ...missed];
      return listed;
    },
    (wanted) => alive.some(({ group }) => group === wanted),
  );
  tree.add(build);
  return Array.from({ length: refreshes }, () => tree.refresh().map(({ pid }) => pid));
}

test("descendants of a build belong to it, also in a group of their own", () => {
  const listed = [running(12, 11, 11), running(11, 10, 11), running(10, 1, 10), running(20, 1, 20)];
  expect(pidsAfterEachRefresh(10, 1, [{ listed }])).toEqual([[12, 11, 10]]);
});

test("what a build left running still belongs to it after the build ended", () => {
  const building = { listed: [running(10, 1, 10), running(11, 10, 10)] };
  const ended = { listed: [running(11, 1, 10), running(12, 1, 10)] };
  expect(pidsAfterEachRefresh(10, 2, [building, ended])).toEqual([
    [10, 11],
    [11, 12],
  ]);
});

test("a process that a listing missed while the build ended still belongs to it", () => {
  const building = { listed: [running(10, 1, 10)] };
  const ending = { listed: [], missed: [running(11, 1, 10)] };
  const ended = { listed: [running(11, 1, 10)] };
  expect(pidsAfterEachRefresh(10, 3, [building, ending, ended]).at(-1)).toEqual([11]);
});

test("freezing a build finds the processes that listings miss while they run, in every group", () => {
  const frozen = new Set<number>();
  const leftRunning = [running(11, 1, 10), running(12, 11, 12), running(13, 1, 12)];
  const hiddenWhileRunning = new Set([11, 13]);
  const tree = new ProcessTree(
    () => leftRunning.filter(({ pid, group }) => frozen.has(group) || !hiddenWhileRunning.has(pid)),
    (group, signal) => {
      if (signal === "SIGSTOP") frozen.add(group);
      return true;
    },
  );
  tree.add(10);
  expect(tree.freeze().map(({ pid }) => pid)).toEqual([11, 12, 13]);
});

test("a process that gets the pid of an ended one does not belong to the build", () => {
  const building = { listed: [running(10, 1, 10), running(11, 10, 10)] };
  const ended = { listed: [] };
  const reused = { listed: [running(10, 1, 10), running(11, 10, 11), running(12, 11, 11)] };
  expect(pidsAfterEachRefresh(10, 3, [building, ended, reused])).toEqual([[10, 11], [], []]);
});

test("stopping a build ends a process that no listing contains", async () => {
  const child = Bun.spawn(["sleep", "60"], { detached: true });
  const tree = new ProcessTree(() => []);
  tree.add(child.pid);
  tree.stop();
  await child.exited;
  expect(child.signalCode).toBe("SIGKILL");
});

test("a build whose processes cannot be listed is killed instead of staying frozen", async () => {
  const child = Bun.spawn(["sleep", "60"], { detached: true });
  const tree = new ProcessTree(() => {
    throw new Error("Cannot start ps");
  });
  tree.add(child.pid);
  expect(() => tree.freeze()).toThrow("Cannot start ps");
  await child.exited;
  expect(child.signalCode).toBe("SIGKILL");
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
