package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import com.github.codeworkscreativehub.fuzzywuzzy.FuzzyFinder

object WidgetSearch {

    /** An app's widgets that match [query]: all of them if the app's own name matches. */
    fun <T> matches(query: String, appName: String, widgets: List<T>, widgetName: (T) -> String): List<T> =
        if (query.isBlank() || FuzzyFinder.isMatch(appName, query)) widgets
        else widgets.filter { FuzzyFinder.isMatch(widgetName(it), query) }
}
