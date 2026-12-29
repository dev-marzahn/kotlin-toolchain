package recipes.desktop

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import org.koin.core.context.startKoin
import recipes.ui.RecipesScreen
import recipes.ui.uiModule
import recipes.ui.windowTitle

fun main() {
    val koin = startKoin { modules(uiModule) }.koin
    application {
        Window(onCloseRequest = ::exitApplication, title = windowTitle(koin.get())) {
            RecipesScreen(koin.get())
        }
    }
}
