package recipes.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import recipes.ui.RecipeListPresenter
import recipes.ui.RecipesScreen
import recipes.ui.shareIntent

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val presenter = (application as RecipesApplication).koin.get<RecipeListPresenter>()
        setContent {
            Column {
                RecipesScreen(presenter)
                presenter.selected?.let { recipe ->
                    Button(onClick = { startActivity(shareIntent(recipe)) }) { Text("Share") }
                }
            }
        }
    }
}
