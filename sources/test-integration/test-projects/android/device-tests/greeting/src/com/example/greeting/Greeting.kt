package com.example.greeting

import android.text.TextUtils

fun greetingFor(name: String): String = if (TextUtils.isEmpty(name)) "Hello" else "Hello from $name"
