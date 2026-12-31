import { mkdtempSync, realpathSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { atExit } from "../benchmark/atExit";
import { exitWith, parseCommandLine } from "../commandLine";
import { serveRelease } from "../releaseServer";
import { checks } from "./checks";
import { FreshMachine } from "./freshMachine";
import { readScriptWithArchive } from "./release";

const usage = `Usage: bun fork/windows/check-kotlin-bat.ts <folder>

Checks on Windows that the kotlin.bat of a version works before the version is
published. The folder holds the kotlin.bat and the archive for the JVM. This
machine serves the archive itself. Every check runs in a folder with a plain
name and in one with a space and an ampersand in its name, without the
programs and settings that are installed here.
Exits with 1 when a check fails. The other checks run anyway.`;

const versionThatIsNotServed = "0.0.1";
const folderNames = ["plain", "R & D"];

const { positionals } = parseCommandLine(usage, { allowPositionals: true });
if (positionals.length !== 1) exitWith(usage);

const [folder] = positionals;
const script = readScriptWithArchive(folder);
const server = serveRelease({ folder, tag: script.releaseTag, hostname: "127.0.0.1" });
const workspace = realpathSync.native(mkdtempSync(join(tmpdir(), "kotlin-bat-")));
atExit(() => rmSync(workspace, { recursive: true, force: true, maxRetries: 5 }));

const summary: string[] = [];
let allPassed = true;
for (const folderName of folderNames) {
  const machine = new FreshMachine(
    join(workspace, folderName),
    script,
    script.pinning(versionThatIsNotServed),
    server.url.origin,
  );
  for (const [name, check] of checks) {
    const title = `${name}, in "${folderName}"`;
    console.log(`\n${title}`);
    const passed = await passes(() => check(machine));
    allPassed &&= passed;
    summary.push(`${passed ? "passed" : "failed"}: ${title}`);
  }
}
console.log(`\n${summary.join("\n")}`);
process.exit(allPassed ? 0 : 1);

async function passes(check: () => Promise<void>): Promise<boolean> {
  try {
    await check();
    return true;
  } catch (error) {
    console.log(error instanceof Error ? error.message : error);
    return false;
  }
}
