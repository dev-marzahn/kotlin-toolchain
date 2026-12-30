import { join } from "node:path";
import { atExit } from "../benchmark/atExit";
import { peakGigabytes } from "../benchmark/peakMemory";
import { ProcessTree } from "../benchmark/processTree";
import type { Report } from "./report";
import type { TimeLimit } from "./timeLimit";

export const repositoryRoot = join(import.meta.dir, "../..");

export async function runKotlinInRepository(command: string[], timeLimit: TimeLimit, report: Report): Promise<number> {
  const processes = new ProcessTree();
  atExit(() => processes.stop());
  const kotlin = Bun.spawn(["./kotlin", ...command], {
    cwd: repositoryRoot,
    stdio: ["ignore", "inherit", "inherit"],
    detached: true,
  });
  processes.add(kotlin.pid);
  const peak = await peakGigabytes(processes, kotlin.exited, {
    everyMilliseconds: 1000,
    afterEachSample: () => {
      if (timeLimit.isReached()) processes.stop();
    },
  });
  report(`peak memory ${peak.toFixed(1)} GB`);
  processes.stop();
  if (processes.hasStopped(kotlin.pid)) {
    report(`stopped after ${timeLimit.minutes} minutes of the whole run`);
    throw new Error(`kotlin ${command.join(" ")} was stopped: no time left`);
  }
  return await kotlin.exited;
}
