package com.folioedit.app.pdf

import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Handles structural PDF page operations offline using PDFBox:
 * reordering, 90-degree rotation, duplicating, deleting, inserting blank pages,
 * and merging pages from another local PDF.
 */
class PdfPageOrganizerEngine {

    suspend fun reorderPage(
        pdfFile: File,
        fromIndex: Int,
        toIndex: Int
    ): Boolean = withContext(Dispatchers.IO) {
        if (fromIndex == toIndex) return@withContext false
        mutateDocument(pdfFile) { document ->
            val count = document.numberOfPages
            if (fromIndex !in 0 until count || toIndex !in 0 until count) return@mutateDocument false
            val pages = (0 until count).map { document.getPage(it) }.toMutableList()
            val moved = pages.removeAt(fromIndex)
            pages.add(toIndex, moved)

            // Rebuild page tree order cleanly
            while (document.numberOfPages > 0) {
                document.removePage(0)
            }
            for (page in pages) {
                document.addPage(page)
            }
            true
        }
    }

    suspend fun rotatePage(
        pdfFile: File,
        pageIndex: Int,
        deltaDegrees: Int = 90
    ): Boolean = withContext(Dispatchers.IO) {
        mutateDocument(pdfFile) { document ->
            if (pageIndex !in 0 until document.numberOfPages) return@mutateDocument false
            val page = document.getPage(pageIndex)
            val nextRotation = PdfCoordinateMapper.normalizeRotation(page.rotation + deltaDegrees)
            page.rotation = nextRotation
            true
        }
    }

    suspend fun duplicatePage(
        pdfFile: File,
        pageIndex: Int
    ): Boolean = withContext(Dispatchers.IO) {
        if (!pdfFile.exists()) return@withContext false
        val tempOut = File(pdfFile.parentFile, "${pdfFile.name}.dup.tmp")
        var changed = false
        PDDocument.load(pdfFile).use { document ->
            if (pageIndex in 0 until document.numberOfPages) {
                PDDocument.load(pdfFile).use { sourceDoc ->
                    val importedPage = document.importPage(sourceDoc.getPage(pageIndex))
                    val targetIndex = (pageIndex + 1).coerceAtMost(document.numberOfPages - 1)
                    val lastIndex = document.numberOfPages - 1
                    if (lastIndex != targetIndex) {
                        val pages = (0 until document.numberOfPages).map { document.getPage(it) }.toMutableList()
                        pages.removeAt(lastIndex)
                        pages.add(targetIndex, importedPage)
                        while (document.numberOfPages > 0) {
                            document.removePage(0)
                        }
                        pages.forEach { document.addPage(it) }
                    }
                    document.save(tempOut)
                    changed = true
                }
            }
        }
        if (changed) {
            replaceAtomically(tempOut, pdfFile)
        } else if (tempOut.exists()) {
            tempOut.delete()
        }
        changed
    }

    suspend fun deletePage(
        pdfFile: File,
        pageIndex: Int
    ): Boolean = withContext(Dispatchers.IO) {
        mutateDocument(pdfFile) { document ->
            if (document.numberOfPages <= 1) return@mutateDocument false
            if (pageIndex !in 0 until document.numberOfPages) return@mutateDocument false
            document.removePage(pageIndex)
            true
        }
    }

    suspend fun insertBlankPage(
        pdfFile: File,
        afterIndex: Int
    ): Boolean = withContext(Dispatchers.IO) {
        mutateDocument(pdfFile) { document ->
            val referenceBox = if (document.numberOfPages > 0) {
                val safeIdx = afterIndex.coerceIn(0, document.numberOfPages - 1)
                document.getPage(safeIdx).mediaBox
            } else {
                PDRectangle.LETTER
            }
            val blankPage = PDPage(PDRectangle(referenceBox.width, referenceBox.height))
            val insertAt = (afterIndex + 1).coerceIn(0, document.numberOfPages)
            val pages = (0 until document.numberOfPages).map { document.getPage(it) }.toMutableList()
            pages.add(insertAt, blankPage)
            while (document.numberOfPages > 0) {
                document.removePage(0)
            }
            pages.forEach { document.addPage(it) }
            true
        }
    }

    suspend fun mergePdfInto(
        targetPdfFile: File,
        otherPdfFile: File
    ): Boolean = withContext(Dispatchers.IO) {
        if (!targetPdfFile.exists() || !otherPdfFile.exists()) return@withContext false
        val tempOut = File(targetPdfFile.parentFile, "${targetPdfFile.name}.merge.tmp")
        val merger = PDFMergerUtility().apply {
            destinationFileName = tempOut.absolutePath
            addSource(targetPdfFile)
            addSource(otherPdfFile)
        }
        merger.mergeDocuments(null)
        replaceAtomically(tempOut, targetPdfFile)
        true
    }

    private fun mutateDocument(
        pdfFile: File,
        action: (PDDocument) -> Boolean
    ): Boolean {
        if (!pdfFile.exists()) return false
        val tempOut = File(pdfFile.parentFile, "${pdfFile.name}.org.tmp")
        var changed = false
        PDDocument.load(pdfFile).use { document ->
            changed = action(document)
            if (changed) {
                document.save(tempOut)
            }
        }
        if (changed) {
            replaceAtomically(tempOut, pdfFile)
        } else if (tempOut.exists()) {
            tempOut.delete()
        }
        return changed
    }

    private fun replaceAtomically(tempFile: File, targetFile: File) {
        if (targetFile.exists()) {
            targetFile.delete()
        }
        if (!tempFile.renameTo(targetFile)) {
            tempFile.copyTo(targetFile, overwrite = true)
            tempFile.delete()
        }
    }
}
