package com.kiokunominamo.intake

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Minimal, non-exported FileProvider for full-resolution camera output.
 *
 * No AndroidX dependency and no storage permission: the camera receives a one-off granted
 * content:// URI for an empty JPEG in our private cache. Only files directly inside
 * cacheDir/ocr-captures can be opened; path traversal and arbitrary files are rejected.
 */
class CaptureFileProvider : ContentProvider() {
    companion object {
        const val AUTHORITY = "com.kiokunominamo.intake.capturefiles"
        private const val CAPTURE_DIR = "ocr-captures"

        fun directory(context: android.content.Context): File =
            File(context.cacheDir, CAPTURE_DIR).apply { mkdirs() }

        fun uriFor(file: File): Uri = Uri.Builder()
            .scheme("content")
            .authority(AUTHORITY)
            .appendPath(CAPTURE_DIR)
            .appendPath(file.name)
            .build()
    }

    override fun onCreate(): Boolean = true

    private fun resolveFile(uri: Uri): File {
        val context = context ?: throw FileNotFoundException("provider unavailable")
        val segments = uri.pathSegments
        if (segments.size != 2 || segments[0] != CAPTURE_DIR) throw FileNotFoundException("unknown capture")
        val name = segments[1]
        if (name.isEmpty() || name == "." || name == ".." || name.contains('/') || name.contains('\\')) {
            throw FileNotFoundException("invalid capture name")
        }
        val dir = directory(context).canonicalFile
        val file = File(dir, name).canonicalFile
        if (file.parentFile != dir) throw FileNotFoundException("capture outside directory")
        return file
    }

    override fun getType(uri: Uri): String {
        resolveFile(uri)
        return "image/jpeg"
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val file = resolveFile(uri)
        if (!file.isFile) throw FileNotFoundException("capture does not exist")
        val pfdMode = when (mode) {
            "r" -> ParcelFileDescriptor.MODE_READ_ONLY
            "w", "wt" -> ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_TRUNCATE
            "wa" -> ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_APPEND
            "rw" -> ParcelFileDescriptor.MODE_READ_WRITE
            "rwt" -> ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_TRUNCATE
            else -> throw IllegalArgumentException("unsupported mode: $mode")
        }
        return ParcelFileDescriptor.open(file, pfdMode)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val file = try { resolveFile(uri) } catch (_: FileNotFoundException) { return null }
        val requested = projection?.toList() ?: listOf(
            OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE
        )
        val columns = requested.toTypedArray()
        val cursor = MatrixCursor(columns, 1)
        val row = arrayOfNulls<Any>(columns.size)
        for (i in columns.indices) {
            row[i] = when (columns[i]) {
                OpenableColumns.DISPLAY_NAME -> file.name
                OpenableColumns.SIZE -> file.length()
                else -> null
            }
        }
        cursor.addRow(row)
        return cursor
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?
    ): Int = 0
}
