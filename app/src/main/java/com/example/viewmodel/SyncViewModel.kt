package com.example.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.PreferencesRepository
import com.example.sync.SyncCoordinator
import com.example.sync.SyncTargetState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CloudAuthUiState(
    val isSignedIn: Boolean = false,
    val email: String? = null,
    val displayName: String? = null,
    val isSigningIn: Boolean = false,
    val authError: String? = null,
)

class SyncViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val syncCoordinator: SyncCoordinator,
) : ViewModel() {

    private val auth = Firebase.auth
    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val user = firebaseAuth.currentUser
        _authState.update {
            CloudAuthUiState(
                isSignedIn = user != null,
                email = user?.email,
                displayName = user?.displayName,
                isSigningIn = false,
                authError = null,
            )
        }
    }

    private val _authState = MutableStateFlow(
        auth.currentUser.let { user ->
            CloudAuthUiState(
                isSignedIn = user != null,
                email = user?.email,
                displayName = user?.displayName,
            )
        }
    )
    val authState: StateFlow<CloudAuthUiState> = _authState.asStateFlow()

    val cloudState: StateFlow<SyncTargetState> = syncCoordinator.cloudState
    val syncthingState: StateFlow<SyncTargetState> = syncCoordinator.syncthingState

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        auth.addAuthStateListener(authListener)
    }

    override fun onCleared() {
        auth.removeAuthStateListener(authListener)
        super.onCleared()
    }

    fun triggerSyncOnAppOpen() {
        syncCoordinator.triggerSyncOnAppOpen()
    }

    fun setSigningIn(active: Boolean) {
        _authState.update { it.copy(isSigningIn = active, authError = if (active) null else it.authError) }
    }

    fun onGoogleSignInSuccess() {
        val user = auth.currentUser
        _authState.value = CloudAuthUiState(
            isSignedIn = user != null,
            email = user?.email,
            displayName = user?.displayName,
            isSigningIn = false,
            authError = null,
        )
        _statusMessage.value = "Cloud Backup connected"
        syncCoordinator.syncCloudNow()
    }

    fun onGoogleSignInError(message: String) {
        _authState.update { it.copy(isSigningIn = false, authError = message) }
        _statusMessage.value = message
    }

    fun onGoogleSignInCancelled() {
        _authState.update { it.copy(isSigningIn = false) }
    }

    fun onCloudSignedOutComplete() {
        syncCoordinator.onCloudSignedOut()
        _authState.value = CloudAuthUiState(isSignedIn = false)
        _statusMessage.value = "Signed out of Cloud Backup"
    }

    fun onSyncthingFolderPicked(uri: Uri) {
        val label = syncCoordinator.syncthingEngine.persistFolderPermission(uri)
        viewModelScope.launch {
            preferencesRepository.setSyncthingFolder(uri.toString(), label)
            _statusMessage.value = "Connected Syncthing folder \"$label\""
            syncCoordinator.syncSyncthingNow()
        }
    }

    fun disconnectSyncthing(currentUri: String) {
        syncCoordinator.syncthingEngine.releaseFolderPermission(currentUri)
        viewModelScope.launch {
            preferencesRepository.clearSyncthingFolder()
            syncCoordinator.onSyncthingDisconnected()
            _statusMessage.value = "Syncthing folder disconnected"
        }
    }

    fun setCloudAutoSync(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setCloudAutoSync(enabled) }
    }

    fun setCloudIncludePhotos(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setCloudIncludePhotos(enabled) }
    }

    fun setSyncthingAutoSync(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setSyncthingAutoSync(enabled) }
    }

    fun setSyncthingIncludeAttachments(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setSyncthingIncludeAttachments(enabled) }
    }

    fun syncCloudNow() {
        syncCoordinator.syncCloudNow()
    }

    fun syncSyncthingNow() {
        syncCoordinator.syncSyncthingNow()
    }

    fun syncAllNow() {
        syncCoordinator.syncAllNow()
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    companion object {
        fun factory(
            preferencesRepository: PreferencesRepository,
            syncCoordinator: SyncCoordinator,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return SyncViewModel(preferencesRepository, syncCoordinator) as T
            }
        }
    }
}
