package com.procam.studio.gallery

import android.app.Application
import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GalleryUiState(
    val allItems: List<GalleryMediaItem> = emptyList(),
    val filter: GalleryFilter = GalleryFilter.ALL,
    val isLoading: Boolean = false,
    val statusMessage: String? = null,
    val pendingIntentSender: IntentSender? = null,
    val pendingActionType: PendingActionType? = null
) {
    val filteredItems: List<GalleryMediaItem>
        get() = when (filter) {
            GalleryFilter.ALL -> allItems
            GalleryFilter.PHOTOS -> allItems.filter { !it.isVideo }
            GalleryFilter.VIDEOS -> allItems.filter { it.isVideo }
        }
}

enum class PendingActionType {
    DELETE,
    RENAME
}

class GalleryViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext

    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    private var pendingRenameItem: GalleryMediaItem? = null
    private var pendingRenameName: String? = null

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val loaded = withContext(Dispatchers.IO) {
                GalleryRepository.loadAllMedia(appContext)
            }
            _uiState.update { it.copy(allItems = loaded, isLoading = false) }
        }
    }

    fun setFilter(filter: GalleryFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun findByUri(uri: Uri): GalleryMediaItem? {
        return _uiState.value.allItems.firstOrNull { it.uri == uri }
    }

    fun deleteItem(item: GalleryMediaItem, onDeleted: () -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                GalleryRepository.deleteMedia(appContext, item)
            }
            when (result) {
                is MediaMutationResult.Success -> {
                    _uiState.update { it.copy(statusMessage = "Deleted ${item.displayName}") }
                    refresh()
                    onDeleted()
                }
                is MediaMutationResult.NeedsPermission -> {
                    _uiState.update {
                        it.copy(
                            pendingIntentSender = result.intentSender,
                            pendingActionType = PendingActionType.DELETE
                        )
                    }
                }
                is MediaMutationResult.Error -> {
                    _uiState.update { it.copy(statusMessage = result.message) }
                }
            }
        }
    }

    fun renameItem(item: GalleryMediaItem, newName: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                GalleryRepository.renameMedia(appContext, item, newName)
            }
            when (result) {
                is MediaMutationResult.Success -> {
                    _uiState.update { it.copy(statusMessage = "Renamed successfully") }
                    refresh()
                }
                is MediaMutationResult.NeedsPermission -> {
                    pendingRenameItem = item
                    pendingRenameName = newName
                    _uiState.update {
                        it.copy(
                            pendingIntentSender = result.intentSender,
                            pendingActionType = PendingActionType.RENAME
                        )
                    }
                }
                is MediaMutationResult.Error -> {
                    _uiState.update { it.copy(statusMessage = result.message) }
                }
            }
        }
    }

    fun onPermissionResult(granted: Boolean, onDeletedAfterGrant: () -> Unit) {
        val actionType = _uiState.value.pendingActionType
        _uiState.update { it.copy(pendingIntentSender = null, pendingActionType = null) }

        if (!granted) {
            pendingRenameItem = null
            pendingRenameName = null
            _uiState.update { it.copy(statusMessage = "Permission cancelled") }
            return
        }

        when (actionType) {
            PendingActionType.DELETE -> {
                _uiState.update { it.copy(statusMessage = "Media deleted") }
                refresh()
                onDeletedAfterGrant()
            }
            PendingActionType.RENAME -> {
                val item = pendingRenameItem
                val name = pendingRenameName
                pendingRenameItem = null
                pendingRenameName = null
                if (item != null && name != null) {
                    renameItem(item, name)
                }
            }
            null -> Unit
        }
    }

    fun exportItem(item: GalleryMediaItem) {
        viewModelScope.launch {
            val path = withContext(Dispatchers.IO) {
                GalleryRepository.exportToDownloads(appContext, item)
            }
            _uiState.update {
                it.copy(
                    statusMessage = if (path != null) "Exported to $path" else "Export failed"
                )
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}
