import { resolve } from "node:path";
import { parseArgs, type ParseArgsConfig } from "node:util";

export function exitWith(message: string): never {
  console.error(message);
  process.exit(2);
}

export function parseCommandLine<Config extends ParseArgsConfig>(usage: string, config: Config) {
  try {
    return parseArgs(config);
  } catch (error) {
    if (!(error instanceof Error && "code" in error && String(error.code).startsWith("ERR_PARSE_ARGS"))) throw error;
    return exitWith(`${error.message}\n\n${usage}`);
  }
}

export function findLauncher(path: string): string {
  const launcher = resolve(path);
  return Bun.which(launcher) ?? exitWith(`There is no kotlin launcher at ${launcher}`);
}

export function positiveNumber(option: string, value: string): number {
  const number = Number(value);
  return Number.isInteger(number) && number > 0 ? number : exitWith(`${option} takes whole numbers above 0, not ${value}`);
}
