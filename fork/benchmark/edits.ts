import { readFileSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";

type Edit = (project: string) => void;

export const edits: Record<string, Edit> = {
  "function body": replaceIn("ui/src/ServingsLabel.kt", '"1 serving"', '"One serving"'),
  "signature used in another file": replaceIn(
    "ui/src/ServingsLabel.kt",
    "servingsLabel(count: Int)",
    "servingsLabel(count: Int, approximate: Boolean = false)",
  ),
  "constructor of a class Koin creates": replaceIn(
    "ui/src/RecipeListPresenter.kt",
    "private val book: RecipeBook, private val scaler: ServingScaler",
    "private val scaler: ServingScaler, private val book: RecipeBook",
  ),
  "data class passed to composables": replaceIn(
    "ui/src/RecipeSummary.kt",
    "val details: String)",
    "val details: String) {\n    var opened: Boolean = false\n}",
  ),
  "class in the logic module": replaceIn(
    "logic/src/Recipe.kt",
    "val ingredients: List<Ingredient>)",
    "val ingredients: List<Ingredient>, val note: String? = null)",
  ),
  "body in the logic module": replaceIn("logic/src/Amounts.kt", '} g"', '} grams"'),
  "desktop-only file": replaceIn("ui/src@jvm/WindowTitle.kt", "Recipes: ", "Recipe book: "),
  "Android-only file": replaceIn("ui/src@android/ShareText.kt", "text/plain", "text/markdown"),
  "new file": write(
    "logic/src/ExactAmounts.kt",
    'package recipes.logic\n\nfun formatAmount(amount: Double): String = "$amount g"\n',
  ),
  "deleted file": (project) => rmSync(join(project, "logic/src/ExactAmounts.kt")),
  "Koin module": replaceIn(
    "ui/src/UiModule.kt",
    "val uiModule = module {",
    "class RecipeSearch(val presenter: RecipeListPresenter)\n\nval uiModule = module {\n    single<RecipeSearch>()",
  ),
};

export function replaceIn(path: string, from: string, to: string): Edit {
  return (project) => {
    const file = join(project, path);
    const before = readFileSync(file, "utf8");
    if (!before.includes(from)) throw new Error(`${path} does not contain ${from}`);
    writeFileSync(
      file,
      before.replace(from, () => to),
    );
  };
}

function write(path: string, content: string): Edit {
  return (project) => writeFileSync(join(project, path), content);
}
