import { cpSync, mkdirSync, writeFileSync } from "node:fs";
import { basename, dirname, join } from "node:path";
import { generatedSources } from "./generatedSources";

const testProject = join(import.meta.dir, "project");

export const smallestProject = kotlinFilesIn(testProject).length;

const isSource = (path: string) => basename(path) !== "build";

export function kotlinFilesIn(project: string): string[] {
  return [...new Bun.Glob("{logic,ui,desktop-app,android-app}/**/*.kt").scanSync({ cwd: project })];
}

export function copyTestProject(destination: string, kotlinFiles = smallestProject): void {
  cpSync(testProject, destination, { recursive: true, filter: isSource });
  for (const { path, content } of generatedSources(kotlinFiles - smallestProject)) {
    const file = join(destination, path);
    mkdirSync(dirname(file), { recursive: true });
    writeFileSync(file, content);
  }
}
