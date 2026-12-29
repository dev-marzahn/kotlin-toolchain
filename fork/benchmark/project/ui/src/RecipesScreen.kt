package recipes.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import recipes.logic.deviceLanguage

@Composable
fun RecipesScreen(presenter: RecipeListPresenter) {
    Column {
        Text("Recipes (${deviceLanguage()}, ${inputHint()})")
        val selected = presenter.selected
        if (selected == null) {
            presenter.summaries.forEachIndexed { index, summary ->
                RecipeCard(summary, onClick = { presenter.select(index) })
            }
        } else {
            RecipeDetails(selected, presenter::changeServings, presenter::close)
        }
    }
}
