package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import com.github.codeworkscreativehub.fuzzywuzzy.FuzzyFinder

/** Searches names prepared with [normalize], so that typing doesn't prepare every name again. */
object WidgetSearch {

    /** [text] without case, accents and spaces. */
    fun normalize(text: String): String = FuzzyFinder.normalizeString(text)

    /** An app's widgets that match [query]: all of them if the app's own name matches. All names must be normalized. */
    fun <T> matches(query: String, appName: String, widgets: List<T>, widgetName: (T) -> String): List<T> =
        if (query in appName) widgets else widgets.filter { query in widgetName(it) }
}
