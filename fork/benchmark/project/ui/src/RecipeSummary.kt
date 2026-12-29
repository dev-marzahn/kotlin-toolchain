package recipes.ui

import recipes.logic.Recipe

data class RecipeSummary(val title: String, val details: String)

fun summaryOf(recipe: Recipe): RecipeSummary =
    RecipeSummary(recipe.title, "${servingsLabel(recipe.servings)}, ${recipe.ingredients.size} ingredients")
