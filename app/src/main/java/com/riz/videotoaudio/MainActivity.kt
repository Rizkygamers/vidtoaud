package com.riz.videotoaudio

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.io.File

class MainActivity : AppCompatActivity() {

    private val status by lazy { findViewById<TextView>(R.id.status) }
    private val folderLabel by lazy { findViewById<TextView>(R.id.folderLabel) }
    private val pick by lazy { findViewById<Button>(R.id.pick) }
    private val progress by lazy { findViewById<LinearProgressIndicator>(R.id.progress) }

    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    private val videoPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let(::convert)
    }

    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let {
            contentResolver.takePersistableUriPermission(
                it,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            prefs.edit().putString("folder", it.toString()).apply()
            refreshFolder()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        pick.setOnClickListener { videoPicker.launch("video/*") }
        findViewById<View>(R.id.changeFolder).setOnClickListener { folderPicker.launch(null) }
        refreshFolder()
    }

    private fun refreshFolder() {
        folderLabel.text = folderText()
    }

    private fun folderText(): String =
        prefs.getString("folder", null)?.let { Uri.decode(Uri.parse(it).lastPathSegment) } ?: "Music"

    private fun convert(uri: Uri) {
        val name = displayName(uri)
        val temp = File(cacheDir, "$name.m4a").also { it.delete() }
        pick.isEnabled = false
        progress.visibility = View.VISIBLE
        status.text = "Lagi convert..."

        val item = EditedMediaItem.Builder(MediaItem.fromUri(uri)).setRemoveVideo(true).build()
        Transformer.Builder(this)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    save(temp, name)
                    status.text = "Beres! Tersimpan di ${folderText()}/$name.m4a"
                    progress.visibility = View.GONE
                    pick.isEnabled = true
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    status.text = "Gagal: ${exportException.message}"
                    progress.visibility = View.GONE
                    pick.isEnabled = true
                }
            })
            .build()
            .start(item, temp.absolutePath)
    }

    private fun save(file: File, name: String) {
        val target = runCatching { createInFolder(name) }.getOrNull() ?: createInMusic(name)
        contentResolver.openOutputStream(target)!!.use { out ->
            file.inputStream().use { it.copyTo(out) }
        }
        file.delete()
    }

    private fun createInFolder(name: String): Uri {
        val tree = Uri.parse(prefs.getString("folder", null)!!)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        return DocumentsContract.createDocument(contentResolver, parent, "audio/mp4", "$name.m4a")!!
    }

    private fun createInMusic(name: String): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "$name.m4a")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC)
        }
        return contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)!!
    }

    private fun displayName(uri: Uri): String =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?.substringBeforeLast('.')
            ?: "audio_${System.currentTimeMillis()}"
}
