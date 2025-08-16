package com.example.storytime

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import com.example.storytime.databinding.ListItemStoryBinding

class StoryListAdapter(context: Context, private val stories: MutableList<StoryMeta>) : ArrayAdapter<StoryMeta>(context, 0, stories) {

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val binding: ListItemStoryBinding
        if (convertView == null) {
            binding = ListItemStoryBinding.inflate(LayoutInflater.from(context), parent, false)
            binding.root.tag = binding
        } else {
            binding = convertView.tag as ListItemStoryBinding
        }

        val story = getItem(position)

        if (story != null) {
            binding.titleTextView.text = story.title
            binding.authorTextView.text = "by ${story.author}"

            if (story.coverImageB64.isNotBlank() && !AppPreferences.isLowBandwidth) {
                binding.coverImageView.visibility = View.VISIBLE
                try {
                    val imageBytes = Base64.decode(story.coverImageB64, Base64.DEFAULT)
                    val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                    binding.coverImageView.setImageBitmap(bitmap)
                } catch (e: Exception) {
                    binding.coverImageView.setImageResource(R.mipmap.ic_launcher)
                }
            } else {
                // Hide image view if no image or if low bandwidth mode is on
                binding.coverImageView.visibility = View.GONE
            }
        }
        return binding.root
    }

    override fun addAll(collection: Collection<StoryMeta>) {
        stories.clear()
        stories.addAll(collection)
        notifyDataSetChanged()
    }

    override fun clear() {
        stories.clear()
        notifyDataSetChanged()
    }
}