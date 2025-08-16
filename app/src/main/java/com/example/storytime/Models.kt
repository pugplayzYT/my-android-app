package com.example.storytime

// Models for stories received from the server
data class StoryMeta(val id: String, val title: String, val author: String, val chapters: Int, val coverImageB64: String)
data class Story(val id: String, val title: String, val author: String, val coverImageB64: String, val chapters: List<Chapter>)
data class Chapter(val number: Int, val title: String, val text: String)

// Model for creating/editing a chapter locally in ComposeActivity
data class ChapterDraft(val title: String, val text: String) {
    fun toDisplay() = "• $title"
}