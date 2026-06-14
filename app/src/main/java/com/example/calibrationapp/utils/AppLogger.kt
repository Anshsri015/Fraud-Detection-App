package com.example.calibrationapp.utils

import java.text.SimpleDateFormat
import java.util.*

object AppLogger {

    private val logs = mutableListOf<String>()
    private val sdf = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())

    fun d(tag: String, msg: String) {
        logs.add("[${sdf.format(Date())}] D/$tag: $msg")
    }

    fun e(tag: String, msg: String) {
        logs.add("[${sdf.format(Date())}] E/$tag: $msg")
    }

    fun section(title: String) {
        logs.add("")
        logs.add("--- $title ---")
    }

    fun clear() = logs.clear()

    fun getReport(): String = logs.joinToString("\n")
}