package com.conversor.clases

internal object ResultGeneration {
    const val PREFS = "ui_processing"
    const val KEY = "result_generation"
    fun matches(expected: String?, actual: String?): Boolean =
        expected != null && actual != null && expected == actual &&
            expected.matches(Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"))
}
