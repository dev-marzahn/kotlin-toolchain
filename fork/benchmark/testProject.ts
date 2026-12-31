import { appendFileSync, cpSync, mkdirSync, writeFileSync } from "node:fs";
import { basename, dirname, join } from "node:path";
import { replaceIn } from "./edits";
import { generatedSources } from "./generatedSources";

export type TestProjectOptions = { kotlinFiles?: number; withPlugin?: boolean };

const testProject = join(import.meta.dir, "project");

export const smallestProject = kotlinFilesIn(testProject).length;

const isSource = (path: string) => basename(path) !== "build";

export function kotlinFilesIn(project: string): string[] {
  return [...new Bun.Glob("{logic,ui,desktop-app,android-app}/**/*.kt").scanSync({ cwd: project })];
}

export function copyTestProject(
  destination: string,
  { kotlinFiles = smallestProject, withPlugin = false }: TestProjectOptions = {},
): void {
  cpSync(testProject, destination, { recursive: true, filter: isSource });
  if (withPlugin) addPlugin(destination);
  for (const { path, content } of generatedSources(kotlinFiles - smallestProject)) {
    const file = join(destination, path);
    mkdirSync(dirname(file), { recursive: true });
    writeFileSync(file, content);
  }
}

function addPlugin(project: string): void {
  cpSync(join(import.meta.dir, "plugin"), project, { recursive: true, filter: isSource });
  replaceIn("project.yaml", "  - desktop-app\n", "  - code-check\n  - desktop-app\n")(project);
  appendFileSync(join(project, "project.yaml"), "\nplugins:\n  - ./code-check\n");
  appendFileSync(join(project, "common.module-template.yaml"), "\nplugins:\n  code-check: enabled\n");
}
