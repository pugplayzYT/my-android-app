package com.example.storytime

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.storytime.databinding.ActivityComposeBinding
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ComposeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityComposeBinding
    private val chapters = mutableListOf<ChapterDraft>()
    private lateinit var adapter: ArrayAdapter<String>

    private var coverImageB64: String? = null
    private var tempImageUri: Uri? = null

    private val galleryLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { handleImageUri(it) }
    }

    private val cameraLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) {
            tempImageUri?.let { handleImageUri(it) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityComposeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, chapters.map { it.toDisplay() })
        binding.chaptersList.adapter = adapter

        setupClickListeners()
    }

    private fun setupClickListeners() {
        binding.addCoverImageBtn.setOnClickListener { showImagePickerDialog() }
        binding.addChapterBtn.setOnClickListener { openChapterDialog() }
        binding.submitBtn.setOnClickListener { submitStory() }
        binding.chaptersList.setOnItemClickListener { _, _, position, _ ->
            openChapterDialog(existing = chapters[position], index = position)
        }
        binding.chaptersList.setOnItemLongClickListener { _, _, position, _ ->
            chapters.removeAt(position)
            refreshChapterList()
            true
        }
    }

    private fun showImagePickerDialog() {
        val options = arrayOf<CharSequence>("Take Photo", "Choose from Gallery", "Cancel")
        AlertDialog.Builder(this).setTitle("Add Cover Image").setItems(options) { dialog, item ->
            when (options[item]) {
                "Take Photo" -> {
                    val uriForCamera = getTmpFileUri()
                    tempImageUri = uriForCamera
                    cameraLauncher.launch(uriForCamera)
                }
                "Choose from Gallery" -> galleryLauncher.launch("image/*")
                "Cancel" -> dialog.dismiss()
            }
        }.show()
    }

    private fun getTmpFileUri(): Uri {
        val tmpFile = File.createTempFile("storytime_cover", ".png", cacheDir).apply {
            createNewFile()
            deleteOnExit()
        }
        return FileProvider.getUriForFile(applicationContext, "${applicationContext.packageName}.provider", tmpFile)
    }

    private fun handleImageUri(uri: Uri) {
        binding.coverImage.setImageURI(uri)
        lifecycleScope.launch {
            try {
                coverImageB64 = ImageUtils.processImage(applicationContext, uri)
                toast("Cover image processed!")
            } catch (e: Exception) {
                toast("Error processing image.")
            }
        }
    }

    private fun submitStory() {
        if (binding.titleInput.text.isBlank() || binding.authorInput.text.isBlank() || chapters.isEmpty()) {
            toast("Fill title, author, and add at least 1 chapter")
            return
        }
        val storyJson = buildStoryJson()
        val data = Intent().putExtra("story_json", storyJson.toString())
        setResult(RESULT_OK, data)
        finish()
    }

    private fun buildStoryJson(): JSONObject {
        return JSONObject().apply {
            put("id", "")
            put("title", binding.titleInput.text.toString())
            put("author", binding.authorInput.text.toString())
            put("coverImageB64", coverImageB64 ?: "")
            val chaptersArray = JSONArray()
            chapters.forEachIndexed { idx, ch ->
                chaptersArray.put(JSONObject().apply {
                    put("number", idx + 1)
                    put("title", ch.title)
                    put("text", ch.text)
                })
            }
            put("chapters", chaptersArray)
        }
    }

    private fun openChapterDialog(existing: ChapterDraft? = null, index: Int = -1) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_chapter, null) as LinearLayout
        val titleEt = dialogView.findViewById<EditText>(R.id.chapterTitleInput)
        val textEt = dialogView.findViewById<EditText>(R.id.chapterTextInput)
        titleEt.setText(existing?.title ?: "")
        textEt.setText(existing?.text ?: "")
        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Add Chapter" else "Edit Chapter")
            .setView(dialogView)
            .setPositiveButton("Save") { _, _ ->
                val title = titleEt.text.toString()
                val text = textEt.text.toString()
                if (title.isBlank() || text.isBlank()) {
                    toast("Chapter title and text cannot be empty.")
                    return@setPositiveButton
                }
                if (existing == null) {
                    chapters.add(ChapterDraft(title, text))
                } else {
                    chapters[index] = ChapterDraft(title, text)
                }
                refreshChapterList()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun refreshChapterList() {
        adapter.clear()
        adapter.addAll(chapters.map { it.toDisplay() })
        adapter.notifyDataSetChanged()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}