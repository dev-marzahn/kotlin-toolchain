package recipes.ui

import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals

class RecipeListPresenterTest {
    private val presenter = koinApplication { modules(uiModule) }.koin.get<RecipeListPresenter>()

    @Test
    fun `a selected recipe is scaled to the chosen servings`() {
        presenter.select(0)
        presenter.changeServings(8)
        assertEquals(800.0, presenter.selected?.ingredients?.first()?.grams)
    }

    @Test
    fun `each recipe has a summary`() {
        assertEquals(RecipeSummary("Porridge", "1 serving, 2 ingredients"), presenter.summaries.last())
    }
}
