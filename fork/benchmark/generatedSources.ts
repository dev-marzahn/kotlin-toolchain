type SourceFile = { path: string; content: string };

const layers: ((name: string) => SourceFile)[] = [mealPlan, mealPlanStore, mealPlanPresenter, mealPlanScreen];

export function generatedSources(count: number): SourceFile[] {
  return Array.from({ length: count }, (_, index) =>
    layers[index % layers.length](`MealPlan${Math.floor(index / layers.length)}`),
  );
}

function mealPlan(name: string): SourceFile {
  return {
    path: `logic/src/generated/${name}.kt`,
    content: `package recipes.logic.generated

import recipes.logic.Ingredient
import recipes.logic.Recipe

enum class ${name}Day { Monday, Tuesday, Wednesday, Thursday, Friday, Saturday, Sunday }

data class ${name}Entry(val day: ${name}Day, val recipe: Recipe, val done: Boolean = false)

data class ${name}(val entries: List<${name}Entry> = emptyList()) {
    val openEntries: List<${name}Entry> get() = entries.filterNot { it.done }

    fun with(entry: ${name}Entry): ${name} = copy(entries = (entries + entry).sortedBy { it.day })

    fun without(day: ${name}Day): ${name} = copy(entries = entries.filter { it.day != day })

    fun shoppingList(): List<Ingredient> = openEntries
        .flatMap { it.recipe.ingredients }
        .groupBy { it.name }
        .map { (name, ingredients) -> Ingredient(name, ingredients.sumOf { it.grams }) }
        .sortedBy { it.name }
}

sealed interface ${name}Change {
    data class Added(val entry: ${name}Entry) : ${name}Change
    data class Removed(val day: ${name}Day) : ${name}Change
    data object Cleared : ${name}Change
}

fun ${name}.after(change: ${name}Change): ${name} = when (change) {
    is ${name}Change.Added -> with(change.entry)
    is ${name}Change.Removed -> without(change.day)
    ${name}Change.Cleared -> ${name}()
}
`,
  };
}

function mealPlanStore(name: string): SourceFile {
  return {
    path: `logic/src/generated/${name}Store.kt`,
    content: `package recipes.logic.generated

import recipes.logic.RecipeBook
import recipes.logic.ServingScaler
import recipes.logic.shoppingLine

interface ${name}Store {
    val plan: ${name}
    fun apply(change: ${name}Change)
}

class InMemory${name}Store(private val book: RecipeBook, private val scaler: ServingScaler) : ${name}Store {
    private val history = ArrayDeque<${name}>()

    override var plan: ${name} = ${name}()
        private set

    override fun apply(change: ${name}Change) {
        history.addLast(plan)
        plan = plan.after(change)
    }

    fun undo() {
        plan = history.removeLastOrNull() ?: return
    }

    fun fill(servings: Int) {
        ${name}Day.entries.zip(book.recipes).forEach { (day, recipe) ->
            apply(${name}Change.Added(${name}Entry(day, scaler.scale(recipe, servings))))
        }
    }

    fun shoppingLines(): List<String> = plan.shoppingList().map(::shoppingLine)
}
`,
  };
}

function mealPlanPresenter(name: string): SourceFile {
  return {
    path: `ui/src/generated/${name}Presenter.kt`,
    content: `package recipes.ui.generated

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import recipes.logic.generated.InMemory${name}Store
import recipes.logic.generated.${name}
import recipes.logic.generated.${name}Change
import recipes.logic.generated.${name}Day
import recipes.ui.servingsLabel

data class ${name}State(val plan: ${name}, val servings: Int, val showsShoppingList: Boolean = false) {
    val title: String get() = "Plan for " + servingsLabel(servings)
}

class ${name}Presenter(private val store: InMemory${name}Store) {
    var state: ${name}State by mutableStateOf(${name}State(store.plan, servings = 2))
        private set

    val shoppingLines: List<String> get() = store.shoppingLines()

    fun fill() {
        store.fill(state.servings)
        refresh()
    }

    fun remove(day: ${name}Day) {
        store.apply(${name}Change.Removed(day))
        refresh()
    }

    fun undo() {
        store.undo()
        refresh()
    }

    fun toggleShoppingList() {
        state = state.copy(showsShoppingList = !state.showsShoppingList)
    }

    private fun refresh() {
        state = state.copy(plan = store.plan)
    }
}
`,
  };
}

function mealPlanScreen(name: string): SourceFile {
  return {
    path: `ui/src/generated/${name}Screen.kt`,
    content: `package recipes.ui.generated

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import recipes.logic.generated.${name}Entry
import recipes.ui.RecipeCard
import recipes.ui.summaryOf

@Composable
fun ${name}Screen(presenter: ${name}Presenter, modifier: Modifier = Modifier) {
    Column(modifier.padding(16.dp)) {
        ${name}Header(presenter.state, presenter::fill, presenter::undo, presenter::toggleShoppingList)
        if (presenter.state.showsShoppingList) {
            presenter.shoppingLines.forEach { Text(it) }
        } else {
            presenter.state.plan.entries.forEach { entry ->
                ${name}Row(entry, onRemove = { presenter.remove(entry.day) })
            }
        }
    }
}

@Composable
private fun ${name}Header(state: ${name}State, onFill: () -> Unit, onUndo: () -> Unit, onToggle: () -> Unit) {
    Column {
        Text(state.title)
        Row {
            Button(onClick = onFill) { Text("Fill") }
            Button(onClick = onUndo) { Text("Undo") }
            Button(onClick = onToggle) { Text(if (state.showsShoppingList) "Plan" else "Shopping list") }
        }
    }
}

@Composable
private fun ${name}Row(entry: ${name}Entry, onRemove: () -> Unit) {
    Column {
        Text(entry.day.name)
        RecipeCard(summaryOf(entry.recipe), onClick = onRemove)
    }
}
`,
  };
}
