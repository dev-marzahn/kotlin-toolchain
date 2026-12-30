package com.example.database

import java.sql.DriverManager

fun sqliteVersion(): String =
    DriverManager.getConnection("jdbc:sqlite::memory:").use { connection ->
        connection.createStatement().executeQuery("select sqlite_version()").use { it.getString(1) }
    }
