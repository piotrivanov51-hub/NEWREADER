package com.ubr.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.ubr.core.model.BookFormat
import com.ubr.database.dao.ScannedFolderDao
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

/**
 * Быстрый фоновый сканер папок SAF на базе DocumentsContract.query
 * (работает в разы быстрее DocumentFile.listFiles() на больших каталогах).
 */
@HiltWorker
class FolderScanWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val scannedFolderDao: ScannedFolderDao,
    private val bookImportManager: BookImportManager
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val targetTreeUri = inputData.getString(KEY_TREE_URI)
        val folders = scannedFolderDao.observeFolders().first()
            .filter { targetTreeUri == null || it.treeUri == targetTreeUri }

        for (folder in folders) {
            val treeUri = Uri.parse(folder.treeUri)
            val discoveredUris = mutableListOf<Uri>()
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: continue
            collectSupportedDocuments(treeUri, rootDocId, discoveredUris, depth = 0)
            if (discoveredUris.isNotEmpty()) {
                bookImportManager.importUris(discoveredUris)
            }
            scannedFolderDao.markScanned(folder.id, System.currentTimeMillis())
        }
        return Result.success()
    }

    private fun collectSupportedDocuments(
        treeUri: Uri,
        parentDocumentId: String,
        output: MutableList<Uri>,
        depth: Int
    ) {
        if (depth > MAX_RECURSION_DEPTH) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )

        runCatching {
            appContext.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        collectSupportedDocuments(treeUri, docId, output, depth + 1)
                    } else {
                        val format = BookFormat.fromFileName(name)
                        if (format != null && format != BookFormat.UNSUPPORTED_DRM_OR_PROPRIETARY) {
                            output.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, docId))
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val KEY_TREE_URI = "tree_uri"
        private const val MAX_RECURSION_DEPTH = 6

        fun enqueueScan(context: Context, treeUri: String? = null) {
            val request = OneTimeWorkRequestBuilder<FolderScanWorker>()
                .setInputData(workDataOf(KEY_TREE_URI to treeUri))
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }
}
