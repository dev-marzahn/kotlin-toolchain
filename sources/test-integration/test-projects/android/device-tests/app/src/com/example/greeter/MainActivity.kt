package com.example.greeter

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.example.greeting.greetingFor

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val greeting = TextView(this)
        val button = Button(this).apply {
            text = "Greet"
            setOnClickListener { greeting.text = greetingFor(getString(R.string.app_name)) }
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(button)
            addView(greeting)
        }
        setContentView(content)
    }
}
