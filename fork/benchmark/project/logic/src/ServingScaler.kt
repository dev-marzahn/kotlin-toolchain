package recipes.logic

class ServingScaler {
    fun scale(recipe: Recipe, servings: Int): Recipe {
        require(servings > 0) { "A recipe needs at least one serving" }
        val factor = servings.toDouble() / recipe.servings
        return recipe.copy(
            servings = servings,
            ingredients = recipe.ingredients.map { it.copy(grams = it.grams * factor) },
        )
    }
}
