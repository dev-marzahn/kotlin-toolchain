import { expect, test } from "bun:test";
import { join } from "node:path";
import { modules } from "../project.yaml";
import { slowTestClasses } from "./slow-tests";

const repositoryRoot = join(import.meta.dir, "..");

test.each(slowTestClasses.map(({ name, modulePath }) => [name, modulePath] as const))(
  "%s exists under that name in %s",
  async (name, modulePath) => {
    expect(modules).toContain(modulePath);
    const sourceFile = Bun.file(join(repositoryRoot, modulePath, "test", `${name.replaceAll(".", "/")}.kt`));
    expect(await sourceFile.exists(), `${name} is no longer in ${modulePath}: update fork/slow-tests.ts`).toBe(true);
    expect(await sourceFile.text()).toMatch(new RegExp(`^(?:open )?class ${name.split(".").at(-1)}\\b`, "m"));
  },
);
