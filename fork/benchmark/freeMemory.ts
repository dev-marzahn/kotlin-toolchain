import { readFileSync } from "node:fs";

export function freeMemoryPercentage(): number {
  return process.platform === "darwin" ? readMemoryPressure() : readMemInfo();
}

function readMemoryPressure(): number {
  const report = Bun.spawnSync(["memory_pressure", "-Q"]).stdout.toString();
  return numberIn(report, /free percentage: (\d+)%/);
}

function readMemInfo(): number {
  const report = readFileSync("/proc/meminfo", "utf8");
  return (100 * numberIn(report, /MemAvailable:\s+(\d+)/)) / numberIn(report, /MemTotal:\s+(\d+)/);
}

function numberIn(report: string, pattern: RegExp): number {
  const found = pattern.exec(report);
  if (!found) throw new Error(`Cannot read the free memory from: ${report}`);
  return Number(found[1]);
}
