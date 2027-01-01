import { Glob } from "bun";
import { join } from "node:path";
import { projectsUsedIn, readTestProjects, type TestProject } from "./test-projects";

export const repositoryRoot = join(import.meta.dir, "../..");
export const integrationTestsFolder = "sources/test-integration";

export type IntegrationTestClass = {
  name: string;
  module: string;
  file: string;
  source: string;
  projects: TestProject[];
  tests: string[];
};

const junitAnnotations = ["Test", "ParameterizedTest", "TestFactory"];
const testFunction = /\bfun (?:`([^`]+)`|(\w+))\s*\(/;

export async function readIntegrationTestClasses(): Promise<IntegrationTestClass[]> {
  const projects = await readTestProjects(repositoryRoot);
  const files = [...new Glob("*/test/**/*.kt").scanSync({ cwd: join(repositoryRoot, integrationTestsFolder) })].sort();
  const classes = await Promise.all(
    files.map(async (path) => {
      const file = `${integrationTestsFolder}/${path}`;
      return parseTestClasses(file, await Bun.file(join(repositoryRoot, file)).text(), projects);
    }),
  );
  return classes.flat();
}

function parseTestClasses(file: string, source: string, projects: TestProject[]): IntegrationTestClass[] {
  const module = file.slice(integrationTestsFolder.length + 1).split("/")[0]!;
  const packageName = /^package (\S+)/m.exec(source)?.[1];
  const testAnnotations = [...junitAnnotations, ...testAnnotationsDeclaredIn(source)];
  const starts = [...source.matchAll(/^(?:(?:internal|open|abstract) )*class (\w+)/gm)];
  return starts
    .map((start, index) => ({
      name: packageName === undefined ? start[1]! : `${packageName}.${start[1]}`,
      module,
      file,
      source,
      projects: projectsUsedIn(source, projects),
      tests: testsIn(source.slice(start.index, starts[index + 1]?.index), testAnnotations),
    }))
    .filter(({ tests }) => tests.length > 0);
}

function testAnnotationsDeclaredIn(source: string): string[] {
  const declarations = source.matchAll(/^((?:@.*\n)+)(?:\w+ )*annotation class (\w+)/gm);
  return [...declarations]
    .filter(([, annotations]) => /^@ParameterizedTest\b/m.test(annotations!))
    .map(([, , name]) => name!);
}

function testsIn(classBody: string, testAnnotations: string[]): string[] {
  const testAnnotation = new RegExp(`^\\s*@(?:${testAnnotations.join("|")})\\b`);
  const lines = classBody.split("\n");
  return lines.flatMap((line, index) => {
    if (!testAnnotation.test(line)) return [];
    const [, quotedName, plainName] = testFunction.exec(lines.slice(index).join("\n"))!;
    return [(quotedName ?? plainName)!];
  });
}
