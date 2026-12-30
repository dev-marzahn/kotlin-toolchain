package com.example.variants

import android.app.Activity
import android.os.Bundle
import android.widget.TextView
import com.example.variants.common.commonText

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val texts = listOf(commonText()) + VariantTexts.all
        setContentView(TextView(this).apply { text = texts.joinToString("\n") })
    }
}
