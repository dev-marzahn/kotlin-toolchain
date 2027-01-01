package com.example.counter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.greeting.greetingFor

internal fun labelOf(count: Int): String = "Tapped $count times"

class CounterActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Counter() }
    }
}

@Composable
private fun Counter() {
    var count by remember { mutableIntStateOf(0) }
    Column(Modifier.safeDrawingPadding()) {
        BasicText(greetingFor("Counter"))
        BasicText("Count", Modifier.clickable { count++ })
        BasicText(labelOf(count))
    }
}
