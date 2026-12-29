package recipes.logic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ServingScalerTest {
    private val recipe = Recipe("Dough", 2, listOf(Ingredient("Flour", 300.0)))

    @Test
    fun `twice the servings need twice the ingredients`() {
        assertEquals(listOf(Ingredient("Flour", 600.0)), ServingScaler().scale(recipe, 4).ingredients)
    }

    @Test
    fun `no servings are refused`() {
        assertFailsWith<IllegalArgumentException> { ServingScaler().scale(recipe, 0) }
    }
}
