import { $, Glob } from "bun";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { exitWith } from "../benchmark/commandLine";
import { repositoryRoot } from "./repository";

export type TestClass = { name: string; qualifiedName: string; module: string; file: string };

const testedModules = ["amper-cli-test", "amper-wrapper-test"];
const topLevelDeclaration = /^(?=(?:\w+ )*(?:class|object|interface) \w)/m;
const testAnnotation = /^[ \t].*@(?:Test|ParameterizedTest|RepeatedTest|TestFactory|TestTemplate)\b/m;

export async function chooseTestClasses(names: string[], changedSince: string | undefined): Promise<TestClass[]> {
  const testClasses = testedModules.flatMap(findTestClasses);
  const unknown = names.filter((name) => !testClasses.some((testClass) => isCalled(testClass, name)));
  if (unknown.length > 0) {
    exitWith(`There is no test class ${unknown.join(" and no ")} in ${testedModules.join(" or ")}`);
  }
  const changedFiles = changedSince === undefined ? [] : await filesChangedSince(changedSince);
  return testClasses.filter(
    (testClass) => changedFiles.includes(testClass.file) || names.some((name) => isCalled(testClass, name)),
  );
}

function isCalled({ name, qualifiedName }: TestClass, searched: string): boolean {
  return searched === name || searched === qualifiedName;
}

async function filesChangedSince(commit: string): Promise<string[]> {
  const files = await $`git diff --name-only --no-renames -z ${commit} --`.cwd(repositoryRoot).text();
  return files.split("\0");
}

function findTestClasses(module: string): TestClass[] {
  const files = new Glob(`sources/test-integration/${module}/test/**/*.kt`).scanSync(repositoryRoot);
  return [...files].sort().flatMap((file) => {
    const source = readFileSync(join(repositoryRoot, file), "utf8");
    const packagePrefix = source.match(/^package (\S+)/m)?.[1].concat(".") ?? "";
    return testClassNamesIn(source).map((name) => ({ name, qualifiedName: packagePrefix + name, module, file }));
  });
}

function testClassNamesIn(source: string): string[] {
  return source
    .split(topLevelDeclaration)
    .filter((declaration) => testAnnotation.test(declaration))
    .map((declaration) => /^((?:\w+ )*)class (\w+)/.exec(declaration))
    .filter((match) => match !== null)
    .filter(([, modifiers]) => !modifiers.includes("abstract "))
    .map(([, , name]) => name);
}
