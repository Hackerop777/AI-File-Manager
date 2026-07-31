package com.nihal.aifilemanager

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.tasks.await
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

object TextExtractor {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    // Primary entrypoint for scanning raw java.io.File objects
    suspend fun extractTextFromFile(context: Context, file: File): String {
        return try {
            val ext = file.extension.lowercase()
            when (ext) {
                "pdf" -> extractPdfTextFromFile(context, file)
                "txt" -> file.readText().trim()
                "jpg", "jpeg", "png" -> extractImageTextFromFile(context, file)
                else -> ""
            }
        } catch (e: Exception) {
            ""
        }
    }

    private suspend fun extractPdfTextFromFile(context: Context, file: File): String {
        return try {
            // 1. Try to extract digital text using PDFBox
            val fis = FileInputStream(file)
            val document = PDDocument.load(fis)
            val stripper = PDFTextStripper()
            val digitalText = stripper.getText(document).trim()
            document.close()
            fis.close()

            if (digitalText.isNotEmpty() && digitalText.length > 10) {
                return digitalText
            }

            // 2. Fallback to OCR for Scanned PDFs
            extractScannedPdfTextFromFile(context, file)
        } catch (e: Exception) {
            ""
        }
    }

    private suspend fun extractScannedPdfTextFromFile(context: Context, file: File): String {
        val fullText = StringBuilder()
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null

        try {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            if (pfd != null) {
                renderer = PdfRenderer(pfd)
                val pageCount = minOf(renderer.pageCount, 5) 
                
                for (i in 0 until pageCount) {
                    val page = renderer.openPage(i)
                    val scale = 1.5f
                    val bitmap = Bitmap.createBitmap(
                        (page.width * scale).toInt(),
                        (page.height * scale).toInt(),
                        Bitmap.Config.ARGB_8888
                    )
                    
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    
                    val image = InputImage.fromBitmap(bitmap, 0)
                    val result = recognizer.process(image).await()
                    fullText.append(result.text).append("\n")
                    
                    bitmap.recycle()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            renderer?.close()
            pfd?.close()
        }

        return fullText.toString().trim()
    }

    private suspend fun extractImageTextFromFile(context: Context, file: File): String {
        return try {
            val fis = FileInputStream(file)
            val options = BitmapFactory.Options().apply {
                inSampleSize = 2 // Load at half resolution for speed and memory saving
            }
            val bitmap = BitmapFactory.decodeStream(fis, null, options)
            fis.close()
            
            if (bitmap == null) return ""
            
            val image = InputImage.fromBitmap(bitmap, 0)
            val result = recognizer.process(image).await()
            bitmap.recycle()
            
            result.text.trim()
        } catch (e: Exception) {
            ""
        }
    }

    // Keep legacy Uri extraction method for backwards compatibility
    suspend fun extractText(context: Context, uri: Uri, mimeType: String?): String {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri) ?: return ""
            val text = when {
                mimeType == "application/pdf" -> {
                    val document = PDDocument.load(inputStream)
                    val stripper = PDFTextStripper()
                    val digitalText = stripper.getText(document).trim()
                    document.close()
                    if (digitalText.isNotEmpty() && digitalText.length > 10) {
                        digitalText
                    } else {
                        extractScannedPdfText(context, uri)
                    }
                }
                mimeType == "text/plain" -> inputStream.bufferedReader().use { it.readText() }.trim()
                mimeType?.startsWith("image/") == true -> extractImageText(context, uri)
                else -> ""
            }
            inputStream.close()
            text
        } catch (e: Exception) {
            ""
        }
    }

    private suspend fun extractScannedPdfText(context: Context, uri: Uri): String {
        val fullText = StringBuilder()
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            pfd = context.contentResolver.openFileDescriptor(uri, "r")
            if (pfd != null) {
                renderer = PdfRenderer(pfd)
                val pageCount = minOf(renderer.pageCount, 5) 
                for (i in 0 until pageCount) {
                    val page = renderer.openPage(i)
                    val scale = 1.5f
                    val bitmap = Bitmap.createBitmap(
                        (page.width * scale).toInt(),
                        (page.height * scale).toInt(),
                        Bitmap.Config.ARGB_8888
                    )
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    val image = InputImage.fromBitmap(bitmap, 0)
                    val result = recognizer.process(image).await()
                    fullText.append(result.text).append("\n")
                    bitmap.recycle()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            renderer?.close()
            pfd?.close()
        }
        return fullText.toString().trim()
    }

    private suspend fun extractImageText(context: Context, uri: Uri): String {
        val inputStream = context.contentResolver.openInputStream(uri) ?: return ""
        val options = BitmapFactory.Options().apply {
            inSampleSize = 2
        }
        val bitmap = BitmapFactory.decodeStream(inputStream, null, options)
        inputStream.close()
        if (bitmap == null) return ""
        val image = InputImage.fromBitmap(bitmap, 0)
        val result = recognizer.process(image).await()
        bitmap.recycle()
        return result.text.trim()
    }
}
