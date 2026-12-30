import { readFileSync } from "node:fs";
import { arch, cpus, platform, totalmem } from "node:os";

export function describeMachine(): string {
  const cores = cpus();
  const memory = Math.round(totalmem() / 1024 ** 3);
  return `${cores[0].model}, ${cores.length} cores, ${memory} GB of memory, ${systemName()} ${arch()}`;
}

function systemName(): string {
  if (platform() === "darwin") return `macOS ${Bun.spawnSync(["sw_vers", "-productVersion"]).stdout.toString().trim()}`;
  const name = /^PRETTY_NAME="?([^"\n]+)/m.exec(readFileSync("/etc/os-release", "utf8"));
  if (!name) throw new Error("/etc/os-release does not name the system");
  return name[1];
}
