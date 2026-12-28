package com.folioedit.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentEditSnapshotTest {

    @Test
    fun snapshotUpdateAndRevert_cleansUpEmptyPages() {
        val initial = DocumentEditSnapshot()
        assertFalse(initial.hasAnyEdits)

        val box = AddedTextBox(
            id = "box1",
            pageIndex = 1,
            bounds = PdfVisualRect(40f, 60f, 180f, 48f),
            text = "Hello FolioEdit"
        )
        val withBox = initial.updatePage(1) { it.copy(addedTextBoxes = it.addedTextBoxes + box) }
        assertTrue(withBox.hasAnyEdits)
        assertEquals(1, withBox.editsForPage(1).addedTextBoxes.size)

        val cleared = withBox.updatePage(1) { it.copy(addedTextBoxes = emptyList()) }
        assertFalse(cleared.hasAnyEdits)
        assertTrue(cleared.pageEdits.isEmpty())
    }

    @Test
    fun visualRectClamping_keepsElementInsidePageBounds() {
        val oversized = PdfVisualRect(left = -20f, top = 770f, width = 900f, height = 80f)
        val clamped = oversized.clampedTo(pageWidth = 612f, pageHeight = 792f)
        assertEquals(0f, clamped.left, 0.001f)
        assertEquals(612f, clamped.width, 0.001f)
        assertEquals(712f, clamped.top, 0.001f)
        assertEquals(80f, clamped.height, 0.001f)
    }

    @Test
    fun cleanDraftWordCountAndThemeCycle_workAsExpected() {
        val draft = CleanDraftState(draftText = "# Title\n\nOne two three four five.")
        assertEquals(7, draft.wordCount)
        assertEquals(1, draft.estimatedPages)

        assertEquals(ThemeMode.LIGHT, ThemeMode.SYSTEM.next())
        assertEquals(ThemeMode.DARK, ThemeMode.LIGHT.next())
        assertEquals(ThemeMode.SYSTEM, ThemeMode.DARK.next())
    }
}
