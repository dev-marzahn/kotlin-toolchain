import { constants } from "node:os";

for (const signal of ["SIGINT", "SIGTERM", "SIGHUP"] as const) {
  process.on(signal, () => process.exit(128 + constants.signals[signal]));
}

export function atExit(cleanUp: () => void): void {
  process.on("exit", cleanUp);
}
