export function newestGlibcNeededBy(executables: string[]): string {
  const { exitCode, stdout } = Bun.spawnSync(["objdump", "--dynamic-syms", ...executables], { stderr: "inherit" });
  if (exitCode !== 0) throw new Error(`objdump failed with exit code ${exitCode}`);
  return newestGlibcIn(stdout.toString());
}

export function newestGlibcIn(symbols: string): string {
  const versions = [...symbols.matchAll(/GLIBC_(\d+(?:\.\d+)+)/g)].map(([, version]) => version);
  const newest = versions.toSorted((a, b) => a.localeCompare(b, "en", { numeric: true })).at(-1);
  if (!newest) throw new Error("objdump names no glibc version that the executables need");
  return newest;
}
