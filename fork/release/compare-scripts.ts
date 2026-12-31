import { readFileSync } from "node:fs";
import { join } from "node:path";
import { exitWith, parseCommandLine } from "../commandLine";

const usage = `Usage: bun fork/release/compare-scripts.ts <folder with checked scripts> <folder with final scripts>

Fails if the final kotlin or kotlin.bat differs from the checked one in anything
but the checksum of the archive for the Mac.`;

const checksumOfMacArchive = /^((?:set )?kotlin_cli_macos_aarch64_sha256=)[0-9a-f]{64}$/gm;

const { positionals } = parseCommandLine(usage, { allowPositionals: true });
if (positionals.length !== 2) exitWith(usage);
const [checkedFolder, finalFolder] = positionals;

for (const name of ["kotlin", "kotlin.bat"]) {
  refuseOtherDifferences(join(checkedFolder, name), join(finalFolder, name));
}
console.log("The final scripts differ from the checked ones only in the checksum of the archive for the Mac");

function refuseOtherDifferences(checkedScript: string, finalScript: string): void {
  const checkedLines = linesWithoutMacChecksum(checkedScript);
  const finalLines = linesWithoutMacChecksum(finalScript);
  const lineCount = Math.max(checkedLines.length, finalLines.length);
  for (let index = 0; index < lineCount; index++) {
    if (checkedLines[index] === finalLines[index]) continue;
    fail(`Line ${index + 1} differs:
${checkedScript}: ${JSON.stringify(checkedLines[index])}
${finalScript}: ${JSON.stringify(finalLines[index])}`);
  }
}

function linesWithoutMacChecksum(script: string): string[] {
  const text = readFileSync(script, "utf8");
  const count = text.match(checksumOfMacArchive)?.length ?? 0;
  if (count !== 1) fail(`${script} has ${count} checksums of the archive for the Mac, not one`);
  return text.replace(checksumOfMacArchive, "$1").split("\n");
}

function fail(reason: string): never {
  console.error(reason);
  process.exit(1);
}
