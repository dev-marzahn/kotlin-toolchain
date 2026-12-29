package recipes.android

import android.app.Application
import org.koin.core.Koin
import org.koin.core.context.startKoin
import recipes.ui.uiModule

class RecipesApplication : Application() {
    lateinit var koin: Koin
        private set

    override fun onCreate() {
        super.onCreate()
        koin = startKoin { modules(uiModule) }.koin
    }
}
