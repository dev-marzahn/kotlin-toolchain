package recipes.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun RecipeCard(summary: RecipeSummary, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(8.dp).clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Text(summary.title)
            Text(summary.details)
        }
    }
}
