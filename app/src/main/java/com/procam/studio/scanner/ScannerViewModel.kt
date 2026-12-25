package com.procam.studio.scanner

import android.app.Application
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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ScannerUiState(
    val documents: List<ScannedDocument> = emptyList(),
    val activeDocumentId: String? = null,
    val activePageIndex: Int = 0,
    val retakePageId: String? = null,
    val searchQuery: String = "",
    val sortOrder: DocSortOrder = DocSortOrder.DATE_DESC,
    val selectedMergeDocIds: Set<String> = emptySet(),
    val isMergeMode: Boolean = false,
    val isProcessing: Boolean = false,
    val statusMessage: String? = null,
    val previewPdfFile: File? = null
) {
    val activeDocument: ScannedDocument?
        get() = documents.firstOrNull { it.id == activeDocumentId }

    val activePage: ScannedPage?
        get() = activeDocument?.pages?.getOrNull(activePageIndex)

    val filteredDocuments: List<ScannedDocument>
        get() {
            val query = searchQuery.trim().lowercase(Locale.US)
            val filtered = if (query.isBlank()) documents else {
                documents.filter { it.name.lowercase(Locale.US).contains(query) }
            }
            return when (sortOrder) {
                DocSortOrder.DATE_DESC -> filtered.sortedByDescending { it.updatedAtMs }
                DocSortOrder.DATE_ASC -> filtered.sortedBy { it.updatedAtMs }
                DocSortOrder.NAME_ASC -> filtered.sortedBy { it.name.lowercase(Locale.US) }
                DocSortOrder.NAME_DESC -> filtered.sortedByDescending { it.name.lowercase(Locale.US) }
            }
        }
}

class ScannerViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext

    private val _uiState = MutableStateFlow(ScannerUiState())
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

    init {
        loadAllDocuments()
    }

    fun loadAllDocuments() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                DocumentStorage.loadDocuments(appContext)
            }
            _uiState.update { it.copy(documents = loaded) }
        }
    }

    fun startNewDocumentSession() {
        _uiState.update {
            it.copy(
                activeDocumentId = null,
                activePageIndex = 0,
                retakePageId = null
            )
        }
    }

    fun openDocumentForEditing(docId: String, pageIndex: Int = 0) {
        _uiState.update {
            it.copy(
                activeDocumentId = docId,
                activePageIndex = pageIndex,
                retakePageId = null
            )
        }
    }

    fun prepareRetakePage(pageId: String) {
        _uiState.update { it.copy(retakePageId = pageId) }
    }

    fun setActivePageIndex(index: Int) {
        val doc = _uiState.value.activeDocument ?: return
        if (index in doc.pages.indices) {
            _uiState.update { it.copy(activePageIndex = index) }
        }
    }

    /**
     * Adds a captured file (or replaces a retaken page), runs Auto Edge Detection + Perspective + Auto Enhance.
     */
    fun ingestCapturedFile(tempFile: File, onReadyToEdit: () -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true) }
            val resultDocAndIndex = withContext(Dispatchers.IO) {
                val state = _uiState.value
                val docId = state.activeDocumentId ?: UUID.randomUUID().toString()
                val pageId = state.retakePageId ?: UUID.randomUUID().toString()
                val (origFile, procFile) = DocumentStorage.createPageFiles(appContext, docId, pageId)

                tempFile.copyTo(origFile, overwrite = true)
                if (tempFile.exists()) tempFile.delete()

                val bmp = DocumentImageProcessor.loadOrientedBitmap(origFile.absolutePath, 2000)
                if (bmp == null) return@withContext null

                val detectedQuad = DocumentImageProcessor.detectDocumentQuad(bmp)
                val initialState = DocPageEditState(
                    quad = detectedQuad,
                    enhanceMode = DocEnhanceMode.AUTO_ENHANCE
                )
                val processed = DocumentImageProcessor.processPage(bmp, initialState, applyPerspective = true)
                DocumentStorage.saveBitmapToFile(processed, procFile, quality = 92)
                processed.recycle()
                bmp.recycle()

                val newPage = ScannedPage(
                    id = pageId,
                    originalPath = origFile.absolutePath,
                    processedPath = procFile.absolutePath,
                    editState = initialState
                )

                val currentDocs = _uiState.value.documents.toMutableList()
                val existingIdx = currentDocs.indexOfFirst { it.id == docId }
                val targetPageIndex: Int

                if (existingIdx >= 0) {
                    val existing = currentDocs[existingIdx]
                    val updatedPages = existing.pages.toMutableList()
                    val replaceIdx = updatedPages.indexOfFirst { it.id == pageId }
                    if (replaceIdx >= 0) {
                        updatedPages[replaceIdx] = newPage
                        targetPageIndex = replaceIdx
                    } else {
                        updatedPages.add(newPage)
                        targetPageIndex = updatedPages.lastIndex
                    }
                    currentDocs[existingIdx] = existing.copy(
                        pages = updatedPages,
                        updatedAtMs = System.currentTimeMillis()
                    )
                } else {
                    val defaultName = "Scan_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())}"
                    currentDocs.add(
                        0,
                        ScannedDocument(
                            id = docId,
                            name = defaultName,
                            pages = listOf(newPage)
                        )
                    )
                    targetPageIndex = 0
                }

                DocumentStorage.saveDocuments(appContext, currentDocs)
                Triple(currentDocs.toList(), docId, targetPageIndex)
            }

            if (resultDocAndIndex != null) {
                val (docs, docId, pageIdx) = resultDocAndIndex
                _uiState.update {
                    it.copy(
                        documents = docs,
                        activeDocumentId = docId,
                        activePageIndex = pageIdx,
                        retakePageId = null,
                        isProcessing = false
                    )
                }
                onReadyToEdit()
            } else {
                _uiState.update { it.copy(isProcessing = false, statusMessage = "Failed to process scan") }
            }
        }
    }

    fun importGalleryUris(uris: List<Uri>, onReadyToEdit: () -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true) }
            val result = withContext(Dispatchers.IO) {
                val state = _uiState.value
                val docId = state.activeDocumentId ?: UUID.randomUUID().toString()
                val newPages = mutableListOf<ScannedPage>()

                for (uri in uris) {
                    val pageId = UUID.randomUUID().toString()
                    val (origFile, procFile) = DocumentStorage.createPageFiles(appContext, docId, pageId)
                    if (!DocumentStorage.copyUriToFile(appContext, uri, origFile)) continue

                    val bmp = DocumentImageProcessor.loadOrientedBitmap(origFile.absolutePath, 2000) ?: continue
                    val quad = DocumentImageProcessor.detectDocumentQuad(bmp)
                    val editState = DocPageEditState(quad = quad, enhanceMode = DocEnhanceMode.AUTO_ENHANCE)
                    val processed = DocumentImageProcessor.processPage(bmp, editState, applyPerspective = true)
                    DocumentStorage.saveBitmapToFile(processed, procFile, quality = 92)
                    processed.recycle()
                    bmp.recycle()

                    newPages.add(
                        ScannedPage(
                            id = pageId,
                            originalPath = origFile.absolutePath,
                            processedPath = procFile.absolutePath,
                            editState = editState
                        )
                    )
                }

                if (newPages.isEmpty()) return@withContext null

                val currentDocs = _uiState.value.documents.toMutableList()
                val existingIdx = currentDocs.indexOfFirst { it.id == docId }
                val targetIndex: Int
                if (existingIdx >= 0) {
                    val existing = currentDocs[existingIdx]
                    val combined = existing.pages + newPages
                    currentDocs[existingIdx] = existing.copy(pages = combined, updatedAtMs = System.currentTimeMillis())
                    targetIndex = combined.lastIndex
                } else {
                    val defaultName = "Doc_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())}"
                    currentDocs.add(0, ScannedDocument(id = docId, name = defaultName, pages = newPages))
                    targetIndex = 0
                }
                DocumentStorage.saveDocuments(appContext, currentDocs)
                Triple(currentDocs.toList(), docId, targetIndex)
            }

            if (result != null) {
                val (docs, docId, pageIdx) = result
                _uiState.update {
                    it.copy(
                        documents = docs,
                        activeDocumentId = docId,
                        activePageIndex = pageIdx,
                        isProcessing = false,
                        statusMessage = "Imported ${uris.size} page(s)"
                    )
                }
                onReadyToEdit()
            } else {
                _uiState.update { it.copy(isProcessing = false, statusMessage = "Could not import selected image(s)") }
            }
        }
    }

    fun savePageEdit(pageId: String, newEditState: DocPageEditState) {
        val doc = _uiState.value.activeDocument ?: return
        val page = doc.pages.firstOrNull { it.id == pageId } ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true) }
            val updatedDocs = withContext(Dispatchers.IO) {
                val origBmp = DocumentImageProcessor.loadOrientedBitmap(page.originalPath, 2200)
                if (origBmp != null) {
                    val processed = DocumentImageProcessor.processPage(origBmp, newEditState, applyPerspective = true)
                    DocumentStorage.saveBitmapToFile(processed, File(page.processedPath), quality = 93)
                    processed.recycle()
                    origBmp.recycle()
                }
                val docs = _uiState.value.documents.map { d ->
                    if (d.id == doc.id) {
                        d.copy(
                            updatedAtMs = System.currentTimeMillis(),
                            pages = d.pages.map { p ->
                                if (p.id == pageId) p.copy(editState = newEditState) else p
                            }
                        )
                    } else d
                }
                DocumentStorage.saveDocuments(appContext, docs)
                docs
            }
            _uiState.update {
                it.copy(
                    documents = updatedDocs,
                    isProcessing = false,
                    statusMessage = "Page saved"
                )
            }
        }
    }

    fun movePage(fromIndex: Int, toIndex: Int) {
        val doc = _uiState.value.activeDocument ?: return
        if (fromIndex !in doc.pages.indices || toIndex !in doc.pages.indices || fromIndex == toIndex) return

        val reordered = doc.pages.toMutableList().apply {
            val item = removeAt(fromIndex)
            add(toIndex, item)
        }
        val updatedDocs = _uiState.value.documents.map {
            if (it.id == doc.id) it.copy(pages = reordered, updatedAtMs = System.currentTimeMillis()) else it
        }
        viewModelScope.launch(Dispatchers.IO) { DocumentStorage.saveDocuments(appContext, updatedDocs) }
        _uiState.update { it.copy(documents = updatedDocs, activePageIndex = toIndex) }
    }

    fun deletePage(pageId: String, onDocumentEmpty: () -> Unit) {
        val doc = _uiState.value.activeDocument ?: return
        val remaining = doc.pages.filterNot { it.id == pageId }
        val removed = doc.pages.firstOrNull { it.id == pageId }

        viewModelScope.launch(Dispatchers.IO) {
            removed?.let {
                try { File(it.originalPath).delete() } catch (_: Exception) {}
                try { File(it.processedPath).delete() } catch (_: Exception) {}
            }
        }

        if (remaining.isEmpty()) {
            deleteDocument(doc.id)
            onDocumentEmpty()
            return
        }

        val updatedDocs = _uiState.value.documents.map {
            if (it.id == doc.id) it.copy(pages = remaining, updatedAtMs = System.currentTimeMillis()) else it
        }
        viewModelScope.launch(Dispatchers.IO) { DocumentStorage.saveDocuments(appContext, updatedDocs) }
        _uiState.update {
            it.copy(
                documents = updatedDocs,
                activePageIndex = it.activePageIndex.coerceIn(0, remaining.lastIndex),
                statusMessage = "Page deleted"
            )
        }
    }

    fun renameDocument(docId: String, newName: String) {
        val cleaned = newName.trim()
        if (cleaned.isBlank()) return
        val updatedDocs = _uiState.value.documents.map {
            if (it.id == docId) it.copy(name = cleaned, updatedAtMs = System.currentTimeMillis()) else it
        }
        viewModelScope.launch(Dispatchers.IO) { DocumentStorage.saveDocuments(appContext, updatedDocs) }
        _uiState.update { it.copy(documents = updatedDocs, statusMessage = "Renamed to $cleaned") }
    }

    fun deleteDocument(docId: String) {
        val updatedDocs = _uiState.value.documents.filterNot { it.id == docId }
        viewModelScope.launch(Dispatchers.IO) {
            DocumentStorage.deleteDocumentFiles(appContext, docId)
            DocumentStorage.saveDocuments(appContext, updatedDocs)
        }
        _uiState.update {
            it.copy(
                documents = updatedDocs,
                activeDocumentId = if (it.activeDocumentId == docId) null else it.activeDocumentId,
                statusMessage = "Document deleted"
            )
        }
    }

    fun toggleMergeMode() {
        _uiState.update {
            it.copy(isMergeMode = !it.isMergeMode, selectedMergeDocIds = emptySet())
        }
    }

    fun toggleSelectDocForMerge(docId: String) {
        _uiState.update { state ->
            val next = if (docId in state.selectedMergeDocIds) {
                state.selectedMergeDocIds - docId
            } else {
                state.selectedMergeDocIds + docId
            }
            state.copy(selectedMergeDocIds = next)
        }
    }

    fun mergeSelectedDocuments() {
        val selectedIds = _uiState.value.selectedMergeDocIds
        if (selectedIds.size < 2) return
        val docsToMerge = _uiState.value.documents.filter { it.id in selectedIds }
        if (docsToMerge.size < 2) return

        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true) }
            val updatedDocs = withContext(Dispatchers.IO) {
                val mergedDocId = UUID.randomUUID().toString()
                val mergedPages = mutableListOf<ScannedPage>()

                for (doc in docsToMerge) {
                    for (page in doc.pages) {
                        val newPageId = UUID.randomUUID().toString()
                        val (newOrig, newProc) = DocumentStorage.createPageFiles(appContext, mergedDocId, newPageId)
                        try { File(page.originalPath).copyTo(newOrig, overwrite = true) } catch (_: Exception) {}
                        try { File(page.processedPath).copyTo(newProc, overwrite = true) } catch (_: Exception) {}
                        mergedPages.add(
                            page.copy(
                                id = newPageId,
                                originalPath = newOrig.absolutePath,
                                processedPath = newProc.absolutePath
                            )
                        )
                    }
                }

                val mergedName = "Merged_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())}"
                val mergedDoc = ScannedDocument(
                    id = mergedDocId,
                    name = mergedName,
                    pages = mergedPages
                )
                val all = listOf(mergedDoc) + _uiState.value.documents
                DocumentStorage.saveDocuments(appContext, all)
                all
            }
            _uiState.update {
                it.copy(
                    documents = updatedDocs,
                    isMergeMode = false,
                    selectedMergeDocIds = emptySet(),
                    isProcessing = false,
                    statusMessage = "Merged ${docsToMerge.size} documents"
                )
            }
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setSortOrder(order: DocSortOrder) {
        _uiState.update { it.copy(sortOrder = order) }
    }

    fun exportPdf(
        doc: ScannedDocument,
        pageSize: PdfPageSize,
        compression: PdfCompression,
        shareAfter: Boolean,
        previewOnly: Boolean
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true) }
            val pdfFile = withContext(Dispatchers.IO) {
                DocumentStorage.generatePdf(
                    context = appContext,
                    document = doc,
                    pageSize = pageSize,
                    compression = compression,
                    saveToDownloads = !previewOnly && !shareAfter
                )
            }
            _uiState.update { it.copy(isProcessing = false) }

            if (pdfFile == null) {
                _uiState.update { it.copy(statusMessage = "PDF generation failed") }
                return@launch
            }

            when {
                previewOnly -> _uiState.update { it.copy(previewPdfFile = pdfFile) }
                shareAfter -> {
                    withContext(Dispatchers.IO) {
                        DocumentStorage.generatePdf(appContext, doc, pageSize, compression, saveToDownloads = false)
                    }
                    DocumentStorage.sharePdfFile(appContext, pdfFile)
                }
                else -> _uiState.update {
                    it.copy(statusMessage = "Saved PDF to Downloads/ProCamStudio/Documents")
                }
            }
        }
    }

    fun exportImages(doc: ScannedDocument, asPng: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true) }
            val count = withContext(Dispatchers.IO) {
                DocumentStorage.exportDocumentPagesAsImages(appContext, doc, asPng)
            }
            _uiState.update {
                it.copy(
                    isProcessing = false,
                    statusMessage = if (count > 0) {
                        "Exported $count ${if (asPng) "PNG" else "JPG"} image(s) to Gallery"
                    } else {
                        "Image export failed"
                    }
                )
            }
        }
    }

    fun dismissPdfPreview() {
        _uiState.update { it.copy(previewPdfFile = null) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}
