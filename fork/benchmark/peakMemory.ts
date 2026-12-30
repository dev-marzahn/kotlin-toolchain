import type { ProcessTree } from "./processTree";

type Sampling = { everyMilliseconds: number; afterEachSample?: () => void };

export async function peakGigabytes(
  processes: ProcessTree,
  finished: Promise<unknown>,
  { everyMilliseconds, afterEachSample = () => {} }: Sampling,
): Promise<number> {
  let running = true;
  finished.finally(() => (running = false));
  let peakKilobytes = 0;
  while (running) {
    const used = processes.refresh().reduce((sum, { residentKilobytes }) => sum + residentKilobytes, 0);
    peakKilobytes = Math.max(peakKilobytes, used);
    afterEachSample();
    await Bun.sleep(everyMilliseconds);
  }
  return peakKilobytes / 1024 ** 2;
}
