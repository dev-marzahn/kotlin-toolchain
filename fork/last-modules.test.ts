import { Glob } from "bun";
import { expect, test } from "bun:test";
import { basename, join } from "node:path";
import { modules } from "../project.yaml";
import { dependentsCompiledLast, modulesCompiledLast } from "./check-plan";

const repositoryRoot = join(import.meta.dir, "..");

test("the modules that depend on one compiled last are compiled last too", async () => {
  const dependencyOnOneOfThem = new RegExp(`^ +- \\S*/(?:${modulesCompiledLast.map((path) => basename(path)).join("|")})(?::|\\s|$)`, "m");
  const moduleFiles = await Promise.all(
    modules.map(async (path) => ({ path, text: await Bun.file(join(repositoryRoot, path, "module.yaml")).text() })),
  );
  const dependents = moduleFiles.filter(({ text }) => dependencyOnOneOfThem.test(text)).map(({ path }) => path);
  const listed = dependentsCompiledLast.map(({ modulePath }) => modulePath);
  expect(dependents.toSorted(), "update dependentsCompiledLast in fork/check-plan.ts").toEqual(listed.toSorted());
});

test.each(dependentsCompiledLast)("the pattern $everyClass matches each class of $modulePath", async ({ modulePath, everyClass }) => {
  const sourceFiles = [...new Glob("**/*.kt").scanSync({ cwd: join(repositoryRoot, modulePath), absolute: true })];
  const sources = await Promise.all(sourceFiles.map(async (path) => ({ path, text: await Bun.file(path).text() })));
  const matchedPackage = everyClass.replace(/\.\*$/, "");
  const packageOf = (text: string) => /^package (\S+)/m.exec(text)?.[1];
  const notMatched = sources.filter(({ text }) => packageOf(text) !== matchedPackage).map(({ path }) => path);
  expect(sources).not.toBeEmpty();
  expect(notMatched, "update dependentsCompiledLast in fork/check-plan.ts").toEqual([]);
});
