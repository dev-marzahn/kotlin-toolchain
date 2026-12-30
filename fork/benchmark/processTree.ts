export type Process = { pid: number; parent: number; group: number; residentKilobytes: number; cpuSeconds: number };

const mostStopRounds = 100;

export class ProcessTree {
  private members: Pick<Process, "pid" | "group">[] = [];
  private readonly stopped = new Set<number>();

  constructor(private readonly listProcesses: () => Process[] = listLiveProcesses) {}

  add(groupLeader: number): void {
    this.members.push({ pid: groupLeader, group: groupLeader });
  }

  refresh(): Process[] {
    const processes = this.listProcesses();
    const pids = new Set(this.members.map(({ pid }) => pid));
    const groups = new Set(this.members.map(({ group }) => group));
    let found: Process[] = [];
    let foundBefore: number;
    do {
      foundBefore = found.length;
      found = processes.filter(({ pid, parent, group }) => pids.has(pid) || pids.has(parent) || groups.has(group));
      for (const { pid, group } of found) {
        pids.add(pid);
        groups.add(group);
      }
    } while (found.length > foundBefore);
    this.members = found;
    return found;
  }

  stop(): void {
    let running = this.refresh();
    for (let round = 0; running.length > 0 && round < mostStopRounds; round++) {
      for (const { pid } of running) this.stopped.add(pid);
      new Set(running.map(({ group }) => group)).forEach(killGroup);
      running = this.refresh();
    }
    if (running.length === 0) return;
    throw new Error(`Processes of a build are still running: ${running.map(({ pid }) => pid).join(", ")}`);
  }

  hasStopped(pid: number): boolean {
    return this.stopped.has(pid);
  }
}

export function commandLineOf(pid: number): string {
  return Bun.spawnSync(["ps", "-ww", "-o", "args=", "-p", String(pid)]).stdout.toString().trim();
}

function listLiveProcesses(): Process[] {
  const { stdout } = Bun.spawnSync(["ps", "-axo", "stat=,pid=,ppid=,pgid=,rss=,time="]);
  return stdout
    .toString()
    .trimEnd()
    .split("\n")
    .map((line) => line.trim().split(/\s+/))
    .filter(([state]) => !state.startsWith("Z"))
    .map(([, pid, parent, group, residentKilobytes, time]) => ({
      pid: Number(pid),
      parent: Number(parent),
      group: Number(group),
      residentKilobytes: Number(residentKilobytes),
      cpuSeconds: secondsFrom(time),
    }));
}

function secondsFrom(clock: string): number {
  return clock.split(":").reduce((total, part) => total * 60 + Number(part), 0);
}

function killGroup(group: number): void {
  try {
    process.kill(-group, "SIGKILL");
  } catch (error) {
    if (!hasEnded(error)) throw error;
  }
}

function hasEnded(error: unknown): boolean {
  const codesOfEmptyAndZombieGroups = ["ESRCH", "EPERM"];
  return error instanceof Error && "code" in error && codesOfEmptyAndZombieGroups.includes(String(error.code));
}
