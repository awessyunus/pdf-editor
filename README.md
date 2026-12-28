# FolioEdit

**FolioEdit** is a clean, minimal, offline-first Android tablet PDF editor and writing workspace built with **Kotlin**, **Jetpack Compose (Material 3)**, **Material 3 Adaptive `WindowSizeClass`**, Android's **`PdfRenderer`**, and **`pdfbox-android`**.

## Highlights

- **100% Offline PDF Content Editing:** Open local PDFs via Android's Storage Access Framework (`ACTION_OPEN_DOCUMENT`), edit actual PDF text and page contents without any cloud account, and save back or export via **Save As Copy** (`ACTION_CREATE_DOCUMENT`).
- **Acrobat-Style Edit Existing Text Mode:** Custom `PDFTextStripper` text-block detection draws dashed overlays over paragraphs and headings; tapping any block opens an inline Compose text editor with typeface (`Sans`, `Serif`, `Mono`), size, bold/italic, ink color, and alignment controls. On export, original text regions are masked using the sampled local page background color and re-typeset cleanly via `PDPageContentStream`.
- **Rich Page Elements & Undo/Redo:** Insert movable, resizable text boxes, gallery images (`PickVisualMedia`), redaction/shape boxes, and highlight/underline annotations with a full Undo/Redo history stack.
- **Clean Draft Mode:** One-tap distraction-free prose editor that extracts document text for heavy rewriting and exports a freshly typeset multi-page PDF.
- **Page Organizer:** Visual thumbnail grid supporting long-press drag-and-drop reordering, 90-degree rotation, duplication, deletion, blank page insertion, and merging pages from another local PDF.
- **Adaptive Tablet Layout:**
  - **Landscape (Expanded):** 3-pane workspace with a collapsible 160dp left Page Thumbnails rail, centered zoomable/pannable PDF canvas, and contextual 280dp right Inspector panel.
  - **Portrait (Medium/Compact):** Full-bleed PDF canvas, slide-over navigation drawer for thumbnails, and compact bottom sheet for formatting controls.
  - **Focus Mode & Instant Theme Toggle:** Distraction-free canvas toggle and Light / Dark / System theme switcher right in the top bar.
- **Built-In 3-Page Sample PDF:** Automatically generated offline on first launch via PDFBox (headings, multi-line prose, shaded summary callout, and native vector bar chart).

## Automated Cloud APK Build (GitHub Actions)

Every push to `main` (or manual trigger via **Actions → Build FolioEdit Debug APK → Run workflow**) runs unit tests, builds the debug APK using Gradle 8.10.2 + Temurin JDK 17, and publishes **`FolioEdit-debug-apk`** (`app/build/outputs/apk/debug/app-debug.apk`) as a downloadable artifact.