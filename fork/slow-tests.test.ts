import { expect, test } from "bun:test";
import { join } from "node:path";
import { modules } from "../project.yaml";
import { slowTestClasses } from "./slow-tests";

const repositoryRoot = join(import.meta.dir, "..");

test.each(slowTestClasses.map((slowClass) => [slowClass.name, slowClass] as const))(
  "%s exists under that name, with the tests that the check keeps",
  async (name, { modulePath, keptTests }) => {
    expect(modules).toContain(modulePath);
    const sourceFile = Bun.file(join(repositoryRoot, modulePath, "test", `${name.replaceAll(".", "/")}.kt`));
    expect(await sourceFile.exists(), `${name} is no longer in ${modulePath}: update fork/slow-tests.ts`).toBe(true);
    const source = await sourceFile.text();
    expect(source).toMatch(new RegExp(`^(?:open )?class ${name.split(".").at(-1)}\\b`, "m"));
    expect(enabledTests(source)).toEqual(expect.arrayContaining(keptTests));
  },
);

function enabledTests(source: string): string[] {
  return [...source.matchAll(/((?:^    @.*\n)+)    fun (?:`([^`]+)`|(\w+))\(/gm)]
    .filter(([, annotations]) => /@(?:Test|ParameterizedTest)\b/.test(annotations) && !/@(?:Ignore|Disabled)\b/.test(annotations))
    .map(([, , quotedName, plainName]) => quotedName ?? plainName);
}
