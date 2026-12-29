import { plugin } from "bun";

const contents = `
import { existsSync } from "node:fs";
export const freeMemoryPercentage = () => (existsSync(process.env.TMPDIR + "/../low-memory") ? 0 : 100);
`;

plugin({
  name: "fake free memory",
  setup: (build) => {
    build.onLoad({ filter: /\/freeMemory\.ts$/ }, () => ({ contents, loader: "ts" }));
  },
});
