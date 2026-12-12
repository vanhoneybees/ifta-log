package com.iftalog.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

data class StoredPhoto(val relativePath: String, val uri: Uri)

class PhotoStore(private val context: Context) {
    fun create(kind: String): StoredPhoto {
        val dir = File(context.filesDir, "photos").apply { mkdirs() }
        val file = File(dir, "$kind-${UUID.randomUUID()}.jpg")
        file.createNewFile()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return StoredPhoto(relativePath = "photos/${file.name}", uri = uri)
    }

    fun copyFrom(uri: Uri, kind: String): String {
        val created = create(kind)
        context.contentResolver.openInputStream(uri).use { input ->
            checkNotNull(input) { "Couldn't open that photo." }
            file(created.relativePath).outputStream().use { output -> input.copyTo(output) }
        }
        return created.relativePath
    }

    fun delete(relative: String?) {
        if (relative.isNullOrBlank()) return
        if (!relative.startsWith("photos/") || relative.contains("..")) return
        file(relative).delete()
    }

    fun file(relative: String): File = File(context.filesDir, relative)

    fun exportFile(name: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        return File(dir, name)
    }

    fun stagingDir(): File = File(context.cacheDir, "import-staging")

    fun photoDir(): File = File(context.filesDir, "photos").apply { mkdirs() }

    fun uriForCache(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun openStream(uri: Uri) = context.contentResolver.openInputStream(uri)
}
