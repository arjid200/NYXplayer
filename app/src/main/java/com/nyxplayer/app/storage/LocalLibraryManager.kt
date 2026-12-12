package com.nyxplayer.app.storage

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.nyxplayer.app.security.MediaSecurityValidator
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Collections
import java.util.Locale

data class LocalMediaFile(
    val mediaStoreUri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val dateModifiedSec: Long,
    val mimeType: String,
    val extractedFramePath: String? = null
)

sealed interface FileOpResult {
    data object Success : FileOpResult
    data class NeedsPermission(val intentSender: IntentSender) : FileOpResult
    data class Error(val message: String) : FileOpResult
}

class LocalLibraryManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlightThumbKeys = Collections.synchronizedSet(HashSet<String>())
    private val thumbnailDir: File
        get() = File(appContext.cacheDir, "thumbnails")

    private val _localFiles = MutableStateFlow<List<LocalMediaFile>>(emptyList())
    val localFiles: StateFlow<List<LocalMediaFile>> = _localFiles.asStateFlow()

    @Volatile
    private var customTreeUri: Uri? = null

    fun setCustomFolderUri(uri: Uri?) {
        customTreeUri = uri
    }

    fun customFolderUri(): Uri? = customTreeUri

    fun currentFolderDisplayLabel(): String {
        val tree = customTreeUri ?: return "Downloads/NyxPlayer"
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(tree)
            docId.substringAfter(':', docId).ifBlank { "Custom Folder" }
        }.getOrDefault("Custom Folder")
    }

    suspend fun scanLibrary(): List<LocalMediaFile> = withContext(Dispatchers.IO) {
        val tree = customTreeUri
        val scanned = if (tree != null) {
            scanSafTree(tree)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            scanMediaStoreQ()
        } else {
            scanLegacyDirectory()
        }
        val withCachedThumbs = scanned.map { local ->
            val thumbFile = thumbnailFileFor(local.displayName, local.sizeBytes)
            if (thumbFile.exists() && thumbFile.length() > 0L) {
                local.copy(extractedFramePath = thumbFile.absolutePath)
            } else {
                local
            }
        }
        _localFiles.value = withCachedThumbs
        scheduleFrameExtraction(withCachedThumbs)
        withCachedThumbs
    }

    suspend fun onFilePublished(
        uri: Uri,
        displayName: String,
        sizeBytes: Long,
        mimeType: String
    ) {
        val entry = LocalMediaFile(
            mediaStoreUri = uri,
            displayName = displayName,
            sizeBytes = sizeBytes,
            dateModifiedSec = System.currentTimeMillis() / 1000L,
            mimeType = mimeType
        )
        _localFiles.update { current ->
            val filtered = current.filterNot { it.mediaStoreUri == uri || (it.displayName == displayName && it.sizeBytes == sizeBytes) }
            listOf(entry) + filtered
        }
        scanLibrary()
    }

    fun findMatch(item: ForwardedMediaItem): LocalMediaFile? {
        return findMatchingLocalFile(
            itemName = item.fileName,
            itemSize = item.fileSize,
            localFiles = _localFiles.value
        )
    }

    fun isDuplicate(item: ForwardedMediaItem): Boolean = findMatch(item) != null

    fun buildNextDuplicateFileName(fileName: String): String {
        val existingNames = _localFiles.value.map { it.displayName }.toSet()
        return buildDuplicateFileName(fileName, existingNames)
    }

    suspend fun renameFile(
        uri: Uri,
        originalName: String,
        requestedNewName: String
    ): FileOpResult = withContext(Dispatchers.IO) {
        val sanitized = preserveExtension(originalName, requestedNewName)
        if (sanitized.isBlank()) {
            return@withContext FileOpResult.Error("Filename cannot be blank")
        }

        if (uri.scheme == "file") {
            val file = File(uri.path ?: return@withContext FileOpResult.Error("Invalid file path"))
            val target = File(file.parentFile, sanitized)
            val renamed = runCatching { file.renameTo(target) }.getOrDefault(false)
            if (renamed) {
                scanLibrary()
                return@withContext FileOpResult.Success
            }
            return@withContext FileOpResult.Error("Could not rename file")
        }

        if (uri.authority != MediaStore.AUTHORITY && DocumentsContract.isDocumentUri(appContext, uri)) {
            return@withContext try {
                val renamedUri = DocumentsContract.renameDocument(appContext.contentResolver, uri, sanitized)
                if (renamedUri != null) {
                    scanLibrary()
                    FileOpResult.Success
                } else {
                    FileOpResult.Error("Could not rename document in selected folder")
                }
            } catch (e: Exception) {
                FileOpResult.Error(e.message ?: "Rename failed")
            }
        }

        return@withContext try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, sanitized)
            }
            val updated = appContext.contentResolver.update(uri, values, null, null)
            if (updated > 0) {
                scanLibrary()
                FileOpResult.Success
            } else {
                FileOpResult.Error("MediaStore did not update the file name")
            }
        } catch (securityException: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                securityException is RecoverableSecurityException
            ) {
                FileOpResult.NeedsPermission(securityException.userAction.actionIntent.intentSender)
            } else {
                FileOpResult.Error(securityException.message ?: "Permission denied")
            }
        } catch (e: Exception) {
            FileOpResult.Error(e.message ?: "Rename failed")
        }
    }

    suspend fun deleteFile(uri: Uri): FileOpResult = withContext(Dispatchers.IO) {
        if (uri.scheme == "file") {
            val file = File(uri.path ?: return@withContext FileOpResult.Error("Invalid file path"))
            val deleted = runCatching { !file.exists() || file.delete() }.getOrDefault(false)
            if (deleted) {
                scanLibrary()
                return@withContext FileOpResult.Success
            }
            return@withContext FileOpResult.Error("Could not delete file")
        }

        if (uri.authority != MediaStore.AUTHORITY && DocumentsContract.isDocumentUri(appContext, uri)) {
            return@withContext try {
                val deleted = DocumentsContract.deleteDocument(appContext.contentResolver, uri)
                if (deleted) {
                    scanLibrary()
                    FileOpResult.Success
                } else {
                    FileOpResult.Error("Could not delete document in selected folder")
                }
            } catch (e: Exception) {
                FileOpResult.Error(e.message ?: "Delete failed")
            }
        }

        return@withContext try {
            val deleted = appContext.contentResolver.delete(uri, null, null)
            if (deleted > 0) {
                scanLibrary()
                FileOpResult.Success
            } else {
                FileOpResult.Error("File could not be deleted from MediaStore")
            }
        } catch (securityException: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                securityException is RecoverableSecurityException
            ) {
                FileOpResult.NeedsPermission(securityException.userAction.actionIntent.intentSender)
            } else {
                FileOpResult.Error(securityException.message ?: "Permission denied")
            }
        } catch (e: Exception) {
            FileOpResult.Error(e.message ?: "Delete failed")
        }
    }

    private fun scanSafTree(treeUri: Uri): List<LocalMediaFile> {
        val result = mutableListOf<LocalMediaFile>()
        scanSafFolderRecursive(
            treeUri = treeUri,
            folderDocId = DocumentsContract.getTreeDocumentId(treeUri),
            out = result,
            depth = 0
        )
        return result.sortedByDescending { it.dateModifiedSec }
    }

    private fun scanSafFolderRecursive(
        treeUri: Uri,
        folderDocId: String,
        out: MutableList<LocalMediaFile>,
        depth: Int
    ) {
        if (depth > MAX_SAF_SCAN_DEPTH) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        runCatching {
            appContext.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)

                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idCol) ?: continue
                    val rawMime = cursor.getString(mimeCol) ?: "application/octet-stream"
                    if (rawMime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        scanSafFolderRecursive(treeUri, docId, out, depth + 1)
                        continue
                    }
                    val name = cursor.getString(nameCol) ?: continue
                    if (!isVideoOrMediaFile(name, rawMime)) continue
                    val size = cursor.getLong(sizeCol)
                    val modifiedMs = cursor.getLong(dateCol)
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val resolvedMime = if (rawMime == "application/octet-stream") {
                        guessMimeFromName(name)
                    } else {
                        rawMime
                    }
                    out.add(
                        LocalMediaFile(
                            mediaStoreUri = docUri,
                            displayName = name,
                            sizeBytes = size,
                            dateModifiedSec = modifiedMs / 1000L,
                            mimeType = resolvedMime
                        )
                    )
                }
            }
        }
    }

    private fun scanMediaStoreQ(): List<LocalMediaFile> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        val result = mutableListOf<LocalMediaFile>()
        val projection = arrayOf(
            MediaStore.Downloads._ID,
            MediaStore.Downloads.DISPLAY_NAME,
            MediaStore.Downloads.SIZE,
            MediaStore.Downloads.DATE_MODIFIED,
            MediaStore.Downloads.MIME_TYPE
        )
        val selection =
            "${MediaStore.Downloads.IS_PENDING} = 0 AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
        val args = arrayOf("%NyxPlayer%")
        val sortOrder = "${MediaStore.Downloads.DATE_MODIFIED} DESC"

        runCatching {
            appContext.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.MIME_TYPE)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: continue
                    val size = cursor.getLong(sizeCol)
                    val modified = cursor.getLong(dateCol)
                    val mime = cursor.getString(mimeCol) ?: "application/octet-stream"
                    val uri = ContentUris.withAppendedId(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        id
                    )
                    result.add(
                        LocalMediaFile(
                            mediaStoreUri = uri,
                            displayName = name,
                            sizeBytes = size,
                            dateModifiedSec = modified,
                            mimeType = mime
                        )
                    )
                }
            }
        }
        return result
    }

    private fun scanLegacyDirectory(): List<LocalMediaFile> {
        @Suppress("DEPRECATION")
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "NyxPlayer"
        )
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                LocalMediaFile(
                    mediaStoreUri = Uri.fromFile(file),
                    displayName = file.name,
                    sizeBytes = file.length(),
                    dateModifiedSec = file.lastModified() / 1000L,
                    mimeType = guessMimeFromName(file.name)
                )
            }
            ?: emptyList()
    }

    private fun thumbnailFileFor(displayName: String, sizeBytes: Long): File {
        val key = "${normalizeNameForMatch(displayName)}_$sizeBytes".hashCode().toUInt().toString(16)
        return File(thumbnailDir, "frame_${key}.jpg")
    }

    private fun scheduleFrameExtraction(files: List<LocalMediaFile>) {
        val pending = files.filter { local ->
            local.extractedFramePath == null && isVideoOrMediaFile(local.displayName, local.mimeType)
        }
        if (pending.isEmpty()) return

        scope.launch {
            thumbnailDir.mkdirs()
            for (local in pending) {
                val outFile = thumbnailFileFor(local.displayName, local.sizeBytes)
                val cacheKey = outFile.name
                if (outFile.exists() && outFile.length() > 0L) {
                    attachExtractedFrame(local.mediaStoreUri, outFile.absolutePath)
                    continue
                }
                if (!inFlightThumbKeys.add(cacheKey)) continue
                try {
                    if (extractFrameToFile(local.mediaStoreUri, outFile)) {
                        attachExtractedFrame(local.mediaStoreUri, outFile.absolutePath)
                    }
                } finally {
                    inFlightThumbKeys.remove(cacheKey)
                }
            }
        }
    }

    private fun attachExtractedFrame(uri: Uri, framePath: String) {
        _localFiles.update { current ->
            current.map { local ->
                if (local.mediaStoreUri == uri && local.extractedFramePath != framePath) {
                    local.copy(extractedFramePath = framePath)
                } else {
                    local
                }
            }
        }
    }

    private fun extractFrameToFile(uri: Uri, outFile: File): Boolean {
        val retriever = MediaMetadataRetriever()
        var frame: Bitmap? = null
        var scaled: Bitmap? = null
        return try {
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(appContext, uri)
            }

            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?: 0L
            val targetTimeUs = when {
                durationMs > 150_000L -> 15_000_000L
                durationMs > 10_000L -> (durationMs * 100L) // ~10% in microseconds
                durationMs > 0L -> (durationMs * 500L) // 50% for very short clips
                else -> 1_000_000L
            }

            frame = retriever.getFrameAtTime(targetTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return false

            val maxDim = 640
            val bitmapToSave = if (frame.width > maxDim || frame.height > maxDim) {
                val ratio = frame.width.toFloat() / frame.height.toFloat()
                val (w, h) = if (ratio >= 1f) {
                    maxDim to (maxDim / ratio).toInt().coerceAtLeast(1)
                } else {
                    (maxDim * ratio).toInt().coerceAtLeast(1) to maxDim
                }
                scaled = Bitmap.createScaledBitmap(frame, w, h, true)
                scaled
            } else {
                frame
            }

            val tempFile = File(outFile.parentFile, "${outFile.name}.tmp")
            FileOutputStream(tempFile).use { fos ->
                bitmapToSave.compress(Bitmap.CompressFormat.JPEG, 82, fos)
            }
            if (outFile.exists()) outFile.delete()
            tempFile.renameTo(outFile)
        } catch (_: Exception) {
            false
        } finally {
            if (scaled != null && scaled !== frame) {
                runCatching { scaled.recycle() }
            }
            if (frame != null) {
                runCatching { frame.recycle() }
            }
            runCatching { retriever.release() }
        }
    }

    companion object {
        private const val MAX_SAF_SCAN_DEPTH = 4
        private val VIDEO_EXTENSIONS = MediaSecurityValidator.ALLOWED_VIDEO_EXTENSIONS
        private val OS_DUP_SUFFIX = Regex("""(?i)(?:\s*\(\d+\)|_copy(?:\s*\(\d+\))?)+$""")

        private fun isVideoOrMediaFile(name: String, mime: String): Boolean {
            if (mime.startsWith("video/", ignoreCase = true)) return true
            val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
            return ext in VIDEO_EXTENSIONS
        }

        internal fun normalizeNameForMatch(fileName: String): String {
            val dotIdx = fileName.lastIndexOf('.')
            val base = if (dotIdx > 0) fileName.substring(0, dotIdx) else fileName
            return OS_DUP_SUFFIX.replace(base.trim(), "")
                .trim()
                .lowercase(Locale.US)
        }

        internal fun matchesLocalFile(
            localName: String,
            localSize: Long,
            itemName: String,
            itemSize: Long
        ): Boolean {
            val normalizedTarget = normalizeNameForMatch(itemName)
            if (normalizedTarget.isBlank()) return false
            val sameName = normalizeNameForMatch(localName) == normalizedTarget
            val sameSize = if (itemSize > 0L && localSize > 0L) {
                localSize == itemSize
            } else {
                true
            }
            return sameName && sameSize
        }

        internal fun findMatchingLocalFile(
            itemName: String,
            itemSize: Long,
            localFiles: List<LocalMediaFile>
        ): LocalMediaFile? {
            return localFiles.firstOrNull { local ->
                matchesLocalFile(
                    localName = local.displayName,
                    localSize = local.sizeBytes,
                    itemName = itemName,
                    itemSize = itemSize
                )
            }
        }

        internal fun buildDuplicateFileName(
            fileName: String,
            existingNames: Set<String> = emptySet()
        ): String {
            val dotIdx = fileName.lastIndexOf('.')
            val base = if (dotIdx > 0) fileName.substring(0, dotIdx) else fileName
            val ext = if (dotIdx > 0) fileName.substring(dotIdx) else ""
            val lowerExisting = existingNames.map { it.lowercase(Locale.US) }.toSet()

            var index = 1
            while (true) {
                val candidate = "$base ($index)$ext"
                if (!lowerExisting.contains(candidate.lowercase(Locale.US))) {
                    return candidate
                }
                index++
            }
        }

        internal fun preserveExtension(originalName: String, requestedName: String): String {
            val trimmed = MediaSecurityValidator.sanitizeFileName(requestedName)
            if (trimmed.isBlank()) return ""
            val origDot = originalName.lastIndexOf('.')
            if (origDot <= 0) return trimmed
            val origExt = originalName.substring(origDot)
            return if (trimmed.endsWith(origExt, ignoreCase = true) || trimmed.contains('.')) {
                trimmed
            } else {
                trimmed + origExt
            }
        }

        private fun guessMimeFromName(name: String): String {
            return when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
                "mp4", "m4v" -> "video/mp4"
                "mkv" -> "video/x-matroska"
                "webm" -> "video/webm"
                "avi" -> "video/x-msvideo"
                else -> "application/octet-stream"
            }
        }
    }
}
