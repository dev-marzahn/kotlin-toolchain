export type Process = { pid: number; parent: number; group: number; residentKilobytes: number; cpuSeconds: number };

const checkOnly = 0;
type GroupSignal = "SIGSTOP" | "SIGKILL" | typeof checkOnly;

const mostStopRounds = 100;

export class ProcessTree {
  private pids = new Set<number>();
  private groups = new Set<number>();
  private readonly stopped = new Set<number>();

  constructor(
    private readonly listProcesses: () => Process[] = listLiveProcesses,
    private readonly signalGroup: (group: number, signal: GroupSignal) => boolean = signalLiveGroup,
  ) {}

  add(groupLeader: number): void {
    this.pids.add(groupLeader);
    this.groups.add(groupLeader);
  }

  freeze(): Process[] {
    const frozenGroups = new Set<number>();
    try {
      let running: Process[];
      do {
        for (const group of this.groups) {
          this.signalGroup(group, "SIGSTOP");
          frozenGroups.add(group);
        }
        running = this.refresh();
      } while (!this.groups.isSubsetOf(frozenGroups));
      return running;
    } catch (error) {
      for (const group of frozenGroups) this.signalGroup(group, "SIGKILL");
      throw error;
    }
  }

  stop(): void {
    for (let round = 0; round < mostStopRounds; round++) {
      const running = this.freeze();
      for (const group of this.groups) this.signalGroup(group, "SIGKILL");
      if (running.length === 0) {
        this.groups.clear();
        return;
      }
      for (const { pid } of running) this.stopped.add(pid);
    }
    throw new Error(`Processes of a build are still running: ${[...this.pids].join(", ")}`);
  }

  hasStopped(pid: number): boolean {
    return this.stopped.has(pid);
  }

  refresh(): Process[] {
    const processes = this.listProcesses();
    let found: Process[] = [];
    let foundBefore: number;
    do {
      foundBefore = found.length;
      found = processes.filter(
        ({ pid, parent, group }) => this.pids.has(pid) || this.pids.has(parent) || this.groups.has(group),
      );
      for (const { pid, group } of found) {
        this.pids.add(pid);
        this.groups.add(group);
      }
    } while (found.length > foundBefore);
    this.pids = new Set(found.map(({ pid }) => pid));
    this.groups = new Set([...this.groups].filter((group) => this.signalGroup(group, checkOnly)));
    return found;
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

function signalLiveGroup(group: number, signal: GroupSignal): boolean {
  try {
    process.kill(-group, signal);
    return true;
  } catch (error) {
    if (!hasEnded(error)) throw error;
    return false;
  }
}

function hasEnded(error: unknown): boolean {
  const codesOfEmptyAndZombieGroups = ["ESRCH", "EPERM"];
  return error instanceof Error && "code" in error && codesOfEmptyAndZombieGroups.includes(String(error.code));
}
