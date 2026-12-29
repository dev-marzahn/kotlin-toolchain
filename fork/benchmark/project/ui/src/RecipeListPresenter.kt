package recipes.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import recipes.logic.Recipe
import recipes.logic.RecipeBook
import recipes.logic.ServingScaler

class RecipeListPresenter(private val book: RecipeBook, private val scaler: ServingScaler) {
    var selected: Recipe? by mutableStateOf(null)
        private set

    val summaries: List<RecipeSummary> get() = book.recipes.map(::summaryOf)

    fun select(index: Int) {
        selected = book.recipes[index]
    }

    fun changeServings(servings: Int) {
        selected = selected?.let { scaler.scale(it, servings) }
    }

    fun close() {
        selected = null
    }
}
