package com.example.notes

import android.app.Activity
import android.os.Bundle
import android.widget.TextView
import com.example.notes.common.describeCount

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.main)
        findViewById<TextView>(R.id.count).text = "Saved: " + describeCount(3)
    }
}
