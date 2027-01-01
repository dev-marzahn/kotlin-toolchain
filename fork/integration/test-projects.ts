import { Glob } from "bun";
import { readdir } from "node:fs/promises";
import { join } from "node:path";

export type TestProject = { folder: string; settings: string };

const examplesFolder = "examples";
const foldersOfProjects = [
  "sources/test-integration/test-projects",
  "sources/test-integration/amper-mobile-test/testData/projects",
  examplesFolder,
];
const settingsFile = new Glob("**/*.{yaml,toml}");

export async function readTestProjects(repositoryRoot: string): Promise<TestProject[]> {
  const folders = await Promise.all(foldersOfProjects.map((parent) => foldersIn(repositoryRoot, parent)));
  return Promise.all(
    folders.flat().map(async (folder) => ({ folder, settings: await readSettings(join(repositoryRoot, folder)) })),
  );
}

async function foldersIn(repositoryRoot: string, parent: string): Promise<string[]> {
  const entries = await readdir(join(repositoryRoot, parent), { withFileTypes: true });
  return entries.filter((entry) => entry.isDirectory()).map(({ name }) => `${parent}/${name}`);
}

async function readSettings(projectFolder: string): Promise<string> {
  const files = [...settingsFile.scanSync({ cwd: projectFolder })].filter((file) => !`/${file}`.includes("/build/"));
  const settings = await Promise.all(files.map((file) => Bun.file(join(projectFolder, file)).text()));
  return settings.join("\n");
}

export function projectFolderOf(file: string): string | undefined {
  const parent = foldersOfProjects.find((folder) => file.startsWith(`${folder}/`));
  if (parent === undefined) return undefined;
  const [project, ...path] = file.slice(parent.length + 1).split("/");
  return path.length === 0 ? undefined : `${parent}/${project}`;
}

export function projectsUsedIn(source: string, projects: TestProject[]): TestProject[] {
  const usesEveryExample = source.includes("Dirs.examplesRoot.listDirectoryEntries()");
  return projects.filter(({ folder }) => {
    const name = folder.slice(folder.lastIndexOf("/") + 1);
    const isNamed = new RegExp(`["/]${RegExp.escape(name)}["/]`).test(source);
    return isNamed || (usesEveryExample && folder.startsWith(`${examplesFolder}/`));
  });
}
