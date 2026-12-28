package com.folioedit.app.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Manages offline PDF working files, sample PDF storage, gallery image staging,
 * and Storage Access Framework (SAF) read/write operations without altering original files
 * unless the user explicitly saves over them.
 */
class DocumentStorageManager(private val context: Context) {

    private val workspacesDir: File
        get() = File(context.filesDir, "workspaces").apply { mkdirs() }

    private val samplesDir: File
        get() = File(context.filesDir, "samples").apply { mkdirs() }

    private val imagesDir: File
        get() = File(context.filesDir, "inserted_images").apply { mkdirs() }

    fun getSamplePdfFile(): File = File(samplesDir, SAMPLE_PDF_FILENAME)

    fun takePersistableUriPermission(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: SecurityException) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                // Provider does not grant persistable permissions; still readable for current session
            }
        }
    }

    fun resolveDisplayName(uri: Uri): String {
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "Document.pdf" } ?: "Document.pdf"
    }

    /**
     * Copies a SAF document URI into an app-private working copy so PdfRenderer and PDFBox
     * can edit pages safely and atomically without corrupting the user's original file.
     */
    suspend fun copyUriToWorkingFile(uri: Uri, documentId: String): File = withContext(Dispatchers.IO) {
        val workingFile = File(workspacesDir, "$documentId.pdf")
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Unable to read selected PDF URI.")
        inputStream.use { input ->
            FileOutputStream(workingFile).use { output ->
                input.copyTo(output)
            }
        }
        workingFile
    }

    suspend fun copyLocalFileToWorkingFile(sourceFile: File, documentId: String): File =
        withContext(Dispatchers.IO) {
            val workingFile = File(workspacesDir, "$documentId.pdf")
            if (sourceFile.absolutePath != workingFile.absolutePath) {
                sourceFile.copyTo(workingFile, overwrite = true)
            }
            workingFile
        }

    suspend fun copyUriToTempPdf(uri: Uri): File = withContext(Dispatchers.IO) {
        val tempFile = File(context.cacheDir, "merge_${UUID.randomUUID()}.pdf")
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Unable to read PDF selected for merging.")
        inputStream.use { input ->
            FileOutputStream(tempFile).use { output ->
                input.copyTo(output)
            }
        }
        tempFile
    }

    /**
     * Writes [sourceFile] back to a SAF [destinationUri] (Save or Save As Copy).
     */
    suspend fun writeFileToUri(sourceFile: File, destinationUri: Uri) = withContext(Dispatchers.IO) {
        val outputStream = context.contentResolver.openOutputStream(destinationUri, "wt")
            ?: context.contentResolver.openOutputStream(destinationUri)
            ?: throw IllegalStateException("Unable to open destination file for writing.")
        outputStream.use { output ->
            sourceFile.inputStream().use { input ->
                input.copyTo(output)
            }
            output.flush()
        }
    }

    /**
     * Copies and downscales (if overly large) an image chosen via PickVisualMedia into local storage,
     * returning the file path and its pixel aspect ratio (width / height).
     */
    suspend fun importGalleryImage(uri: Uri): Pair<File, Float> = withContext(Dispatchers.IO) {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Unable to read selected image.")

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
        val rawW = boundsOpts.outWidth.coerceAtLeast(1)
        val rawH = boundsOpts.outHeight.coerceAtLeast(1)

        var sampleSize = 1
        while (maxOf(rawW / sampleSize, rawH / sampleSize) > 1600) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            ?: throw IllegalStateException("Unsupported image format.")

        val outFile = File(imagesDir, "img_${UUID.randomUUID()}.png")
        val aspectRatio = decoded.width.toFloat() / decoded.height.coerceAtLeast(1).toFloat()
        try {
            FileOutputStream(outFile).use { out ->
                decoded.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
        } finally {
            decoded.recycle()
        }
        outFile to aspectRatio
    }

    fun createWorkingFile(namePrefix: String): File {
        return File(workspacesDir, "${namePrefix}_${UUID.randomUUID()}.pdf")
    }

    companion object {
        const val SAMPLE_PDF_FILENAME = "FolioEdit_Sample_Brief.pdf"
    }
}
