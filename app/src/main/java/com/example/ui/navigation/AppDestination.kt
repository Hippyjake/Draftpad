package com.example.ui.navigation

enum class HomeTab(val label: String) {
    NOTES("Notes"),
    SEARCH("Search"),
    TASKS("Tasks"),
    INDEX("Index"),
    GRAPH("Graph"),
}

sealed interface AppScreen {
    data class Home(val tab: HomeTab = HomeTab.NOTES) : AppScreen
    data class Editor(val noteId: String) : AppScreen
    data object Settings : AppScreen
    data object Templates : AppScreen
}
