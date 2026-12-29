package recipes.ui

import android.content.Intent
import recipes.logic.Recipe
import recipes.logic.shoppingLine

fun shareIntent(recipe: Recipe): Intent = Intent(Intent.ACTION_SEND)
    .setType("text/plain")
    .putExtra(Intent.EXTRA_TEXT, recipe.ingredients.joinToString("\n", transform = ::shoppingLine))
