import { readFileSync } from "node:fs";
import { builtLauncher, executablesOf } from "./distribution";
import { newestGlibcNeededBy, refuseOtherGlibc } from "./glibc";

const needed = newestGlibcNeededBy(executablesOf(builtLauncher));
refuseOtherGlibc(needed, readFileSync(builtLauncher, "utf8"));
console.log(`The executables need glibc ${needed}, as their launcher says`);
