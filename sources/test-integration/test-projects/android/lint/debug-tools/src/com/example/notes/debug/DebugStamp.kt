package com.example.notes.debug

import java.text.SimpleDateFormat
import java.util.Date

fun debugStamp(date: Date): String = SimpleDateFormat("yyyy-MM-dd").format(date)
