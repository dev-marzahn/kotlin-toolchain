import { expect, test } from "bun:test";
import { join } from "node:path";
import { newestGlibcIn, newestGlibcNeededBy, refuseOtherGlibc } from "./glibc";

const launcherTemplate = join(
  import.meta.dir,
  "../../sources/amper-wrapper/resources/wrappers/launcher.template.sh",
);

const symbolsOfTwoExecutables = `
bin/kotlin-cli:     file format elf64-x86-64

DYNAMIC SYMBOL TABLE:
0000000000000000      DF *UND*  0000000000000000 (GLIBC_2.4)  __stack_chk_fail
0000000000000000      DF *UND*  0000000000000000 (GLIBC_2.34) pthread_create
0000000000000000  w   D  *UND*  0000000000000000              __gmon_start__

bin/konan-compiler:     file format elf64-x86-64

DYNAMIC SYMBOL TABLE:
0000000000000000      DF *UND*  0000000000000000 (GLIBC_2.2.5) memcpy
0000000000000000      DF *UND*  0000000000000000 (GLIBC_2.17) clock_gettime
`;

test("the newest glibc version any executable needs is found", () => {
  expect(newestGlibcIn(symbolsOfTwoExecutables)).toBe("2.34");
});

test("a build is refused when its launcher names another glibc than its executables need", async () => {
  const launcherText = await Bun.file(launcherTemplate).text();
  expect(() => refuseOtherGlibc("2.34", launcherText)).not.toThrow();
  expect(() => refuseOtherGlibc("2.38", launcherText)).toThrow("need glibc 2.38, but the launcher names 2.34");
});

test("an executable that objdump can't read is refused, not skipped", () => {
  expect(() => newestGlibcNeededBy(["/no/such/executable"])).toThrow("objdump failed with exit code ");
});
