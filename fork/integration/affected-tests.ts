import { modules } from "../../project.yaml";
import { integrationTestsFolder, type IntegrationTestClass } from "./test-classes";
import { projectFolderOf } from "./test-projects";

const packageOfCliTests = "org.jetbrains.amper.cli.test";
const cliSources = "sources/amper-cli/src/org/jetbrains/amper";

export const features: { mention: RegExp; sources: string[] }[] = [
  {
    mention: /android/i,
    sources: [
      "sources/android-integration",
      "sources/libraries/android-device-tests",
      "sources/libraries/android-emulator-manager",
      "sources/libraries/android-lint",
      "sources/libraries/android-packaging",
      `${cliSources}/android`,
      `${cliSources}/keystore`,
      `${cliSources}/tasks/android`,
    ],
  },
  {
    mention: /ios|apple|swift|xcode/i,
    sources: [
      "sources/amper-app-store-connect",
      "sources/libraries/apple-simulator-manager",
      "sources/libraries/xcode-model",
      "sources/libraries/xcode-model-ext",
      `${cliSources}/cli/publish/ios`,
      `${cliSources}/tasks/ios`,
    ],
  },
  {
    mention: /native|ios|macos|tvos|watchos|apple|linux|mingw|windows/i,
    sources: [
      "sources/amper-konan-compiler",
      "sources/amper-kotlin-native",
      "sources/libraries/kotlin-native-rules",
      `${cliSources}/tasks/native`,
    ],
  },
  {
    mention: /js(?!on)|wasm/i,
    sources: [
      "sources/amper-nodejs-provisioning",
      "sources/amper-pnpm-provisioning",
      `${cliSources}/tasks/js`,
      `${cliSources}/tasks/wasm`,
      `${cliSources}/tasks/web`,
    ],
  },
  {
    mention: /compose|dmg/i,
    sources: [
      "sources/amper-compose-hot-reload",
      "sources/libraries/compose-resources",
      "sources/libraries/desktop-packaging",
      `${cliSources}/tasks/compose`,
    ],
  },
  {
    mention: /plugin/i,
    sources: ["sources/extensibility", `${cliSources}/plugins`, `${cliSources}/tasks/plugins`],
  },
  { mention: /plugin|android|dmg/i, sources: [`${cliSources}/tasks/custom`] },
  {
    mention: /maven/i,
    sources: [
      "sources/amper-maven-converter",
      "sources/amper-maven-plugin-download",
      "sources/amper-maven-plugins-compatibility",
      "sources/libraries/maven-plugin-xml-parser",
      `${cliSources}/tasks/maven`,
    ],
  },
  {
    mention: /publish|publication/i,
    sources: [
      "sources/amper-maven-publish",
      "sources/libraries/klibs-io-notifier-client",
      "sources/libraries/kotlin-tooling-metadata",
      "sources/libraries/maven-central-portal-publisher-client",
      `${cliSources}/tasks/publication`,
    ],
  },
  { mention: /\bksp|Ksp/, sources: [`${cliSources}/ksp`, `${cliSources}/tasks/ksp`] },
  {
    mention: /"test|"check"|:test/,
    sources: [
      "sources/amper-junit-event-protocol",
      "sources/amper-junit-listeners",
      "sources/amper-teamcity-events",
      "sources/amper-test-events",
      "sources/libraries/junit-tag-expressions",
      `${cliSources}/test`,
    ],
  },
  { mention: /\bfus|Fus|FUS/, sources: ["sources/analytics", "sources/libraries/apple-ffm", `${cliSources}/cli/analytics`] },
  { mention: /template|"init"|"new"/i, sources: ["sources/amper-project-templates", "sources/amper-project-wizard"] },
];

export const sourcesOfNoTest = [
  ".comment-allowlist",
  ".dokka",
  ".editorconfig",
  ".gitattributes",
  ".github",
  ".idea",
  "CHANGES.txt",
  "LICENSE.txt",
  "NOTICE.txt",
  "ai-evals",
  "build-sources/binary-compatibility-validator",
  "build-sources/build-in-alt-screen.ps1",
  "build-sources/detekt",
  "build-sources/dokka",
  "build-sources/project-commands",
  "build-sources/protobuf",
  "docs",
  "fork",
  "fus-schema.json",
  "kotlin-from-sources",
  "kotlin-from-sources.bat",
  "kotlin.bat",
  "plugin-samples",
  "repository-restrictions",
  "safe-merge.json",
  "safeMerge.sh",
];
const unitTests = modules.flatMap((module) => [`${module}/test`, `${module}/testData`, `${module}/testResources`]);

export function affectedTestClasses(changedFiles: string[], classes: IntegrationTestClass[]): IntegrationTestClass[] {
  const affected = new Set(changedFiles.flatMap((file) => classesAffectedBy(file, classes)));
  return classes.filter((testClass) => affected.has(testClass));
}

export function areaOf({ name, module }: IntegrationTestClass): string {
  return name.startsWith(`${packageOfCliTests}.`) && module === "amper-cli-test"
    ? name.slice(packageOfCliTests.length + 1).split(".")[0]!
    : module;
}

function classesAffectedBy(file: string, classes: IntegrationTestClass[]): IntegrationTestClass[] {
  if (file.endsWith(".md") || file.endsWith(".gitignore") || isIn(sourcesOfNoTest, file)) return [];
  const project = projectFolderOf(file);
  if (project !== undefined) return classes.filter(({ projects }) => projects.some(({ folder }) => folder === project));
  if (isIn([integrationTestsFolder], file)) return classesAffectedByTestSource(file, classes);
  if (isIn(unitTests, file)) return [];
  const feature = features.find(({ sources }) => isIn(sources, file));
  return feature === undefined ? classes : classes.filter((testClass) => mayUse(testClass, feature.mention));
}

function isIn(sources: string[], file: string): boolean {
  return sources.some((source) => file === source || file.startsWith(`${source}/`));
}

function mayUse({ source, projects }: IntegrationTestClass, mention: RegExp): boolean {
  const createsItsProjects = projects.length === 0;
  return createsItsProjects || mention.test(source) || projects.some(({ settings }) => mention.test(settings));
}

function classesAffectedByTestSource(file: string, classes: IntegrationTestClass[]): IntegrationTestClass[] {
  const declared = classes.filter((testClass) => testClass.file === file);
  if (declared.length > 0) return declared;
  const folder = file.slice(0, file.lastIndexOf("/") + 1);
  const inSameFolder = classes.filter((testClass) => testClass.file.startsWith(folder));
  if (inSameFolder.length > 0) return inSameFolder;
  const module = file.slice(integrationTestsFolder.length + 1).split("/")[0];
  return classes.filter((testClass) => testClass.module === module);
}
