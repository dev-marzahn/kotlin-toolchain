package recipes.logic

interface RecipeBook {
    val recipes: List<Recipe>
}

class BundledRecipeBook : RecipeBook {
    override val recipes: List<Recipe> = listOf(
        Recipe("Flatbread", 4, listOf(Ingredient("Flour", 400.0), Ingredient("Water", 250.0), Ingredient("Salt", 8.0))),
        Recipe("Tomato soup", 2, listOf(Ingredient("Tomatoes", 800.0), Ingredient("Onion", 120.0))),
        Recipe("Porridge", 1, listOf(Ingredient("Oats", 50.0), Ingredient("Milk", 300.0))),
    )
}
