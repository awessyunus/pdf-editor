package com.folioedit.app

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

/**
 * Custom Application class initializing PDFBox-Android resources and standard font metrics
 * once at process startup so PDF parsing, text extraction, and export never crash.
 */
class FolioEditApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
    }
}
