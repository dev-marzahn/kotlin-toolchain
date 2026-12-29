package recipes.ui

fun servingsLabel(count: Int): String = if (count == 1) "1 serving" else "$count servings"
