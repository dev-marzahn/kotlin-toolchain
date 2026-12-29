package recipes.logic

data class Recipe(val title: String, val servings: Int, val ingredients: List<Ingredient>)

data class Ingredient(val name: String, val grams: Double)
