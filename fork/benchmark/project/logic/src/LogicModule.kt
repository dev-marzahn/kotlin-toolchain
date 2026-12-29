package recipes.logic

import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

val logicModule = module {
    single<BundledRecipeBook>() bind RecipeBook::class
    single<ServingScaler>()
}
