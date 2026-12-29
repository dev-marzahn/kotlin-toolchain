package recipes.logic

import kotlin.math.roundToInt

fun formatAmount(amount: Number): String = "${amount.toDouble().roundToInt()} g"

fun shoppingLine(ingredient: Ingredient): String = "${ingredient.name}: ${formatAmount(ingredient.grams)}"
