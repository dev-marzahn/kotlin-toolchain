package recipes.ui

import recipes.logic.RecipeBook

fun windowTitle(book: RecipeBook): String = "Recipes: ${book.recipes.size}"
