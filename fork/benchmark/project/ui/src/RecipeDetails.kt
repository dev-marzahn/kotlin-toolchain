package recipes.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import recipes.logic.Recipe
import recipes.logic.shoppingLine

@Composable
fun RecipeDetails(recipe: Recipe, onServingsChange: (Int) -> Unit, onClose: () -> Unit) {
    Column {
        Text(recipe.title)
        Row {
            Button(onClick = { onServingsChange(recipe.servings - 1) }, enabled = recipe.servings > 1) { Text("Fewer") }
            Text(servingsLabel(recipe.servings))
            Button(onClick = { onServingsChange(recipe.servings + 1) }) { Text("More") }
        }
        recipe.ingredients.forEach { Text(shoppingLine(it)) }
        Button(onClick = onClose) { Text("Close") }
    }
}
