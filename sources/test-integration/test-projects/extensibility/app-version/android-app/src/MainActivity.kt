package com.example.app

import android.app.Activity
import android.os.Bundle
import com.example.library.greeting

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = greeting()
    }
}
