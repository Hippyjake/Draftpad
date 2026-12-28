package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferences
import com.example.data.PreferencesRepository
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val preferencesRepository: PreferencesRepository,
) : ViewModel() {

    val preferences: StateFlow<AppPreferences> = preferencesRepository.preferences
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = AppPreferences(),
        )

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch {
        preferencesRepository.setThemeMode(mode)
    }

    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.setDynamicColor(enabled)
    }

    fun setEditorFontSize(sizeSp: Int) = viewModelScope.launch {
        preferencesRepository.setEditorFontSize(sizeSp)
    }

    fun setShowLineNumbers(show: Boolean) = viewModelScope.launch {
        preferencesRepository.setShowLineNumbers(show)
    }

    fun setWordWrap(wrap: Boolean) = viewModelScope.launch {
        preferencesRepository.setWordWrap(wrap)
    }

    fun setAutoSave(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.setAutoSave(enabled)
    }

    fun setIndentSpaces(spaces: Int) = viewModelScope.launch {
        preferencesRepository.setIndentSpaces(spaces)
    }

    fun setShowReadingStats(show: Boolean) = viewModelScope.launch {
        preferencesRepository.setShowReadingStats(show)
    }

    fun setShowCodeLineNumbers(show: Boolean) = viewModelScope.launch {
        preferencesRepository.setShowCodeLineNumbers(show)
    }

    fun setDefaultCollection(collection: String) = viewModelScope.launch {
        preferencesRepository.setDefaultCollection(collection)
    }

    fun setAutoUpdateLinksOnRename(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.setAutoUpdateLinksOnRename(enabled)
    }

    companion object {
        fun factory(preferencesRepository: PreferencesRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SettingsViewModel(preferencesRepository) as T
                }
            }
    }
}
