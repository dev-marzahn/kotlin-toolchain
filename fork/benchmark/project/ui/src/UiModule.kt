package recipes.ui

import org.koin.dsl.module
import org.koin.plugin.module.dsl.single
import recipes.logic.logicModule

val uiModule = module {
    includes(logicModule)
    single<RecipeListPresenter>()
}
